package com.epicscanner.offline.data.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.epicscanner.offline.BuildConfig
import kotlinx.coroutines.test.runTest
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
class AppUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var manager: GitHubAppUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("epic_update_cache", Context.MODE_PRIVATE).edit().clear().commit()
        manager = GitHubAppUpdateManager(context)
    }

    @Test
    fun defaultManifestPointsToPublicEpicScannerRepo() {
        assertEquals(
            "https://raw.githubusercontent.com/itripathiharsh/epic-scanner/main/epicscanner-update.json",
            BuildConfig.DEFAULT_UPDATE_MANIFEST_URL,
        )
        assertEquals(BuildConfig.DEFAULT_UPDATE_MANIFEST_URL, manager.getManifestUrl())
    }

    @Test
    fun policy_parsesValidManifestAndRejectsInsecureHttpUrl() {
        val validJson = """
            {
              "latestVersionCode": 3,
              "latestVersionName": "1.2.0",
              "minRequiredVersionCode": 2,
              "apkUrl": "https://raw.githubusercontent.com/itripathiharsh/For-App-share/main/EPICScanner-1.2.0.apk",
              "apkSha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "apkSizeBytes": 46000000,
              "releaseNotes": "OCR accuracy boost",
              "forceUpdate": true
            }
        """.trimIndent()
        val parsed = UpdatePolicy.parseManifestJson(validJson)
        assertEquals(3, parsed.latestVersionCode)
        assertEquals("1.2.0", parsed.latestVersionName)
        assertTrue(UpdatePolicy.requiresMandatoryUpdate(parsed, currentVersionCode = 2))
        assertFalse(UpdatePolicy.requiresMandatoryUpdate(parsed, currentVersionCode = 3))

        val insecureJson = validJson.replace("https://", "http://")
        var rejected = false
        try {
            UpdatePolicy.parseManifestJson(insecureJson)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Non-HTTPS APK URL must be rejected", rejected)
    }

    @Test
    fun cachedMandatoryUpdateBlocksOfflineAndUnlocksAfterVersionUpgrade() = runTest {
        val manifest = AppUpdateManifest(
            latestVersionCode = 3,
            latestVersionName = "1.2.0",
            minRequiredVersionCode = 2,
            apkUrl = "https://example.com/app-v3.apk",
            apkSha256 = null,
            apkSizeBytes = 1024L,
            releaseNotes = "Mandatory release",
            forceUpdate = true,
        )
        // Persist cached pending update as if discovered online earlier
        context.getSharedPreferences("epic_update_cache", Context.MODE_PRIVATE)
            .edit()
            .putString("cached_manifest_json", UpdatePolicy.toJsonString(manifest))
            .commit()

        // Point to unreachable URL to simulate offline device
        manager.setManifestUrl("https://127.0.0.1:1/unreachable.json")

        val initialAtV2 = manager.loadInitialGateState(currentVersionCode = 2)
        assertTrue(initialAtV2 is UpdateGateState.UpdateRequired)

        // Even after failed offline network check, cached mandatory update stays locked
        val afterOfflineCheckAtV2 = manager.checkForUpdates(currentVersionCode = 2)
        assertTrue(afterOfflineCheckAtV2 is UpdateGateState.UpdateRequired)

        // Once user installs v3 and opens app at versionCode=3, gate clears cleanly
        val afterUpgradeAtV3 = manager.loadInitialGateState(currentVersionCode = 3)
        assertFalse(afterUpgradeAtV3 is UpdateGateState.UpdateRequired)
    }

    @Test
    fun offlineWithoutCachedUpdateAllowsNormalOfflineUsage() = runTest {
        manager.setManifestUrl("https://127.0.0.1:1/unreachable.json")
        val initial = manager.loadInitialGateState(currentVersionCode = 2)
        assertFalse(initial is UpdateGateState.UpdateRequired)

        val result = manager.checkForUpdates(currentVersionCode = 2)
        assertTrue(result is UpdateGateState.OfflineSkipped)
    }
}
