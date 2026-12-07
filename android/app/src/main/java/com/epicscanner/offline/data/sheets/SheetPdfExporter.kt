package com.epicscanner.offline.data.sheets

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.UnmatchedRecord
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PdfReportMeta(
    val sheetName: String,
    val filterDescription: String,
    val totalInSheet: Int,
    val matchedInSheet: Int,
    val remainingInSheet: Int,
    val unmatchedInLog: Int,
    val exportedAtLabel: String,
)

object PdfExportFormatter {
    const val A4_WIDTH = 595
    const val A4_HEIGHT = 842
    const val ROWS_PER_PAGE = 42

    fun <T> paginate(items: List<T>, pageSize: Int = ROWS_PER_PAGE): List<List<T>> {
        if (items.isEmpty()) return listOf(emptyList())
        return items.chunked(pageSize.coerceAtLeast(1))
    }

    fun buildFilterDescription(
        filter: RecordFilter,
        partNumber: Int?,
        searchQuery: String,
        isUnmatchedTab: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        parts += if (isUnmatchedTab) "Unmatched Sheet" else "Processing Sheet"
        if (partNumber != null) parts += "Part #$partNumber"
        if (!isUnmatchedTab) {
            when (filter) {
                RecordFilter.ALL -> parts += "All Statuses"
                RecordFilter.MATCHED -> parts += "Matched Only"
                RecordFilter.PENDING -> parts += "Remaining Only"
            }
        }
        val q = searchQuery.trim()
        if (q.isNotEmpty()) parts += "Search: \"$q\""
        return parts.joinToString(" • ")
    }

    fun suggestedFilename(
        sheetName: String,
        isUnmatched: Boolean,
        extension: String,
    ): String {
        val safeBase = sheetName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "epic_sheet" }
        val kind = if (isUnmatched) "unmatched" else "sheet"
        return "${safeBase}_${kind}.$extension"
    }
}

/**
 * Generates clean tabular A4 PDF reports offline using native Android `PdfDocument`.
 */
object SheetPdfExporter {

