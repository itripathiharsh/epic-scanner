package com.epicscanner.offline.data.sheets

import com.epicscanner.offline.data.model.RecordFilter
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
}
