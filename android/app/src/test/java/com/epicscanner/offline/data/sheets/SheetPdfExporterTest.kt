package com.epicscanner.offline.data.sheets

import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SheetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetPdfExporterTest {

    @Test
    fun paginateSplitsRowsIntoFixedA4PagesCleanly() {
        val items = (1..100).toList()
        val pages = PdfExportFormatter.paginate(items, pageSize = 42)
        assertEquals(3, pages.size)
        assertEquals(42, pages[0].size)
        assertEquals(42, pages[1].size)
        assertEquals(16, pages[2].size)

        val emptyPages = PdfExportFormatter.paginate(emptyList<Int>())
        assertEquals(1, emptyPages.size)
        assertTrue(emptyPages[0].isEmpty())
    }

    @Test
    fun buildsCleanFilterDescriptionAndPdfFilenames() {
        val desc = PdfExportFormatter.buildFilterDescription(
            filter = RecordFilter.PENDING,
            partNumber = 302,
            searchQuery = "XBL",
            isUnmatchedTab = false,
        )
        assertTrue(desc.contains("Part #302"))
        assertTrue(desc.contains("Remaining Only"))
        assertTrue(desc.contains("XBL"))

        assertEquals(
            "Default_Region_sheet.pdf",
            PdfExportFormatter.suggestedFilename("Default Region", isUnmatched = false, extension = "pdf"),
        )
        assertEquals(
            "Booth_12_unmatched.pdf",
            PdfExportFormatter.suggestedFilename("Booth 12", isUnmatched = true, extension = "pdf"),
        )
    }

    @Test
    fun buildMetaUsesScopedStatsWhenProvided() {
        val overall = RegionSheetSummary(
            id = 1L,
            name = "Default Region",
            sourceFilename = "epic_data_1.pdf",
            sheetType = SheetType.BUNDLED_PDF,
            createdAtMs = 1L,
            totalRecords = 18748,
            matchedCount = 796,
            unmatchedCount = 96,
        )
        val scoped = DashboardStats(totalRecords = 120, matchedCount = 45, unmatchedCount = 3)
        val meta = SheetPdfExporter.buildMeta(overall, "Part #1", scopedStats = scoped)
        assertEquals(120, meta.totalInSheet)
        assertEquals(45, meta.matchedInSheet)
        assertEquals(75, meta.remainingInSheet)
        assertEquals(3, meta.unmatchedInLog)
    }
}
