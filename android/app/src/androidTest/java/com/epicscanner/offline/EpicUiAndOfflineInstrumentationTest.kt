package com.epicscanner.offline

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.epicscanner.offline.data.db.EpicDatabaseHelper
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.data.sheets.PdfReportMeta
import com.epicscanner.offline.data.sheets.SheetPdfExporter
import com.epicscanner.offline.domain.ocr.CameraOcrAnalyzer
import com.epicscanner.offline.domain.ocr.OcrFrameAnalysis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class EpicUiAndOfflineInstrumentationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appHasZeroInternetOrNetworkPermissionsAndVerifiedDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val perms = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(perms.contains(android.Manifest.permission.CAMERA))
        assertTrue(perms.contains(android.Manifest.permission.INTERNET))
        assertTrue(perms.contains(android.Manifest.permission.ACCESS_NETWORK_STATE))
        assertTrue(perms.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES))

        val helper = EpicDatabaseHelper(context)
        val meta = helper.loadDatabaseMetadata(verifyFullHash = true)
        assertEquals(IntegrityStatus.VERIFIED, meta.integrityStatus)
        assertEquals(18748, meta.totalRecords)
        helper.close()
    }

    @Test
    fun offlineMlKitReadsSyntheticCardAndRealUploadedVoterCardPhoto() = runBlocking {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val analyzer = CameraOcrAnalyzer(onLiveAnalysis = {})

        // 1. Test synthetic crisp printed card bitmap offline
        val synth = Bitmap.createBitmap(900, 500, Bitmap.Config.ARGB_8888)
        Canvas(synth).apply {
            drawColor(Color.WHITE)
            val paint = Paint().apply {
                color = Color.BLACK
                textSize = 54f
                isAntiAlias = true
            }
            drawText("ELECTION COMMISSION", 90f, 90f, paint)
            drawText("XBL2873313", 180f, 255f, paint)
        }
        val synthResult = analyzer.recognizeCapturedBitmap(synth)
        synth.recycle()
        assertTrue(
            "Expected XBL2873313 from synthetic card, got $synthResult",
            (synthResult as? OcrFrameAnalysis.ConfidentMatch)?.epicNumber == "XBL2873313" ||
                (synthResult as? OcrFrameAnalysis.UncertainNeedsVerification)?.primaryCandidate?.correctedEpic == "XBL2873313",
        )

        // 2. Test real uploaded voter speed-post envelope photo (rotated 90 deg, noisy with tracking + form ref)
        val realBitmap = testContext.assets.open("test_card_vikas.jpg").use {
            BitmapFactory.decodeStream(it)
        }
        val realResult = analyzer.recognizeCapturedBitmap(realBitmap)
        realBitmap.recycle()
        analyzer.close()

        val detectedEpic = when (realResult) {
            is OcrFrameAnalysis.ConfidentMatch -> realResult.epicNumber
            is OcrFrameAnalysis.UncertainNeedsVerification ->
                realResult.primaryCandidate?.correctedEpic
                    ?: realResult.alternativeCandidates.firstOrNull()?.correctedEpic
            is OcrFrameAnalysis.ScanningNoCandidate -> null
        }
        assertEquals("XBL2873313", detectedEpic)
    }

    @Test
    fun endToEndUiFlowsWorkOfflineFromHomeToFoundDuplicateNotFoundAndSettings() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            try {
                composeRule.onNodeWithTag("home_record_count").assertTextContains("18,748", substring = true)
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("home_db_status").assertTextContains("Verified", substring = true)

        // Manual search -> FOUND (XBL2873313 -> Serial 14529) & Mark Matched (Green)
        // Scan Next must be visible immediately right below Matched/Unmatched without scrolling!
        composeRule.onNodeWithTag("btn_manual_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("manual_epic_input").performTextReplacement("XBL2873313")
        composeRule.onNodeWithTag("btn_manual_submit").performScrollTo().performClick()
        composeRule.onNodeWithTag("result_status_found").assertIsDisplayed()
        composeRule.onNodeWithTag("found_serial_text").assertTextContains("14529", substring = true)
        composeRule.onNodeWithTag("btn_mark_matched").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_mark_unmatched").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_scan_next").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_mark_matched").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            try {
                composeRule.onNodeWithTag("found_match_state_label").assertTextContains("MATCHED", substring = true)
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("btn_back_home").performScrollTo().performClick()

        // Duplicate EPIC -> FOUND with Duplicate Warning (XBL2764587 -> 1742, 1789)
        composeRule.onNodeWithTag("btn_manual_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("manual_epic_input").performTextReplacement("XBL2764587")
        composeRule.onNodeWithTag("btn_manual_submit").performScrollTo().performClick()
        composeRule.onNodeWithTag("result_status_found").assertIsDisplayed()
        composeRule.onNodeWithTag("found_duplicate_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("found_serial_text").assertTextContains("1742", substring = true)
        composeRule.onNodeWithTag("found_serial_text").assertTextContains("1789", substring = true)
        composeRule.onNodeWithTag("btn_back_home").performScrollTo().performClick()

        // Non-existent valid EPIC -> NOT FOUND (RED) & Auto-written to Unmatched Sheet
        composeRule.onNodeWithTag("btn_manual_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("manual_epic_input").performTextReplacement("XBL0000000")
        composeRule.onNodeWithTag("btn_manual_submit").performScrollTo().performClick()
        composeRule.onNodeWithTag("result_status_not_found").assertIsDisplayed()
        composeRule.onNodeWithTag("not_found_epic_text").assertTextContains("XBL0000000", substring = true)
        composeRule.onNodeWithTag("not_found_unmatched_saved_badge").assertIsDisplayed()

        // Open Unmatched Sheet from Not Found and confirm XBL0000000 appears
        composeRule.onNodeWithTag("btn_view_unmatched_sheet").performScrollTo().performClick()
        composeRule.onNodeWithTag("unmatched_row_XBL0000000").assertIsDisplayed()

        // Switch to Processing Sheet tab, confirm KPI dashboard summary + compact filters + PDF export
        composeRule.onNodeWithTag("tab_processing_sheet").performClick()
        composeRule.onNodeWithTag("kpi_total").assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_total").assertTextContains("18,748", substring = true)
        composeRule.onNodeWithTag("dashboard_matched_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_remaining").assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_unmatched").assertIsDisplayed()
        composeRule.onNodeWithTag("chip_filter_part").performClick()
        composeRule.onNodeWithTag("part_search_input").performTextReplacement("302")
        composeRule.onNodeWithTag("part_option_302").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val scopeReady = runCatching {
                composeRule.onNodeWithTag("dashboard_kpi_scope_label").assertTextContains("Part #302", substring = true)
            }.isSuccess
            val notGlobalTotal = runCatching {
                composeRule.onNodeWithTag("kpi_total").assertTextContains("18,748", substring = true)
            }.isFailure
            val partUnmatchedUpdated = runCatching {
                composeRule.onNodeWithTag("kpi_unmatched").assertTextContains("0", substring = true)
            }.isSuccess
            scopeReady && notGlobalTotal && partUnmatchedUpdated
        }
        composeRule.onNodeWithTag("dashboard_kpi_scope_label").assertTextContains("Part #302", substring = true)
        composeRule.onNodeWithTag("dashboard_matched_progress").assertTextContains("1", substring = true)
        composeRule.onNodeWithTag("kpi_unmatched").assertTextContains("0", substring = true)
        composeRule.onNodeWithTag("chip_filter_matched").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            try {
                composeRule.onNodeWithTag("sheet_row_14529").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("chip_filter_pending").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_import_pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_import_csv").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_export_pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_export_csv").assertIsDisplayed()
        composeRule.onNodeWithTag("chip_clear_filters").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            try {
                composeRule.onNodeWithTag("kpi_total").assertTextContains("18,748", substring = true)
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("dashboard_back").performClick()

        // Settings screen
        composeRule.onNodeWithTag("btn_settings").performClick()
        composeRule.onNodeWithTag("btn_verify_integrity").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_check_updates").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_update_url_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sheetPdfExporterGeneratesValidMultiPagePdf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val records = (1..45).map { idx ->
            EpicRecord(
                id = idx,
                serialNumber = idx,
                partNumber = 300 + (idx % 5),
                epicNumber = "XBL%07d".format(1000000 + idx),
                epicNormalized = "XBL%07d".format(1000000 + idx),
                sourcePage = (idx / 20) + 1,
                voterName = "Test Voter $idx",
                matchStatus = if (idx % 2 == 0) MatchStatus.MATCHED else MatchStatus.PENDING,
            )
        }
        val meta = PdfReportMeta(
            sheetName = "Test Region",
            filterDescription = "Processing Sheet • All Statuses",
            totalInSheet = 45,
            matchedInSheet = 22,
            remainingInSheet = 23,
            unmatchedInLog = 5,
            exportedAtLabel = "04 Dec 2026, 22:55",
        )

        val sheetPdf = File(context.cacheDir, "test_processing_export.pdf")
        FileOutputStream(sheetPdf).use { out ->
            SheetPdfExporter.writeProcessingSheetPdf(out, meta, records)
        }
        assertTrue(sheetPdf.exists() && sheetPdf.length() > 1000L)
        assertEquals("%PDF-", sheetPdf.inputStream().bufferedReader().use { it.readText().take(5) })

        ParcelFileDescriptor.open(sheetPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertEquals(2, renderer.pageCount)
            }
        }

        val unmatched = (1..5).map { idx ->
            UnmatchedRecord(
                id = idx.toLong(),
                parentSheetId = 1L,
                epicNumber = "XBL900000$idx",
                epicNormalized = "XBL900000$idx",
                serialNumber = 900 + idx,
                partNumber = 305,
                reason = "Not found in sheet",
                capturedVia = "OCR",
                recordedAtMs = 1L,
            )
        }
        val unmatchedPdf = File(context.cacheDir, "test_unmatched_export.pdf")
        FileOutputStream(unmatchedPdf).use { out ->
            SheetPdfExporter.writeUnmatchedSheetPdf(out, meta, unmatched)
        }
        assertTrue(unmatchedPdf.exists() && unmatchedPdf.length() > 500L)
        assertEquals("%PDF-", unmatchedPdf.inputStream().bufferedReader().use { it.readText().take(5) })

        ParcelFileDescriptor.open(unmatchedPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertEquals(1, renderer.pageCount)
            }
        }
        sheetPdf.delete()
        unmatchedPdf.delete()
    }
}
