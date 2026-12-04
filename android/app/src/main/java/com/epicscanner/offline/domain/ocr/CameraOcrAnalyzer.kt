package com.epicscanner.offline.domain.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline ML Kit Text Recognition helper + CameraX analyzer.
 *
 * Exclusively uses bundled Latin Text Recognition (`com.google.mlkit:text-recognition`),
 * performing zero QR code / barcode decoding and zero network calls.
 */
class CameraOcrAnalyzer(
    private val parser: EpicOcrParser = EpicOcrParser(),
    private val onLiveAnalysis: (OcrFrameAnalysis) -> Unit,
) : ImageAnalysis.Analyzer {

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private val isBusy = AtomicBoolean(false)

    @Volatile
    private var lastFrameTimestampMs = 0L

    @Volatile
    private var paused = false

    fun setPaused(pause: Boolean) {
        paused = pause
    }

    fun resetStability() {
        parser.resetStability()
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (paused || (now - lastFrameTimestampMs) < FRAME_THROTTLE_MS || !isBusy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            isBusy.set(false)
            imageProxy.close()
            return
        }

        lastFrameTimestampMs = now
        val rotation = imageProxy.imageInfo.rotationDegrees
        val uprightWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
        val uprightHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                if (!paused) {
                    val lines = mapMlKitTextToLines(visionText, uprightWidth, uprightHeight)
                    val analysis = parser.analyzeFrame(lines, manualCapture = false)
                    onLiveAnalysis(analysis)
                }
            }
            .addOnCompleteListener {
                isBusy.set(false)
                imageProxy.close()
            }
    }

    /**
     * Runs high-accuracy manual OCR on a captured bitmap (trying 0, 90, 270, and 180
     * rotations automatically if a sideways card/speed-post letter like landscape/rotated
     * prints yields no EPIC candidate in the primary orientation).
     */
    suspend fun recognizeCapturedBitmap(
        bitmap: Bitmap,
        guideRoi: NormalizedRect = NormalizedRect.DEFAULT_SCAN_GUIDE,
    ): OcrFrameAnalysis {
        // Crop guide region slightly padded so printed EPIC inside guide gets sharper focus,
        // falling back to full bitmap if cropped guide finds nothing.
        val cropRect = Rect(
            (bitmap.width * (guideRoi.left - 0.04f).coerceAtLeast(0f)).toInt(),
            (bitmap.height * (guideRoi.top - 0.05f).coerceAtLeast(0f)).toInt(),
            (bitmap.width * (guideRoi.right + 0.04f).coerceAtMost(1f)).toInt(),
            (bitmap.height * (guideRoi.bottom + 0.05f).coerceAtMost(1f)).toInt(),
        )
        val guideBitmap = if (cropRect.width() > 32 && cropRect.height() > 32) {
            Bitmap.createBitmap(bitmap, cropRect.left, cropRect.top, cropRect.width(), cropRect.height())
        } else {
            bitmap
        }

        try {
            val orientations = listOf(0, 90, 270, 180)
            // First try inside guide crop across standard/sideways orientations
            for (angle in orientations) {
                val input = InputImage.fromBitmap(guideBitmap, angle)
                val visionText = recognizer.process(input).await()
                val uprightW = if (angle == 90 || angle == 270) guideBitmap.height else guideBitmap.width
                val uprightH = if (angle == 90 || angle == 270) guideBitmap.width else guideBitmap.height
                val fullRoiLines = mapMlKitTextToLines(visionText, uprightW, uprightH).map {
                    // Since guideBitmap already IS the guide region, treat center elements as in ROI
                    it.copy(
                        box = NormalizedRect(0.2f, 0.4f, 0.8f, 0.6f),
                        elements = it.elements.map { el ->
                            el.copy(box = NormalizedRect(0.2f, 0.4f, 0.8f, 0.6f))
                        },
                    )
                }
                val result = parser.analyzeFrame(fullRoiLines, guideRoi = FULL_FRAME_ROI, manualCapture = true)
                if (result !is OcrFrameAnalysis.UncertainNeedsVerification || result.primaryCandidate != null) {
                    return result
                }
            }

            // Fallback: scan full frame if user held EPIC slightly outside guide box
            for (angle in orientations) {
                val input = InputImage.fromBitmap(bitmap, angle)
                val visionText = recognizer.process(input).await()
                val uprightW = if (angle == 90 || angle == 270) bitmap.height else bitmap.width
                val uprightH = if (angle == 90 || angle == 270) bitmap.width else bitmap.height
                val lines = mapMlKitTextToLines(visionText, uprightW, uprightH)
                val result = parser.analyzeFrame(lines, guideRoi = guideRoi, manualCapture = true)
                if (result !is OcrFrameAnalysis.UncertainNeedsVerification || result.primaryCandidate != null) {
                    return result
                }
            }
        } finally {
            if (guideBitmap !== bitmap && !guideBitmap.isRecycled) {
                guideBitmap.recycle()
            }
        }

        return OcrFrameAnalysis.UncertainNeedsVerification(
            primaryCandidate = null,
            alternativeCandidates = emptyList(),
            reason = "Could not detect an EPIC number clearly. Retake with good lighting or type it manually.",
        )
    }

    fun close() {
        recognizer.close()
    }

    companion object {
        private const val FRAME_THROTTLE_MS = 280L
        private val FULL_FRAME_ROI = NormalizedRect(0f, 0f, 1f, 1f)

        fun mapMlKitTextToLines(
            visionText: Text,
            imageWidth: Int,
            imageHeight: Int,
        ): List<OcrLineInput> {
            val w = imageWidth.coerceAtLeast(1).toFloat()
            val h = imageHeight.coerceAtLeast(1).toFloat()
            val outLines = mutableListOf<OcrLineInput>()

            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val lineBox = line.boundingBox?.toNormalizedRect(w, h)
                    val elements = line.elements.map { el ->
                        OcrElementInput(
                            text = el.text,
                            confidence = el.confidence,
                            box = el.boundingBox?.toNormalizedRect(w, h),
                        )
                    }
                    outLines += OcrLineInput(
                        text = line.text,
                        box = lineBox,
                        elements = elements,
                        angle = line.angle,
                    )
                }
            }
            return outLines
        }

        private fun Rect.toNormalizedRect(w: Float, h: Float): NormalizedRect =
            NormalizedRect(
                left = (left / w).coerceIn(0f, 1f),
                top = (top / h).coerceIn(0f, 1f),
                right = (right / w).coerceIn(0f, 1f),
                bottom = (bottom / h).coerceIn(0f, 1f),
            )
    }
}
