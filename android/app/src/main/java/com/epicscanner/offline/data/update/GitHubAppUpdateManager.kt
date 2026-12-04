package com.epicscanner.offline.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.epicscanner.offline.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

interface AppUpdateManager {
    fun getManifestUrl(): String
    fun setManifestUrl(url: String): Boolean
    fun resetManifestUrlToDefault()
    fun loadInitialGateState(currentVersionCode: Int): UpdateGateState
    suspend fun checkForUpdates(currentVersionCode: Int): UpdateGateState
    suspend fun downloadUpdateApk(
        manifest: AppUpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File>
    fun prepareInstall(apkFile: File): UpdateDownloadPhase
    fun buildInstallIntent(apkFile: File): Intent
    fun buildUnknownSourcesIntent(): Intent
}

class ManifestHttpException(
    val statusCode: Int,
    message: String,
) : RuntimeException(message)

class GitHubAppUpdateManager(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultManifestUrl: String = BuildConfig.DEFAULT_UPDATE_MANIFEST_URL,
) : AppUpdateManager {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    override fun getManifestUrl(): String {
        val saved = prefs.getString(KEY_MANIFEST_URL, null)?.trim()
        return if (!saved.isNullOrEmpty() && UpdatePolicy.isHttpsUrl(saved)) {
            saved
        } else {
            defaultManifestUrl
        }
    }

    override fun setManifestUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!UpdatePolicy.isHttpsUrl(trimmed)) return false
        prefs.edit().putString(KEY_MANIFEST_URL, trimmed).apply()
        return true
    }

    override fun resetManifestUrlToDefault() {
        prefs.edit().remove(KEY_MANIFEST_URL).apply()
    }

    override fun loadInitialGateState(currentVersionCode: Int): UpdateGateState {
        val cached = readCachedManifest()
        if (cached != null) {
            if (currentVersionCode >= cached.latestVersionCode) {
                clearCachedManifest()
                cleanupOldApks()
                return UpdateGateState.Checking
            }
            if (UpdatePolicy.requiresMandatoryUpdate(cached, currentVersionCode)) {
                val preDownloaded = cachedApkFile(cached.latestVersionCode)
                val phase = if (preDownloaded.exists() && verifyFileSha256(preDownloaded, cached.apkSha256)) {
                    UpdateDownloadPhase.ReadyToInstall(preDownloaded.absolutePath)
                } else {
                    UpdateDownloadPhase.Idle
                }
                return UpdateGateState.UpdateRequired(
                    manifest = cached,
                    downloadPhase = phase,
                    fromCache = true,
                )
            }
        }
        return UpdateGateState.Checking
    }

    override suspend fun checkForUpdates(currentVersionCode: Int): UpdateGateState =
        withContext(ioDispatcher) {
            val manifestUrl = getManifestUrl()
            try {
                val rawJson = fetchManifestText(manifestUrl)
                val remote = UpdatePolicy.parseManifestJson(rawJson)

                if (UpdatePolicy.requiresMandatoryUpdate(remote, currentVersionCode)) {
                    saveCachedManifest(remote)
                    val preDownloaded = cachedApkFile(remote.latestVersionCode)
                    val phase = if (preDownloaded.exists() && verifyFileSha256(preDownloaded, remote.apkSha256)) {
                        UpdateDownloadPhase.ReadyToInstall(preDownloaded.absolutePath)
                    } else {
                        UpdateDownloadPhase.Idle
                    }
                    UpdateGateState.UpdateRequired(
                        manifest = remote,
                        downloadPhase = phase,
                        fromCache = false,
                    )
                } else {
                    clearCachedManifest()
                    cleanupOldApks()
                    UpdateGateState.UpToDate(
                        manifestUrl = manifestUrl,
                        checkedAtMs = System.currentTimeMillis(),
                    )
                }
            } catch (t: Throwable) {
                val cached = readCachedManifest()
                if (cached != null && UpdatePolicy.requiresMandatoryUpdate(cached, currentVersionCode)) {
                    UpdateGateState.UpdateRequired(
                        manifest = cached,
                        downloadPhase = UpdateDownloadPhase.Idle,
                        fromCache = true,
                    )
                } else {
                    when (t) {
                        is ManifestHttpException -> {
                            val hint = if (t.statusCode == 404 || t.statusCode == 401 || t.statusCode == 403) {
                                "HTTP ${t.statusCode} — repo may be private or epicscanner-update.json is missing."
                            } else {
                                "Update server returned HTTP ${t.statusCode}."
                            }
                            UpdateGateState.CheckError(
                                manifestUrl = manifestUrl,
                                httpStatusCode = t.statusCode,
                                statusMessage = hint,
                            )
                        }
                        is IOException -> {
                            UpdateGateState.OfflineSkipped(
                                manifestUrl = manifestUrl,
                                statusMessage = "Offline / unreachable. Continuing offline verification.",
                            )
                        }
                        else -> {
                            UpdateGateState.CheckError(
                                manifestUrl = manifestUrl,
                                httpStatusCode = null,
                                statusMessage = "Invalid update manifest: ${t.message ?: t.javaClass.simpleName}",
                            )
                        }
                    }
                }
            }
        }

    override suspend fun downloadUpdateApk(
        manifest: AppUpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(ioDispatcher) {
        runCatching {
            require(UpdatePolicy.isHttpsUrl(manifest.apkUrl)) {
                "Refusing non-HTTPS APK download URL"
            }

            cleanupOldApks(keepVersionCode = manifest.latestVersionCode)
            val finalFile = cachedApkFile(manifest.latestVersionCode)
            if (finalFile.exists() && verifyFileSha256(finalFile, manifest.apkSha256)) {
                onProgress(finalFile.length(), finalFile.length())
                return@runCatching finalFile
            }

            val partFile = File(updatesDir, "${finalFile.name}.part")
            if (partFile.exists()) partFile.delete()

            val conn = openHttpsConnection(manifest.apkUrl, connectMs = 10_000, readMs = 60_000)
            try {
                val code = conn.responseCode
                check(code in 200..299) { "Download HTTP error $code" }

                val totalBytes = conn.contentLengthLong.takeIf { it > 0L }
                    ?: manifest.apkSizeBytes
                    ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                val buffer = ByteArray(64 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        output.fd.sync()
                    }
                }

                val expectedSha = manifest.apkSha256
                if (!expectedSha.isNullOrBlank()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        partFile.delete()
                        error("APK checksum verification failed")
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                check(partFile.renameTo(finalFile)) { "Unable to stage update APK file" }
                finalFile
            } finally {
                conn.disconnect()
            }
        }
    }

    override fun prepareInstall(apkFile: File): UpdateDownloadPhase {
        return if (!apkFile.exists()) {
            UpdateDownloadPhase.Failed("Downloaded APK file missing. Tap Retry.")
        } else if (!context.packageManager.canRequestPackageInstalls()) {
            UpdateDownloadPhase.PermissionRequired(apkFile.absolutePath)
        } else {
            UpdateDownloadPhase.ReadyToInstall(apkFile.absolutePath)
        }
    }

    override fun buildInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun buildUnknownSourcesIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun fetchManifestText(manifestUrl: String): String {
        require(UpdatePolicy.isHttpsUrl(manifestUrl)) { "Manifest URL must use HTTPS" }
        val fetchUrl = appendCacheBuster(manifestUrl)
        val conn = openHttpsConnection(fetchUrl, connectMs = 5_000, readMs = 6_000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw ManifestHttpException(code, "HTTP $code from update manifest")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun appendCacheBuster(url: String): String {
        val sep = if (url.contains("?")) "&" else "?"
        return "${url}${sep}_ts=${System.currentTimeMillis()}"
    }

    private fun openHttpsConnection(
        rawUrl: String,
        connectMs: Int,
        readMs: Int,
    ): HttpURLConnection {
        var currentUrl = rawUrl
        var redirects = 0
        while (true) {
            require(UpdatePolicy.isHttpsUrl(currentUrl)) { "Non-HTTPS URL rejected: $currentUrl" }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = connectMs
                readTimeout = readMs
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json, application/vnd.android.package-archive")
                setRequestProperty("Cache-Control", "no-cache, no-store")
                setRequestProperty("Pragma", "no-cache")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                check(!location.isNullOrBlank() && redirects++ < 5) { "Invalid redirect while fetching update" }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn
        }
    }

    private fun saveCachedManifest(manifest: AppUpdateManifest) {
        prefs.edit().putString(KEY_CACHED_MANIFEST, UpdatePolicy.toJsonString(manifest)).apply()
    }

    private fun readCachedManifest(): AppUpdateManifest? {
        val raw = prefs.getString(KEY_CACHED_MANIFEST, null) ?: return null
        return runCatching { UpdatePolicy.parseManifestJson(raw) }.getOrNull()
    }

    private fun clearCachedManifest() {
        prefs.edit().remove(KEY_CACHED_MANIFEST).apply()
    }

    private fun cachedApkFile(versionCode: Int): File =
        File(updatesDir, "epicscanner-v$versionCode.apk")

    private fun cleanupOldApks(keepVersionCode: Int? = null) {
        val keepName = keepVersionCode?.let { "epicscanner-v$it.apk" }
        updatesDir.listFiles()?.forEach { file ->
            if (file.name != keepName && !file.name.endsWith(".part")) {
                file.delete()
            }
        }
    }

    private fun verifyFileSha256(file: File, expectedSha256: String?): Boolean {
        if (expectedSha256.isNullOrBlank()) return file.length() > 0L
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(expectedSha256, ignoreCase = true)
    }

    companion object {
        private const val PREFS_NAME = "epic_update_cache"
        private const val KEY_CACHED_MANIFEST = "cached_manifest_json"
        private const val KEY_MANIFEST_URL = "custom_manifest_url"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
