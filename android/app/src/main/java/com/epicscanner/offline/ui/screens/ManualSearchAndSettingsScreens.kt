package com.epicscanner.offline.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.epicscanner.offline.BuildConfig
import com.epicscanner.offline.data.model.DatabaseMetadata
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.ui.theme.EpicColors
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualSearchScreen(
    input: String,
    validationError: String?,
    onInputChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenScanner: () -> Unit,
    onBackHome: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manual EPIC Search", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackHome, modifier = Modifier.testTag("manual_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = EpicColors.NavyPrimary),
            )
        },
        containerColor = EpicColors.SurfaceBackground,
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, EpicColors.BorderLight),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Enter Voter EPIC Number",
                        style = MaterialTheme.typography.titleLarge,
                        color = EpicColors.TextPrimary,
                    )
                    Text(
                        text = "Enter exact 10-character printed identifier (3 uppercase letters followed by 7 numbers). Lookup runs against the local offline SQLite index.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EpicColors.TextSecondary,
                    )

                    OutlinedTextField(
                        value = input,
                        onValueChange = onInputChange,
                        label = { Text("EPIC Identifier (e.g. XBL2873313)") },
                        placeholder = { Text("XBL2873313") },
                        singleLine = true,
                        isError = validationError != null,
                        supportingText = {
                            Text(
                                text = validationError ?: "${input.length}/10 characters • Example: XBL2873313",
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_epic_input"),
                    )

                    Button(
                        onClick = onSubmitSearch,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("btn_manual_submit"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EpicColors.NavyPrimary,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Search Database", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenScanner,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White,
                    contentColor = EpicColors.NavyPrimary,
                ),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Switch to Camera Scanner", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    metadata: DatabaseMetadata?,
    isRefreshing: Boolean,
    updateGateState: UpdateGateState,
    updateFeedUrlInput: String,
    updateFeedUrlMessage: String?,
    onVerifyIntegrityClick: () -> Unit,
    onCheckUpdatesClick: () -> Unit,
    onUpdateFeedUrlChange: (String) -> Unit,
    onSaveFeedUrlClick: () -> Unit,
    onResetFeedUrlClick: () -> Unit,
    onBackHome: () -> Unit,
) {
    val formatter = NumberFormat.getIntegerInstance(Locale.US)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Database Information", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackHome, modifier = Modifier.testTag("settings_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = EpicColors.NavyPrimary),
            )
        },
        containerColor = EpicColors.SurfaceBackground,
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, EpicColors.BorderLight),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val isOk = metadata?.integrityStatus == IntegrityStatus.VERIFIED
                        Icon(
                            imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (isOk) EpicColors.FoundGreenBg else EpicColors.NotFoundRedBg,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "Bundled SQLite Database",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    InfoRow("Database Name", metadata?.dbName ?: "epic_records.db")
                    InfoRow("Total Records", metadata?.let { formatter.format(it.totalRecords) } ?: "-")
                    InfoRow("Unique EPIC IDs", metadata?.let { formatter.format(it.uniqueEpics) } ?: "-")
                    InfoRow("Duplicate EPIC Groups", metadata?.duplicateEpicGroups?.toString() ?: "-")
                    InfoRow("Database Version", metadata?.dbVersion ?: "-")
                    InfoRow("Source PDF Filename", metadata?.sourcePdfFilename ?: "-")
                    InfoRow("Extraction Date", metadata?.extractionDate ?: "-")
                    InfoRow(
                        "Database Integrity",
                        when (metadata?.integrityStatus) {
                            IntegrityStatus.VERIFIED -> "VERIFIED (SQLite + SHA-256 OK)"
                            IntegrityStatus.ERROR -> "ERROR (${metadata.errorMessage ?: "Check failed"})"
                            null -> "Checking..."
                        },
                    )
                    InfoRow("Application Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                }
            }

            Button(
                onClick = onVerifyIntegrityClick,
                enabled = !isRefreshing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("btn_verify_integrity"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EpicColors.NavyPrimary,
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isRefreshing) "Verifying Checksum..." else "Verify Database Integrity Now",
                    fontWeight = FontWeight.Bold,
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, EpicColors.BorderLight),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudSync,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                        )
                        Text(
                            text = "App Auto-Update",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    InfoRow(
                        "Update Status",
                        when (updateGateState) {
                            UpdateGateState.Checking -> "Checking for updates..."
                            is UpdateGateState.UpToDate -> "Up to date (v${BuildConfig.VERSION_NAME})"
                            is UpdateGateState.OfflineSkipped -> updateGateState.statusMessage
                            is UpdateGateState.CheckError -> updateGateState.statusMessage
                            is UpdateGateState.UpdateRequired ->
                                "Mandatory update v${updateGateState.manifest.latestVersionName} available"
                        },
                    )
                    OutlinedTextField(
                        value = updateFeedUrlInput,
                        onValueChange = onUpdateFeedUrlChange,
                        label = { Text("Update Manifest URL (HTTPS)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_update_url_input"),
                    )
                    if (!updateFeedUrlMessage.isNullOrBlank()) {
                        Text(
                            text = updateFeedUrlMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (updateGateState is UpdateGateState.CheckError) {
                                EpicColors.NotFoundRedDark
                            } else {
                                EpicColors.NavyPrimary
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onSaveFeedUrlClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("btn_check_updates"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Check for Updates", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = onResetFeedUrlClick,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Reset URL")
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F7)),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = EpicColors.NavyPrimary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Offline & Privacy Guarantees",
                            style = MaterialTheme.typography.titleMedium,
                            color = EpicColors.NavyDark,
                        )
                        Text(
                            text = "• Core OCR, camera scanning & SQLite lookups work 100% offline.\n" +
                                "• Internet access is used solely to check/download app updates when available.\n" +
                                "• QR / Barcode decoding disabled.\n" +
                                "• Voter personal names excluded from app database.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EpicColors.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = EpicColors.TextSecondary,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = EpicColors.TextPrimary,
            modifier = Modifier.weight(0.55f),
        )
    }
}
