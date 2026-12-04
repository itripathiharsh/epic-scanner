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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.ui.MainUiState
import com.epicscanner.offline.ui.theme.EpicColors
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    onScanClick: () -> Unit,
    onManualSearchClick: () -> Unit,
    onOpenDashboardClick: () -> Unit,
    onUploadPdfClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    val meta = uiState.dbMetadata
    val activeSheet = uiState.dashboard.activeSheet
    val formatter = NumberFormat.getIntegerInstance(Locale.US)
    val totalCountText = activeSheet?.let { formatter.format(it.totalRecords) }
        ?: meta?.let { formatter.format(it.totalRecords) }
        ?: "..."

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.OfflinePin,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "EPIC Scanner",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenDashboardClick,
                        modifier = Modifier.testTag("top_btn_dashboard"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Dashboard,
                            contentDescription = "Open Sheet Dashboard",
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.testTag("btn_settings"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Database Information and Settings",
                            tint = Color.White,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = EpicColors.NavyPrimary,
                ),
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
            // Active Region / Sheet Progress Card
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
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeSheet?.name ?: "Local Voter EPIC Database",
                                style = MaterialTheme.typography.titleMedium,
                                color = EpicColors.TextSecondary,
                            )
                            Text(
                                text = "$totalCountText Records",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = EpicColors.TextPrimary,
                                modifier = Modifier.testTag("home_record_count"),
                            )
                        }
                    }

                    if (activeSheet != null && activeSheet.totalRecords > 0) {
                        val progress = (activeSheet.matchedCount.toFloat() / activeSheet.totalRecords.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = EpicColors.FoundGreenBg,
                            trackColor = Color(0xFFE2E8F0),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Matched: ${formatter.format(activeSheet.matchedCount)} / $totalCountText",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = EpicColors.FoundGreenDark,
                            )
                            Text(
                                text = "Unmatched Sheet: ${activeSheet.unmatchedCount}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = EpicColors.VerifyAmberDark,
                            )
                        }
                    }

                    DatabaseStatusBadge(
                        isLoading = uiState.dbLoading,
                        isReady = uiState.dbReady,
                        integrityStatus = meta?.integrityStatus,
                    )

                    if (meta != null) {
                        Text(
                            text = "Regions Loaded: ${uiState.dashboard.sheets.size} • Offline Ready",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EpicColors.TextSecondary,
                        )
                    }
                }
            }

            // Primary Scanning Button
            Button(
                onClick = onScanClick,
                enabled = uiState.dbReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .testTag("btn_scan_voter_id"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EpicColors.NavyPrimary,
                    contentColor = Color.White,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Scan Voter ID",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Secondary Manual EPIC Search Button
            OutlinedButton(
                onClick = onManualSearchClick,
                enabled = uiState.dbReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("btn_manual_search"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, EpicColors.NavyPrimary),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = EpicColors.NavyPrimary,
                    containerColor = Color.White,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Keyboard,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Manual EPIC Search",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Sheet Dashboard + Region PDF Import row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onOpenDashboardClick,
                    enabled = uiState.dbReady,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(56.dp)
                        .testTag("btn_open_dashboard"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EpicColors.FoundGreenBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.Dashboard, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sheet Dashboard", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onUploadPdfClick,
                    enabled = uiState.dbReady,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("btn_home_upload_pdf"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, EpicColors.NavyPrimary),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = EpicColors.NavyPrimary,
                    ),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Upload PDF", fontWeight = FontWeight.Bold)
                }
            }

            // Field instructions
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F7)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "How It Works",
                        style = MaterialTheme.typography.titleMedium,
                        color = EpicColors.NavyDark,
                    )
                    Text(
                        text = "1. Scan or search an EPIC number (QR codes ignored automatically).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EpicColors.TextPrimary,
                    )
                    Text(
                        text = "2. Tap Matched to turn that serial row GREEN, or Unmatched to log it in the separate Unmatched Sheet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EpicColors.TextPrimary,
                    )
                    Text(
                        text = "3. Upload additional regional PDFs or import/export CSV sheets inside Sheet Dashboard.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EpicColors.TextPrimary,
                    )
                }
            }

            OutlinedButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("btn_db_info_card"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, EpicColors.BorderLight),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White,
                    contentColor = EpicColors.TextPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Database Info, Updates & Integrity",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun DatabaseStatusBadge(
    isLoading: Boolean,
    isReady: Boolean,
    integrityStatus: IntegrityStatus?,
) {
    val bgColor = when {
        isLoading -> Color(0xFFE2E8F0)
        isReady -> EpicColors.FoundGreenSurface
        else -> EpicColors.NotFoundRedSurface
    }
    val fgColor = when {
        isLoading -> EpicColors.TextPrimary
        isReady -> EpicColors.FoundGreenDark
        else -> EpicColors.NotFoundRedDark
    }
    val label = when {
        isLoading -> "Verifying local database..."
        isReady && integrityStatus == IntegrityStatus.VERIFIED -> "Database Ready • Offline Verified"
        else -> "Database Error • Check Integrity"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = fgColor,
                )
            } else {
                Icon(
                    imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = fgColor,
                modifier = Modifier.testTag("home_db_status"),
            )
        }
    }
}
