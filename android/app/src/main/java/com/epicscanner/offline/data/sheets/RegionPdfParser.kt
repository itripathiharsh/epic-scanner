package com.epicscanner.offline.data.sheets

import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.domain.ocr.EpicValidator
import kotlin.math.abs

data class PositionedWord(
    val text: String,
    val xLeft: Float,
    val xRight: Float,
    val yTop: Float,
    val yBottom: Float,
) {
    val xMid: Float get() = (xLeft + xRight) / 2f
    val yMid: Float get() = (yTop + yBottom) / 2f
}

/**
 * Dynamically inferred X column bands for a region PDF table page.
 * Notice PDFBox / screen coordinates grow DOWNWARD (`yTop < yBottom`), whereas PDFium grows upward.
 * This parser uses top-down Y coordinates (`top = smaller Y`, `bottom = larger Y`).
 */
data class TableColumnLayout(
    val headerBottomY: Float,
    val srRange: ClosedFloatingPointRange<Float>,
    val partRange: ClosedFloatingPointRange<Float>,
    val epicRange: ClosedFloatingPointRange<Float>,
    val nameRange: ClosedFloatingPointRange<Float>,
)

object RegionPdfParser {

    private val EPIC_ANY_PREFIX_REGEX = Regex("^[A-Za-z]{3}[0-9]{7}$")
    private val INTEGER_REGEX = Regex("^[0-9]+$")

    /**
     * Parses a page of top-down positioned words into voter EPIC rows.
     * Supports:
     * 1) Dynamic column boundary inference from header labels ("sr", "part", "epic", "name")
     *    so regional PDFs with shifted margins/widths still align cleanly.
     * 2) Multi-line vertically-wrapped rows where `Sr.No` is vertically centered relative
     *    to top-aligned `part` and `epic` tokens.
     * 3) Headerless/row-based fallback anchored strictly around EPIC tokens on each line.
     */
    fun parsePageWords(
        words: List<PositionedWord>,
        pageNumber: Int,
        fallbackSerialStart: Int = 1,
    ): List<ParsedSheetRow> {
        if (words.isEmpty()) return emptyList()

        val layout = detectHeaderLayout(words)
        if (layout != null) {
            val columnRows = parseWithColumnLayout(words, layout, pageNumber, fallbackSerialStart)
            if (columnRows.isNotEmpty()) return columnRows
        }

        return parseLineFallback(words, pageNumber, fallbackSerialStart)
    }

    internal fun detectHeaderLayout(words: List<PositionedWord>): TableColumnLayout? {
        // Look in the top 25% of words by Y for the header row containing "epic"
        val sortedByY = words.sortedBy { it.yTop }
        val minY = sortedByY.first().yTop
        val maxY = sortedByY.last().yBottom
        val topThreshold = minY + (maxY - minY) * 0.25f

        val epicHeaderWord = sortedByY.firstOrNull {
            it.yTop <= topThreshold && it.text.equals("epic", ignoreCase = true)
        } ?: sortedByY.firstOrNull {
            it.yTop <= topThreshold && it.text.contains("epic", ignoreCase = true)
        } ?: return null

        val headerRowWords = sortedByY.filter {
            abs(it.yMid - epicHeaderWord.yMid) <= 18f
        }
        val headerBottom = headerRowWords.maxOfOrNull { it.yBottom } ?: epicHeaderWord.yBottom

        val srX = headerRowWords.firstOrNull {
            val low = it.text.lowercase()
            low == "sr" || low.startsWith("sr.") || low == ".no" || low.contains("serial")
        }?.xMid

        val partX = headerRowWords.firstOrNull {
            it.text.lowercase().contains("part")
        }?.xMid

        val epicX = epicHeaderWord.xMid

        val nameX = headerRowWords.firstOrNull {
            it.text.lowercase().contains("name")
        }?.xMid

        val tahsilOrNextX = headerRowWords.firstOrNull {
            val low = it.text.lowercase()
            low.contains("reciv") || low.contains("receiv") || low.contains("tahsil") || low.contains("date")
        }?.xLeft

        // Compute clean midpoints between adjacent columns
        val effectiveSrX = srX ?: (epicX * 0.32f)
        val effectivePartX = partX ?: ((effectiveSrX + epicX) / 2f)
        val srPartMid = (effectiveSrX + effectivePartX) / 2f
        val partEpicMid = ((effectivePartX + 12f) + epicX) / 2f
        val effectiveNameStart = if (nameX != null) {
            minOf(epicX + 48f, (epicX + nameX) / 2f + 16f)
        } else {
            epicX + 55f
        }
        val effectiveNameEnd = tahsilOrNextX?.minus(6f) ?: (effectiveNameStart + 130f)

        return TableColumnLayout(
            headerBottomY = headerBottom + 2f,
            srRange = 0f..srPartMid,
            partRange = srPartMid..partEpicMid,
            epicRange = partEpicMid..effectiveNameStart,
            nameRange = effectiveNameStart..effectiveNameEnd,
        )
    }

