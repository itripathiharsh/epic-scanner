package com.epicscanner.offline.data.sheets

import org.junit.Assert.assertEquals
import org.junit.Test

class RegionPdfParserTest {

    @Test
    fun parsesDynamicColumnsAndVerticallyCenteredWrappedRows() {
        // Top-down Y coordinates mirroring header + normal row 13 + wrapped row 14 + row 15
        val words = listOf(
            // Header with shifted regional margins
            PositionedWord("Sr", 70f, 82f, 50f, 58f),
            PositionedWord(".No", 84f, 98f, 50f, 58f),
            PositionedWord("part", 130f, 150f, 50f, 58f),
            PositionedWord("number", 152f, 180f, 50f, 58f),
            PositionedWord("epic", 215f, 235f, 50f, 58f),
            PositionedWord("number", 238f, 268f, 50f, 58f),
            PositionedWord("name", 310f, 335f, 50f, 58f),
            PositionedWord("recived", 400f, 430f, 50f, 58f),

            // Row 13
            PositionedWord("13", 78f, 88f, 70f, 76f),
            PositionedWord("1", 148f, 154f, 70f, 76f),
            PositionedWord("XBL2794261", 215f, 265f, 70f, 76f),
            PositionedWord("Irfan", 285f, 310f, 70f, 76f),
            PositionedWord("Ali", 314f, 330f, 70f, 76f),

            // Row 14 wrapped name; Sr "14" is vertically centered around y=89..95!
            PositionedWord("1", 148f, 154f, 82f, 88f),
            PositionedWord("XBL2794287", 215f, 265f, 82f, 88f),
            PositionedWord("Shyam", 285f, 315f, 82f, 88f),
            PositionedWord("Prakash", 318f, 355f, 82f, 88f),
            PositionedWord("14", 78f, 88f, 89f, 95f),
            PositionedWord("Dikshit", 285f, 320f, 92f, 98f),

            // Row 15
            PositionedWord("15", 78f, 88f, 106f, 112f),
            PositionedWord("2", 148f, 154f, 106f, 112f),
            PositionedWord("TSO1643865", 215f, 265f, 106f, 112f),
            PositionedWord("Raj", 285f, 305f, 106f, 112f),
            PositionedWord("Kumar", 308f, 335f, 106f, 112f),
        )

        val rows = RegionPdfParser.parsePageWords(words, pageNumber = 4)
        assertEquals(3, rows.size)

        assertEquals(13, rows[0].serialNumber)
        assertEquals("XBL2794261", rows[0].epicNumber)
        assertEquals("Irfan Ali", rows[0].voterName)

        assertEquals(14, rows[1].serialNumber)
        assertEquals(1, rows[1].partNumber)
        assertEquals("XBL2794287", rows[1].epicNumber)
        assertEquals("Shyam Prakash Dikshit", rows[1].voterName)

        assertEquals(15, rows[2].serialNumber)
        assertEquals(2, rows[2].partNumber)
        assertEquals("TSO1643865", rows[2].epicNumber)
        assertEquals(4, rows[2].sourcePage)
    }

    @Test
    fun fallsBackCleanlyOnHeaderlessRegionalRows() {
        val words = listOf(
            PositionedWord("101", 40f, 58f, 20f, 26f),
            PositionedWord("45", 100f, 112f, 20f, 26f),
            PositionedWord("UKY7491921", 160f, 210f, 20f, 26f),
            PositionedWord("Mohammad", 240f, 290f, 20f, 26f),
            PositionedWord("Sahil", 295f, 320f, 20f, 26f),
        )

        val rows = RegionPdfParser.parsePageWords(words, pageNumber = 1)
        assertEquals(1, rows.size)
        assertEquals(101, rows[0].serialNumber)
        assertEquals(45, rows[0].partNumber)
        assertEquals("UKY7491921", rows[0].epicNumber)
        assertEquals("Mohammad Sahil", rows[0].voterName)
    }
}
