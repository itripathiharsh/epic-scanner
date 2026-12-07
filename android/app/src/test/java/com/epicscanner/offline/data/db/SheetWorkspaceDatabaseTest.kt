package com.epicscanner.offline.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.data.model.SheetType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SheetWorkspaceDatabaseTest {

    private lateinit var bundledHelper: EpicDatabaseHelper
    private lateinit var workspaceHelper: SheetWorkspaceDatabaseHelper
    private lateinit var repository: SqliteEpicRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        bundledHelper = EpicDatabaseHelper(context)
        workspaceHelper = SheetWorkspaceDatabaseHelper(context, bundledHelper, dbName = "test_ws.db")
        repository = SqliteEpicRepository(bundledHelper, workspaceHelper)
    }

    @After
    fun tearDown() {
        workspaceHelper.close()
        bundledHelper.close()
    }

    @Test
    fun seedsBundledRegionAndSupportsDashboardQueries() = runTest {
        repository.warmup()
        val sheets = repository.listSheets()
        assertEquals(1, sheets.size)
        assertEquals(18748, sheets.first().totalRecords)
        assertEquals(0, sheets.first().matchedCount)

        val searchRows = repository.querySheetRecords(
            sheetId = sheets.first().id,
            searchQuery = "XBL2873313",
            filter = RecordFilter.ALL,
            partNumber = null,
            limit = 50,
            offset = 0,
        )
        assertEquals(1, searchRows.size)
        assertEquals(14529, searchRows.first().serialNumber)

        val parts = repository.queryDistinctPartNumbers(sheets.first().id)
        assertTrue(parts.contains(302))
        val part302Rows = repository.querySheetRecords(
            sheetId = sheets.first().id,
            searchQuery = "",
            filter = RecordFilter.ALL,
            partNumber = 302,
            limit = 200,
            offset = 0,
        )
        assertTrue(part302Rows.isNotEmpty())
        assertTrue(part302Rows.all { it.partNumber == 302 })
        assertTrue(part302Rows.any { it.serialNumber == 14529 })

        val part302StatsBefore = repository.querySheetStats(
            sheetId = sheets.first().id,
            partNumber = 302,
        )
        assertTrue(part302StatsBefore.totalRecords > 0 && part302StatsBefore.totalRecords < 18748)
        assertEquals(0, part302StatsBefore.matchedCount)
        assertEquals(part302StatsBefore.totalRecords, part302StatsBefore.remainingCount)

        val targetRow = part302Rows.first { it.serialNumber == 14529 }
        repository.markRecordsMatched(sheets.first().id, listOf(targetRow.id))
        repository.logUnmatchedRecord(
            parentSheetId = sheets.first().id,
            epicNumber = "XBL9991111",
            serialNumber = null,
            partNumber = 302,
            reason = "Test Part 302 unmatched",
            capturedVia = "MANUAL",
        )
        repository.logUnmatchedRecord(
            parentSheetId = sheets.first().id,
            epicNumber = "XBL9992222",
            serialNumber = null,
            partNumber = 1,
            reason = "Test Part 1 unmatched",
            capturedVia = "MANUAL",
        )

        val part302StatsAfter = repository.querySheetStats(
            sheetId = sheets.first().id,
            partNumber = 302,
        )
        assertEquals(part302StatsBefore.totalRecords, part302StatsAfter.totalRecords)
        assertEquals(1, part302StatsAfter.matchedCount)
        assertEquals(part302StatsBefore.totalRecords - 1, part302StatsAfter.remainingCount)
        assertEquals(1, part302StatsAfter.unmatchedCount)
    }

    @Test
    fun multiRegionUploadMatchingAllMatchedPopupAndUnmatchedSheetWorkTogether() = runTest {
        repository.warmup()

        // Upload a second regional sheet with 2 records
        val region2 = repository.importSheet(
            name = "Region South PDF",
            sourceFilename = "south_region.pdf",
            sheetType = SheetType.IMPORTED_PDF,
            rows = listOf(
                ParsedSheetRow(1, 5, "ABC1234567", "ABC1234567", "Voter One", 1),
                ParsedSheetRow(2, 5, "XYZ7654321", "XYZ7654321", "Voter Two", 1),
            ),
        )
        assertEquals(2, repository.listSheets().size)
        assertEquals(region2.id, repository.getActiveSheetId())

        // Exact lookup in active Region 2 finds Voter One
        val found1 = repository.lookupExact("ABC1234567", "SCAN") as SearchOutcome.Found
        assertEquals(region2.id, found1.sheetId)
        val res1 = repository.markRecordsMatched(region2.id, listOf(found1.records.first().id))
        assertEquals(1, res1.matchedCount)
        assertEquals(2, res1.totalRecords)
        assertFalse(res1.justCompletedAllMatched)

        // Marking second record Matched triggers All Matched completion!
        val found2 = repository.lookupExact("XYZ7654321", "MANUAL") as SearchOutcome.Found
        val res2 = repository.markRecordsMatched(region2.id, listOf(found2.records.first().id))
        assertEquals(2, res2.matchedCount)
        assertTrue(res2.justCompletedAllMatched)

        // Dashboard green filter shows both matched
        val matchedOnly = repository.querySheetRecords(region2.id, "", RecordFilter.MATCHED, null, 50, 0)
        assertEquals(2, matchedOnly.size)
        assertTrue(matchedOnly.all { it.matchStatus == MatchStatus.MATCHED })

        // Searching an EPIC not in Region 2 automatically records it in Region 2's Unmatched Sheet
        val notFound = repository.lookupExact("QRS1111111", "SCAN") as SearchOutcome.NotFound
        assertTrue(notFound.loggedToUnmatched)

        // Operator marking an existing record Unmatched also appends to Unmatched Sheet
        repository.logUnmatchedRecord(
            parentSheetId = region2.id,
            epicNumber = "ABC1234567",
            serialNumber = 1,
            partNumber = 5,
            reason = "Operator marked Unmatched",
            capturedVia = "MANUAL",
        )

        val unmatchedRows = repository.queryUnmatchedRecords(region2.id)
        assertEquals(2, unmatchedRows.size)
        assertTrue(unmatchedRows.any { it.epicNormalized == "QRS1111111" })
        assertTrue(unmatchedRows.any { it.epicNormalized == "ABC1234567" && it.serialNumber == 1 })
    }
}
