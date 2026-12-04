package com.epicscanner.offline.domain.ocr

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun containsCenterOf(other: NormalizedRect): Boolean {
        val cx = (other.left + other.right) / 2f
        val cy = (other.top + other.bottom) / 2f
        return cx in left..right && cy in top..bottom
    }

    companion object {
        /**
         * Horizontal scanning guide box positioned centrally so a user aligns
         * the printed 10-character EPIC text inside it while avoiding QR/envelope noise.
         */
        val DEFAULT_SCAN_GUIDE = NormalizedRect(
            left = 0.08f,
            top = 0.34f,
            right = 0.92f,
            bottom = 0.66f,
        )
    }
}

data class OcrElementInput(
    val text: String,
    val confidence: Float? = null,
    val box: NormalizedRect? = null,
)

data class OcrLineInput(
    val text: String,
    val box: NormalizedRect? = null,
    val elements: List<OcrElementInput> = emptyList(),
    val angle: Float = 0f,
)

data class OcrCandidate(
    val rawText: String,
    val correctedEpic: String,
    val correctionCount: Int,
    val appliedCorrections: List<String>,
    val meanConfidence: Float?,
    val inGuideRoi: Boolean,
    val wasSplitToken: Boolean,
)

sealed interface OcrFrameAnalysis {
    data class ConfidentMatch(
        val epicNumber: String,
        val candidate: OcrCandidate,
        val stabilityHits: Int,
    ) : OcrFrameAnalysis

    data class UncertainNeedsVerification(
        val primaryCandidate: OcrCandidate?,
        val alternativeCandidates: List<OcrCandidate>,
        val reason: String,
    ) : OcrFrameAnalysis

    data class ScanningNoCandidate(
        val message: String,
    ) : OcrFrameAnalysis
}
