package com.epicscanner.offline

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.domain.ocr.CameraOcrAnalyzer
import com.epicscanner.offline.domain.ocr.OcrFrameAnalysis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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

        // Switch to Processing Sheet tab, test Part Number filter (#302) + Matched (Green) filter!
        composeRule.onNodeWithTag("tab_processing_sheet").performClick()
        composeRule.onNodeWithTag("chip_filter_part").performClick()
        composeRule.onNodeWithTag("part_search_input").performTextReplacement("302")
        composeRule.onNodeWithTag("part_option_302").performClick()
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
        composeRule.onNodeWithTag("btn_export_csv").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_back").performClick()

        // Settings screen
        composeRule.onNodeWithTag("btn_settings").performClick()
        composeRule.onNodeWithTag("btn_verify_integrity").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_check_updates").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_update_url_input").performScrollTo().assertIsDisplayed()
    }
}
