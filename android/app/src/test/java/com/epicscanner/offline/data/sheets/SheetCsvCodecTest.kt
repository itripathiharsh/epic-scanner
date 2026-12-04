package com.epicscanner.offline.data.sheets

import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.UnmatchedRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetCsvCodecTest {

    @Test
    fun roundTripProcessingSheetCsvPreservesStatusAndQuoting() {
        val rows = listOf(
            EpicRecord(
                id = 1,
                serialNumber = 14,
                partNumber = 1,
                epicNumber = "XBL2794287",
                epicNormalized = "XBL2794287",
                sourcePage = 1,
                voterName = "Shyam, Prakash Dikshit",
                matchStatus = MatchStatus.MATCHED,
                matchedAtMs = 1700000000000L,
            ),
            EpicRecord(
                id = 2,
                serialNumber = 15,
                partNumber = 1,
                epicNumber = "TSO1643865",
                epicNormalized = "TSO1643865",
                sourcePage = 2,
                voterName = "Raj Kumar",
                matchStatus = MatchStatus.PENDING,
                matchedAtMs = null,
            ),
        )

        val csv = SheetCsvCodec.exportProcessingSheetCsv("Region West, Booth 1", rows)
        val parsed = SheetCsvCodec.parseImportedCsv(csv)

        assertEquals(2, parsed.size)
        assertEquals(14, parsed[0].serialNumber)
        assertEquals("XBL2794287", parsed[0].epicNumber)
        assertEquals("Shyam, Prakash Dikshit", parsed[0].voterName)
        assertEquals(MatchStatus.MATCHED, parsed[0].matchStatus)

        assertEquals(15, parsed[1].serialNumber)
        assertEquals("TSO1643865", parsed[1].epicNumber)
        assertEquals(MatchStatus.PENDING, parsed[1].matchStatus)
    }

    @Test
    fun exportUnmatchedSheetCsvIncludesAllColumnsCleanly() {
        val unmatched = listOf(
            UnmatchedRecord(
                id = 1L,
                parentSheetId = 2L,
                epicNumber = "XBL9999999",
                epicNormalized = "XBL9999999",
                serialNumber = 404,
                partNumber = 12,
                reason = "Operator marked Unmatched",
                capturedVia = "SCAN",
                recordedAtMs = 1700000000000L,
            ),
        )
        val csv = SheetCsvCodec.exportUnmatchedSheetCsv("Booth 12", unmatched)
        assertTrue(csv.contains("XBL9999999"))
        assertTrue(csv.contains("Operator marked Unmatched"))
        assertTrue(csv.contains("404,12"))
    }
}