    private val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(13, 59, 102)
    }
    private val redHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(180, 35, 24)
    }
    private val greenRowBgPaint = Paint().apply {
        color = Color.rgb(236, 253, 243)
    }
    private val zebraRowBgPaint = Paint().apply {
        color = Color.rgb(248, 250, 252)
    }
    private val headerBgPaint = Paint().apply {
        color = Color.rgb(226, 232, 240)
    }
    private val borderPaint = Paint().apply {
        color = Color.rgb(203, 213, 225)
        strokeWidth = 0.7f
    }
    private val titleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subtitleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(226, 232, 240)
        textSize = 8.5f
    }
    private val kpiTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textSize = 8.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val colHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textSize = 8.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val cellTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textSize = 8.2f
    }
    private val monoTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textSize = 8.2f
        typeface = Typeface.MONOSPACE
    }
    private val greenStatusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(9, 75, 46)
        textSize = 7.8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val amberStatusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(180, 83, 9)
        textSize = 7.8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val redStatusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(180, 35, 24)
        textSize = 7.8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(100, 116, 139)
        textSize = 8f
    }

    fun buildMeta(
        sheetSummary: RegionSheetSummary?,
        filterDescription: String,
        scopedStats: DashboardStats? = null,
    ): PdfReportMeta {
        val total = scopedStats?.totalRecords ?: sheetSummary?.totalRecords ?: 0
        val matched = scopedStats?.matchedCount ?: sheetSummary?.matchedCount ?: 0
        val remaining = (total - matched).coerceAtLeast(0)
        val unmatched = scopedStats?.unmatchedCount ?: sheetSummary?.unmatchedCount ?: 0
        val nowLabel = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date())
        return PdfReportMeta(
            sheetName = sheetSummary?.name ?: "EPIC Sheet",
            filterDescription = filterDescription,
            totalInSheet = total,
            matchedInSheet = matched,
            remainingInSheet = remaining,
            unmatchedInLog = unmatched,
            exportedAtLabel = nowLabel,
        )
    }

    fun writeProcessingSheetPdf(
        output: OutputStream,
        meta: PdfReportMeta,
        records: List<EpicRecord>,
        onPageProgress: ((page: Int, totalPages: Int) -> Unit)? = null,
    ) {
        val pages = PdfExportFormatter.paginate(records)
        val totalPages = pages.size
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { idx, pageRows ->
                val pageNo = idx + 1
                onPageProgress?.invoke(pageNo, totalPages)
                val pageInfo = PdfDocument.PageInfo.Builder(
                    PdfExportFormatter.A4_WIDTH,
                    PdfExportFormatter.A4_HEIGHT,
                    pageNo,
                ).create()
                val page = pdf.startPage(pageInfo)
                drawProcessingPage(page.canvas, meta, pageRows, pageNo, totalPages, idx * PdfExportFormatter.ROWS_PER_PAGE)
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    fun writeUnmatchedSheetPdf(
        output: OutputStream,
        meta: PdfReportMeta,
        unmatched: List<UnmatchedRecord>,
        onPageProgress: ((page: Int, totalPages: Int) -> Unit)? = null,
    ) {
        val pages = PdfExportFormatter.paginate(unmatched)
        val totalPages = pages.size
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { idx, pageRows ->
                val pageNo = idx + 1
                onPageProgress?.invoke(pageNo, totalPages)
                val pageInfo = PdfDocument.PageInfo.Builder(
                    PdfExportFormatter.A4_WIDTH,
                    PdfExportFormatter.A4_HEIGHT,
                    pageNo,
                ).create()
                val page = pdf.startPage(pageInfo)
                drawUnmatchedPage(page.canvas, meta, pageRows, pageNo, totalPages, idx * PdfExportFormatter.ROWS_PER_PAGE)
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private fun drawProcessingPage(
        canvas: Canvas,
        meta: PdfReportMeta,
        rows: List<EpicRecord>,
        pageNo: Int,
        totalPages: Int,
        startOffset: Int,
    ) {
        val margin = 24f
        val rightEdge = PdfExportFormatter.A4_WIDTH - margin
        val yStartTable = drawBannerAndSummary(
            canvas = canvas,
            bannerPaint = navyPaint,
            title = "EPIC Scanner — ${ellipsize(meta.sheetName, 44)}",
            subtitle = "${meta.filterDescription} • Exported ${meta.exportedAtLabel}",
            meta = meta,
            margin = margin,
            rightEdge = rightEdge,
        )

        // Table Header
        val hdrRect = RectF(margin, yStartTable, rightEdge, yStartTable + 18f)
        canvas.drawRect(hdrRect, headerBgPaint)
        canvas.drawText("Sr.No", margin + 6f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Part", margin + 64f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("EPIC Number", margin + 108f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Pg", margin + 206f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Voter Name", margin + 240f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Status", margin + 458f, yStartTable + 12.5f, colHeaderPaint)

        var y = yStartTable + 18f
        val rowHeight = 16f

        if (rows.isEmpty()) {
            canvas.drawText("No records in current filtered view.", margin + 10f, y + 18f, cellTextPaint)
        } else {
            rows.forEachIndexed { idx, rec ->
                val isMatched = rec.matchStatus == MatchStatus.MATCHED
                val bg = when {
                    isMatched -> greenRowBgPaint
                    idx % 2 == 1 -> zebraRowBgPaint
                    else -> null
                }
                if (bg != null) {
                    canvas.drawRect(margin, y, rightEdge, y + rowHeight, bg)
                }

                val textY = y + 11.5f
                canvas.drawText(rec.serialNumber.toString(), margin + 6f, textY, cellTextPaint)
                canvas.drawText(rec.partNumber.toString(), margin + 64f, textY, cellTextPaint)
                canvas.drawText(rec.epicNumber, margin + 108f, textY, monoTextPaint)
                canvas.drawText(rec.sourcePage.toString(), margin + 206f, textY, cellTextPaint)
                canvas.drawText(ellipsize(rec.voterName.ifBlank { "-" }, 36), margin + 240f, textY, cellTextPaint)
                canvas.drawText(
                    if (isMatched) "MATCHED" else "REMAINING",
                    margin + 458f,
                    textY,
                    if (isMatched) greenStatusPaint else amberStatusPaint,
                )

                y += rowHeight
                canvas.drawLine(margin, y, rightEdge, y, borderPaint)
            }
        }

        val countLabel = if (rows.isEmpty()) "0 rows" else "Rows ${startOffset + 1}–${startOffset + rows.size}"
        drawFooter(canvas, margin, rightEdge, "$countLabel • Page $pageNo of $totalPages")
    }

    private fun drawUnmatchedPage(
        canvas: Canvas,
        meta: PdfReportMeta,
        rows: List<UnmatchedRecord>,
        pageNo: Int,
        totalPages: Int,
        startOffset: Int,
    ) {
        val margin = 24f
        val rightEdge = PdfExportFormatter.A4_WIDTH - margin
        val yStartTable = drawBannerAndSummary(
            canvas = canvas,
            bannerPaint = redHeaderPaint,
            title = "Unmatched Sheet — ${ellipsize(meta.sheetName, 40)}",
            subtitle = "${meta.filterDescription} • Exported ${meta.exportedAtLabel}",
            meta = meta,
            margin = margin,
            rightEdge = rightEdge,
        )

        val hdrRect = RectF(margin, yStartTable, rightEdge, yStartTable + 18f)
        canvas.drawRect(hdrRect, headerBgPaint)
        canvas.drawText("#", margin + 6f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("EPIC Number", margin + 36f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Sr / Part", margin + 132f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Source", margin + 210f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Reason", margin + 268f, yStartTable + 12.5f, colHeaderPaint)
        canvas.drawText("Recorded", margin + 454f, yStartTable + 12.5f, colHeaderPaint)

        var y = yStartTable + 18f
        val rowHeight = 16f
        val timeFmt = SimpleDateFormat("dd MMM HH:mm", Locale.US)

        if (rows.isEmpty()) {
            canvas.drawText("No unmatched entries recorded.", margin + 10f, y + 18f, cellTextPaint)
        } else {
            rows.forEachIndexed { idx, entry ->
                if (idx % 2 == 1) {
                    canvas.drawRect(margin, y, rightEdge, y + rowHeight, zebraRowBgPaint)
                }
                val textY = y + 11.5f
                canvas.drawText((startOffset + idx + 1).toString(), margin + 6f, textY, cellTextPaint)
                canvas.drawText(entry.epicNumber, margin + 36f, textY, redStatusPaint)
                val srPart = buildString {
                    append(entry.serialNumber?.let { "Sr:$it" } ?: "Sr:-")
                    append(" / ")
                    append(entry.partNumber?.let { "P:$it" } ?: "P:-")
                }
                canvas.drawText(srPart, margin + 132f, textY, cellTextPaint)
                canvas.drawText(entry.capturedVia, margin + 210f, textY, cellTextPaint)
                canvas.drawText(ellipsize(entry.reason, 32), margin + 268f, textY, cellTextPaint)
                canvas.drawText(timeFmt.format(Date(entry.recordedAtMs)), margin + 454f, textY, cellTextPaint)

                y += rowHeight
                canvas.drawLine(margin, y, rightEdge, y, borderPaint)
            }
        }

        drawFooter(canvas, margin, rightEdge, "Unmatched Log • Page $pageNo of $totalPages")
    }

    private fun drawBannerAndSummary(
        canvas: Canvas,
        bannerPaint: Paint,
        title: String,
        subtitle: String,
        meta: PdfReportMeta,
        margin: Float,
        rightEdge: Float,
    ): Float {
        canvas.drawRoundRect(margin, 20f, rightEdge, 64f, 6f, 6f, bannerPaint)
        canvas.drawText(title, margin + 12f, 39f, titleTextPaint)
        canvas.drawText(subtitle, margin + 12f, 54f, subtitleTextPaint)

        val kpiText = "Total: ${meta.totalInSheet}    |    Matched: ${meta.matchedInSheet}    |    Remaining: ${meta.remainingInSheet}    |    Unmatched Sheet: ${meta.unmatchedInLog}"
        canvas.drawRect(margin, 70f, rightEdge, 88f, zebraRowBgPaint)
        canvas.drawLine(margin, 88f, rightEdge, 88f, borderPaint)
        canvas.drawText(kpiText, margin + 10f, 82f, kpiTextPaint)
        return 94f
    }

    private fun drawFooter(canvas: Canvas, margin: Float, rightEdge: Float, rightText: String) {
        val footerY = PdfExportFormatter.A4_HEIGHT - 16f
        canvas.drawText("Generated offline by EPIC Scanner", margin, footerY, footerPaint)
        val width = footerPaint.measureText(rightText)
        canvas.drawText(rightText, rightEdge - width, footerY, footerPaint)
    }

    private fun ellipsize(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
}
