package com.epicscanner.offline

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.update.AppUpdateManifest
import com.epicscanner.offline.data.update.UpdateDownloadPhase
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.ui.screens.AllMatchedCelebrationDialog
import com.epicscanner.offline.ui.screens.ForceUpdateDialog
import com.epicscanner.offline.ui.theme.EpicScannerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ForceUpdateDialogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mandatoryUpdatePopupDisplaysTargetVersionWithoutDismissOption() {
        val required = UpdateGateState.UpdateRequired(
            manifest = AppUpdateManifest(
                latestVersionCode = 4,
                latestVersionName = "1.3.0",
                minRequiredVersionCode = 4,
                apkUrl = "https://raw.githubusercontent.com/itripathiharsh/For-App-share/main/EPICScanner-1.3.0.apk",
                apkSha256 = null,
                apkSizeBytes = 46_000_000L,
                releaseNotes = "Mandatory security and database update.",
                forceUpdate = true,
            ),
            downloadPhase = UpdateDownloadPhase.Idle,
        )

        composeRule.setContent {
            EpicScannerTheme {
                ForceUpdateDialog(
                    updateState = required,
                    currentVersionName = "1.2.0",
                    currentVersionCode = 3,
                    onStartDownloadAndInstall = {},
                    onInstallApkFile = {},
                    onOpenUnknownSourcesSettings = {},
                    onRecheckUpdateStatus = {},
                )
            }
        }

        composeRule.onNodeWithTag("force_update_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("force_update_title").assertTextContains("Update Required", substring = true)
        composeRule.onNodeWithTag("force_update_target_version").assertTextContains("1.3.0", substring = true)
        composeRule.onNodeWithTag("btn_force_update_download").assertIsDisplayed()
        composeRule.onNodeWithText("Mandatory security and database update.").assertIsDisplayed()
        composeRule.onNodeWithText("Skip").assertDoesNotExist()
        composeRule.onNodeWithText("Later").assertDoesNotExist()
    }

    @Test
    fun allMatchedCelebrationPopupDisplaysCleanly() {
        val sheet = RegionSheetSummary(
            id = 2L,
            name = "Region North PDF",
            sourceFilename = "north.pdf",
            sheetType = SheetType.IMPORTED_PDF,
            createdAtMs = 1L,
            totalRecords = 250,
            matchedCount = 250,
            unmatchedCount = 0,
        )
        composeRule.setContent {
            EpicScannerTheme {
                AllMatchedCelebrationDialog(
                    sheet = sheet,
                    onExportMatchedCsv = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("all_matched_popup").assertIsDisplayed()
        composeRule.onNodeWithText("All Matched!").assertIsDisplayed()
        composeRule.onNodeWithText("Export Sheet CSV").assertIsDisplayed()
    }
}
