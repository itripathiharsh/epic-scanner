package com.epicscanner.offline.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SecurityUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.epicscanner.offline.data.update.UpdateDownloadPhase
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.ui.theme.EpicColors
import java.io.File
import java.util.Locale

@Composable
fun ForceUpdateDialog(
    updateState: UpdateGateState.UpdateRequired,
    currentVersionName: String,
    currentVersionCode: Int,
    onStartDownloadAndInstall: () -> Unit,
    onInstallApkFile: (File) -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onRecheckUpdateStatus: () -> Unit,
) {
    val manifest = updateState.manifest
    val phase = updateState.downloadPhase

    Dialog(
        onDismissRequest = { /* Mandatory update cannot be dismissed */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("force_update_dialog"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(2.dp, EpicColors.NavyPrimary),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EpicColors.VerifyAmberSurface,
                        border = BorderStroke(1.dp, EpicColors.VerifyAmberBorder),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.SecurityUpdate,
                                contentDescription = "Mandatory Update Required",
                                tint = EpicColors.VerifyAmberBg,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }

                    Text(
                        text = "Update Required to Continue",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = EpicColors.TextPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("force_update_title"),
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFEAF0F7),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Installed: v$currentVersionName (build $currentVersionCode)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EpicColors.TextSecondary,
                            )
                            Text(
                                text = "Latest Available: v${manifest.latestVersionName} (build ${manifest.latestVersionCode})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EpicColors.NavyPrimary,
                                modifier = Modifier.testTag("force_update_target_version"),
                            )
                            manifest.apkSizeBytes?.let { bytes ->
                                val mb = bytes / (1024.0 * 1024.0)
                                Text(
                                    text = String.format(Locale.US, "Download Size: %.1f MB", mb),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EpicColors.TextSecondary,
                                )
                            }
                        }
                    }

                    Text(
                        text = manifest.releaseNotes,
                        style = MaterialTheme.typography.bodyLarge,
                        color = EpicColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )

                    when (phase) {
                        UpdateDownloadPhase.Idle -> {
                            Button(
                                onClick = onStartDownloadAndInstall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("btn_force_update_download"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EpicColors.NavyPrimary,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Download & Install Update", fontWeight = FontWeight.Bold)
                            }
                        }

                        is UpdateDownloadPhase.Downloading -> {
                            val progress = if (phase.totalBytes > 0L) {
                                (phase.downloadedBytes.toFloat() / phase.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (progress != null) {
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp),
                                        color = EpicColors.NavyPrimary,
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Downloading update... %d%% (%.1f / %.1f MB)",
                                            (progress * 100).toInt(),
                                            phase.downloadedBytes / (1024.0 * 1024.0),
                                            phase.totalBytes / (1024.0 * 1024.0),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = EpicColors.TextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp),
                                        color = EpicColors.NavyPrimary,
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Downloading update... %.1f MB",
                                            phase.downloadedBytes / (1024.0 * 1024.0),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = EpicColors.TextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        is UpdateDownloadPhase.PermissionRequired -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = EpicColors.VerifyAmberSurface,
                                border = BorderStroke(1.dp, EpicColors.VerifyAmberBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = EpicColors.VerifyAmberBg,
                                    )
                                    Text(
                                        text = "Enable \"Allow from this source\" so EPIC Scanner can install the verified update APK.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = EpicColors.TextPrimary,
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenUnknownSourcesSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("btn_allow_unknown_sources"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EpicColors.VerifyAmberBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Allow App Installs in Settings", fontWeight = FontWeight.Bold)
                            }
                        }

                        is UpdateDownloadPhase.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallApkFile(File(phase.apkPath)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("btn_install_ready_apk"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EpicColors.FoundGreenBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Filled.InstallMobile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Install Verified Update", fontWeight = FontWeight.Bold)
                            }
                        }

                        is UpdateDownloadPhase.Failed -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = EpicColors.NotFoundRedSurface,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = phase.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EpicColors.NotFoundRedDark,
                                    modifier = Modifier.padding(12.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Button(
                                onClick = onStartDownloadAndInstall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("btn_force_update_retry"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EpicColors.NavyPrimary,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Retry Update Download", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRecheckUpdateStatus,
                        enabled = phase !is UpdateDownloadPhase.Downloading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_recheck_update"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Re-check Update Status")
                    }
                }
            }
        }
    }
}
