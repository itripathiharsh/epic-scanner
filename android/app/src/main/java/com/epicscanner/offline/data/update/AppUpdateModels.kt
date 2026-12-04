package com.epicscanner.offline.data.update

data class AppUpdateManifest(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val minRequiredVersionCode: Int,
    val apkUrl: String,
    val apkSha256: String?,
    val apkSizeBytes: Long?,
    val releaseNotes: String,
    val forceUpdate: Boolean,
)

sealed interface UpdateDownloadPhase {
    data object Idle : UpdateDownloadPhase
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateDownloadPhase

    data class ReadyToInstall(val apkPath: String) : UpdateDownloadPhase
    data class PermissionRequired(val apkPath: String) : UpdateDownloadPhase
    data class Failed(val message: String) : UpdateDownloadPhase
}

sealed interface UpdateGateState {
    data object Checking : UpdateGateState

    data class UpToDate(
        val manifestUrl: String,
        val checkedAtMs: Long,
    ) : UpdateGateState

    data class OfflineSkipped(
        val manifestUrl: String,
        val statusMessage: String,
    ) : UpdateGateState

    data class CheckError(
        val manifestUrl: String,
        val httpStatusCode: Int?,
        val statusMessage: String,
    ) : UpdateGateState

    data class UpdateRequired(
        val manifest: AppUpdateManifest,
        val downloadPhase: UpdateDownloadPhase = UpdateDownloadPhase.Idle,
        val fromCache: Boolean = false,
    ) : UpdateGateState
}