    private fun parseWithColumnLayout(
        words: List<PositionedWord>,
        layout: TableColumnLayout,
        pageNumber: Int,
        fallbackSerialStart: Int,
    ): List<ParsedSheetRow> {
        val bodyWords = words.filter { it.yMid > layout.headerBottomY }

        val srWords = mutableListOf<PositionedWord>()
        val partWords = mutableListOf<PositionedWord>()
        val epicWords = mutableListOf<PositionedWord>()
        val nameWords = mutableListOf<PositionedWord>()

        for (w in bodyWords) {
            val xm = w.xMid
            when {
                xm in layout.srRange -> srWords += w
                xm in layout.partRange -> partWords += w
                xm in layout.epicRange && EPIC_ANY_PREFIX_REGEX.matches(w.text.trim()) -> epicWords += w
                xm in layout.nameRange -> nameWords += w
            }
        }

        if (epicWords.isEmpty()) return emptyList()

        // Order EPIC rows strictly top-to-bottom (top-down coordinates -> ascending yTop)
        val sortedEpics = epicWords.sortedBy { it.yTop }
        val sortedParts = partWords.sortedBy { it.yTop }
        val sortedSrs = srWords.sortedBy { it.yMid }

        val rows = mutableListOf<ParsedSheetRow>()
        for (i in sortedEpics.indices) {
            val epicWord = sortedEpics[i]
            val bandUpper = epicWord.yTop - 2.5f
            val bandLower = if (i + 1 < sortedEpics.size) {
                sortedEpics[i + 1].yTop - 2.0f
            } else {
                Float.MAX_VALUE
            }

            val rowSrToken = sortedSrs.firstOrNull {
                it.yMid in bandUpper..bandLower && INTEGER_REGEX.matches(it.text.trim())
            } ?: sortedSrs.firstOrNull {
                abs(it.yMid - epicWord.yMid) <= 10f && INTEGER_REGEX.matches(it.text.trim())
            }

            val rowPartToken = sortedParts.firstOrNull {
                it.yMid in bandUpper..bandLower && INTEGER_REGEX.matches(it.text.trim())
            } ?: sortedParts.minByOrNull { abs(it.yTop - epicWord.yTop) }
                ?.takeIf { abs(it.yTop - epicWord.yTop) <= 8f && INTEGER_REGEX.matches(it.text.trim()) }

            val rowNames = nameWords
                .filter { it.yMid in bandUpper..bandLower }
                .sortedWith(compareBy<PositionedWord> { (it.yMid / 4f).toInt() }.thenBy { it.xLeft })
                .joinToString(" ") { it.text.trim() }
                .trim()

            val epicRaw = epicWord.text.trim()
            val epicNorm = EpicValidator.normalize(epicRaw)
            val serialNum = rowSrToken?.text?.trim()?.toIntOrNull() ?: (fallbackSerialStart + rows.size)
            val partNum = rowPartToken?.text?.trim()?.toIntOrNull() ?: 0

            rows += ParsedSheetRow(
                serialNumber = serialNum,
                partNumber = partNum,
                epicNumber = epicRaw,
                epicNormalized = epicNorm,
                voterName = rowNames,
                sourcePage = pageNumber,
            )
        }
        return rows
    }

    private fun parseLineFallback(
        words: List<PositionedWord>,
        pageNumber: Int,
        fallbackSerialStart: Int,
    ): List<ParsedSheetRow> {
        val sorted = words.sortedWith(compareBy<PositionedWord> { it.yTop }.thenBy { it.xLeft })
        val lines = mutableListOf<MutableList<PositionedWord>>()
        for (word in sorted) {
            val lastLine = lines.lastOrNull()
            if (lastLine != null && abs(lastLine.first().yMid - word.yMid) <= 6f) {
                lastLine += word
            } else {
                lines += mutableListOf(word)
            }
        }

        val rows = mutableListOf<ParsedSheetRow>()
        for (line in lines) {
            val ordered = line.sortedBy { it.xLeft }
            val epicIdx = ordered.indexOfFirst { EPIC_ANY_PREFIX_REGEX.matches(it.text.trim()) }
            if (epicIdx < 0) continue

            val epicWord = ordered[epicIdx]
            val leftIntegers = ordered.subList(0, epicIdx)
                .mapNotNull { it.text.trim().toIntOrNull() }
            val serialNum = leftIntegers.getOrNull(0) ?: (fallbackSerialStart + rows.size)
            val partNum = leftIntegers.getOrNull(1) ?: 0
            val name = ordered.subList(epicIdx + 1, ordered.size)
                .takeWhile { !it.text.trim().all { ch -> ch.isDigit() } }
                .joinToString(" ") { it.text.trim() }

            val epicRaw = epicWord.text.trim()
            rows += ParsedSheetRow(
                serialNumber = serialNum,
                partNumber = partNum,
                epicNumber = epicRaw,
                epicNormalized = EpicValidator.normalize(epicRaw),
                voterName = name,
                sourcePage = pageNumber,
            )
        }
        return rows
    }
}
