package com.epicscanner.offline.data.sheets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.StringWriter
import kotlin.math.abs

data class PdfImportResult(
    val sheetName: String,
    val sourceFilename: String,
    val totalPages: Int,
    val rows: List<ParsedSheetRow>,
    val ocrPagesCount: Int,
)

/**
 * Offline multi-region PDF importer supporting both native embedded-text voter PDFs
 * (via PDFBox-Android X/Y coordinates) and scanned image pages (via Android PdfRenderer
 * + bundled offline ML Kit Text Recognition).
 */
class RegionPdfImporter(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Volatile
    private var pdfBoxInitialized = false

    suspend fun importFromUri(
        uri: Uri,
        displayFilename: String,
        onProgress: (currentPage: Int, totalPages: Int) -> Unit,
    ): PdfImportResult = withContext(ioDispatcher) {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfBoxInitialized = true
        }

        val tempPdf = File(context.cacheDir, "import_region_tmp.pdf")
        if (tempPdf.exists()) tempPdf.delete()

        context.contentResolver.openInputStream(uri)?.use { input ->
            tempPdf.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
        } ?: error("Unable to open selected PDF file.")

        try {
            parseLocalPdfFile(tempPdf, displayFilename, onProgress)
        } finally {
            tempPdf.delete()
        }
    }

    internal suspend fun parseLocalPdfFile(
        pdfFile: File,
        displayFilename: String,
        onProgress: (currentPage: Int, totalPages: Int) -> Unit,
    ): PdfImportResult {
        val allRows = mutableListOf<ParsedSheetRow>()
        var ocrPages = 0
        var totalPages = 0

        PDDocument.load(pdfFile).use { document ->
            totalPages = document.numberOfPages
            require(totalPages > 0) { "The selected PDF has zero pages." }

            var lazyRenderer: PdfRenderer? = null
            var lazyPfd: ParcelFileDescriptor? = null
            val recognizer by lazy {
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }

            try {
                for (pageIndex in 0 until totalPages) {
                    val pageNo = pageIndex + 1
                    onProgress(pageNo, totalPages)

                    val words = extractWordsViaPdfBox(document, pageNo)
                    val charSum = words.sumOf { it.text.length }

                    val pageRows = if (charSum >= 35) {
                        RegionPdfParser.parsePageWords(
                            words = words,
                            pageNumber = pageNo,
                            fallbackSerialStart = allRows.size + 1,
                        )
                    } else {
                        ocrPages++
                        if (lazyRenderer == null) {
                            lazyPfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                            lazyRenderer = PdfRenderer(lazyPfd!!)
                        }
                        val ocrWords = extractWordsViaPdfRendererOcr(lazyRenderer!!, pageIndex, recognizer)
                        RegionPdfParser.parsePageWords(
                            words = ocrWords,
                            pageNumber = pageNo,
                            fallbackSerialStart = allRows.size + 1,
                        )
                    }
                    allRows.addAll(pageRows)
                }
            } finally {
                runCatching { lazyRenderer?.close() }
                runCatching { lazyPfd?.close() }
                runCatching { recognizer.close() }
            }
        }

        require(allRows.isNotEmpty()) {
            "No valid 10-character EPIC records were found in $displayFilename."
        }

        val cleanName = displayFilename.substringBeforeLast('.').ifBlank { "Uploaded Region" }
        return PdfImportResult(
            sheetName = cleanName,
            sourceFilename = displayFilename,
            totalPages = totalPages,
            rows = allRows,
            ocrPagesCount = ocrPages,
        )
    }

    private fun extractWordsViaPdfBox(
        document: PDDocument,
        pageOneBased: Int,
    ): List<PositionedWord> {
        val collectedChars = mutableListOf<CharGlyph>()
        val stripper = object : PDFTextStripper() {
            init {
                startPage = pageOneBased
                endPage = pageOneBased
                sortByPosition = true
            }

            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                if (textPositions == null) return
                for (tp in textPositions) {
                    val unicode = tp.unicode ?: continue
                    if (unicode.isBlank()) continue
                    for (ch in unicode) {
                        if (!ch.isWhitespace()) {
                            val x = tp.xDirAdj
                            val yTop = tp.yDirAdj - tp.heightDir
                            val xRight = x + tp.widthDirAdj.coerceAtLeast(1f)
                            val yBottom = tp.yDirAdj
                            collectedChars += CharGlyph(ch, x, xRight, yTop, yBottom)
                        }
                    }
                }
            }
        }
        stripper.writeText(document, StringWriter())
        return groupGlyphsIntoWords(collectedChars)
    }

    private suspend fun extractWordsViaPdfRendererOcr(
        renderer: PdfRenderer,
        pageIndex: Int,
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
    ): List<PositionedWord> {
        val page = renderer.openPage(pageIndex)
        val scale = 2.5f
        val bmp = Bitmap.createBitmap(
            (page.width * scale).toInt().coerceAtLeast(100),
            (page.height * scale).toInt().coerceAtLeast(100),
            Bitmap.Config.ARGB_8888,
        )
        return try {
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()

            val visionText = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
            val words = mutableListOf<PositionedWord>()
            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    for (el in line.elements) {
                        val box = el.boundingBox ?: continue
                        val trimmed = el.text.trim()
                        if (trimmed.isNotEmpty()) {
                            words += PositionedWord(
                                text = trimmed,
                                xLeft = box.left / scale,
                                xRight = box.right / scale,
                                yTop = box.top / scale,
                                yBottom = box.bottom / scale,
                            )
                        }
                    }
                }
            }
            words
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun groupGlyphsIntoWords(glyphs: List<CharGlyph>): List<PositionedWord> {
        if (glyphs.isEmpty()) return emptyList()
        val words = mutableListOf<PositionedWord>()
        val curText = StringBuilder()
        var curLeft = 0f
        var curRight = 0f
        var curTop = 0f
        var curBottom = 0f
        var prev: CharGlyph? = null

        for (g in glyphs) {
            if (prev != null) {
                val gapX = g.xLeft - prev.xRight
                val prevMidY = (prev.yTop + prev.yBottom) / 2f
                val gMidY = (g.yTop + g.yBottom) / 2f
                if (gapX > 3.5f || abs(gMidY - prevMidY) > 3.5f || g.xLeft < prev.xLeft - 4f) {
                    if (curText.isNotEmpty()) {
                        words += PositionedWord(curText.toString(), curLeft, curRight, curTop, curBottom)
                        curText.clear()
                    }
                }
            }
            if (curText.isEmpty()) {
                curLeft = g.xLeft
                curRight = g.xRight
                curTop = g.yTop
                curBottom = g.yBottom
            } else {
                curLeft = minOf(curLeft, g.xLeft)
                curRight = maxOf(curRight, g.xRight)
                curTop = minOf(curTop, g.yTop)
                curBottom = maxOf(curBottom, g.yBottom)
            }
            curText.append(g.ch)
            prev = g
        }
        if (curText.isNotEmpty()) {
            words += PositionedWord(curText.toString(), curLeft, curRight, curTop, curBottom)
        }
        return words
    }

    private data class CharGlyph(
        val ch: Char,
        val xLeft: Float,
        val xRight: Float,
        val yTop: Float,
        val yBottom: Float,
    )
}
