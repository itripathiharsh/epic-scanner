package com.epicscanner.offline.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.domain.ocr.OcrCandidate
import com.epicscanner.offline.ui.VerifyScanState
import com.epicscanner.offline.ui.theme.EpicColors

@Composable
fun FoundScreen(
    outcome: SearchOutcome.Found,
    onMarkMatched: (List<Int>) -> Unit,
    onMarkUnmatched: (EpicRecord) -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenUnmatchedSheet: () -> Unit,
    onScanNext: () -> Unit,
    onBackHome: () -> Unit,
) {
    val primaryRecord = outcome.records.first()
    val allSerialsText = outcome.records.joinToString(", ") { it.serialNumber.toString() }
    val allMatched = outcome.records.all { it.matchStatus == MatchStatus.MATCHED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EpicColors.FoundGreenBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Record Found",
                tint = Color.White,
                modifier = Modifier.size(64.dp),
            )
            Text(
                text = "FOUND",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.5.sp,
                modifier = Modifier.testTag("result_status_found"),
            )

            // Main Serial Number Card (Prominent, minimal, no personal details unless uploaded by user)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (outcome.hasDuplicates) "Matching Serial Numbers" else "Serial Number",
                        style = MaterialTheme.typography.titleMedium,
                        color = EpicColors.TextSecondary,
                    )
                    Text(
                        text = if (outcome.hasDuplicates) {
                            "Serial Number: $allSerialsText"
                        } else {
                            "Serial Number: ${primaryRecord.serialNumber}"
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = EpicColors.FoundGreenDark,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("found_serial_text"),
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    DetailPillRow("Region Sheet", outcome.sheetName)
                    DetailPillRow("EPIC", primaryRecord.epicNumber)
                    if (!outcome.hasDuplicates) {
                        DetailPillRow("Part Number", primaryRecord.partNumber.toString())
                        DetailPillRow("PDF Page", primaryRecord.sourcePage.toString())
                    }
                    DetailPillRow("Lookup Time", "${outcome.durationMs} ms (Offline)")

                    // Sheet Marking Status Banner
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            allMatched -> EpicColors.FoundGreenSurface
                            outcome.loggedToUnmatched -> EpicColors.NotFoundRedSurface
                            else -> EpicColors.VerifyAmberSurface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    ) {
                        Text(
                            text = when {
                                allMatched -> "Status: MATCHED (Highlighted GREEN in Sheet Dashboard)"
                                outcome.loggedToUnmatched -> "Status: Written to Separate Unmatched Sheet"
                                else -> "Action Required: Confirm Matched or Unmatched below"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                allMatched -> EpicColors.FoundGreenDark
                                outcome.loggedToUnmatched -> EpicColors.NotFoundRedDark
                                else -> EpicColors.VerifyAmberDark
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("found_match_state_label"),
                        )
                    }
                }
            }

            // Explicit Matched vs Unmatched Operator Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onMarkMatched(outcome.records.map { it.id }) },
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("btn_mark_matched"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (allMatched) EpicColors.FoundGreenDark else Color.White,
                        contentColor = if (allMatched) Color.White else EpicColors.FoundGreenDark,
                    ),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (allMatched) "Matched" else "Mark Matched",
                        fontWeight = FontWeight.Bold,
                    )
                }

                Button(
                    onClick = { onMarkUnmatched(primaryRecord) },
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("btn_mark_unmatched"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EpicColors.NotFoundRedBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Unmatched", fontWeight = FontWeight.Bold)
                }
            }

            // Scan Next positioned immediately below Matched / Unmatched for zero-scroll scanning
            Button(
                onClick = onScanNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("btn_scan_next"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = EpicColors.FoundGreenDark,
                ),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Scan Next", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            // Duplicate Flag Alert Banner
            if (outcome.hasDuplicates) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("found_duplicate_warning"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = EpicColors.VerifyAmberSurface),
                    border = BorderStroke(2.dp, EpicColors.VerifyAmberBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Duplicate EPIC Warning",
                                tint = EpicColors.VerifyAmberBg,
                                modifier = Modifier.size(26.dp),
                            )
                            Text(
                                text = "Duplicate EPIC Detected (${outcome.records.size} Records)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EpicColors.VerifyAmberDark,
                            )
                        }
                        Text(
                            text = "This EPIC identifier appears multiple times in the source sheet. Mark specific serials Matched or Unmatched:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EpicColors.TextPrimary,
                        )
                        outcome.records.forEachIndexed { idx, rec ->
                            DuplicateEntryRow(
                                index = idx + 1,
                                record = rec,
                                onMatchSingle = { onMarkMatched(listOf(rec.id)) },
                                onUnmatchSingle = { onMarkUnmatched(rec) },
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenDashboard,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("btn_found_dashboard"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, Color.White),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) {
                    Icon(Icons.Filled.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dashboard", fontWeight = FontWeight.Bold)
                }

                if (outcome.loggedToUnmatched) {
                    OutlinedButton(
                        onClick = onOpenUnmatchedSheet,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, Color.White),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Text("Unmatched Sheet", fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("btn_back_home"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Home, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Back to Home", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DuplicateEntryRow(
    index: Int,
    record: EpicRecord,
    onMatchSingle: () -> Unit,
    onUnmatchSingle: () -> Unit,
) {
    val isMatched = record.matchStatus == MatchStatus.MATCHED
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isMatched) EpicColors.FoundGreenSurface else Color.White,
        border = BorderStroke(1.dp, if (isMatched) EpicColors.FoundGreenBg else EpicColors.VerifyAmberBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "#$index  Serial: ${record.serialNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isMatched) EpicColors.FoundGreenDark else EpicColors.TextPrimary,
                )
                Text(
                    text = "Part ${record.partNumber} • Page ${record.sourcePage}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EpicColors.TextSecondary,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onMatchSingle,
                    modifier = Modifier.weight(1f).height(40.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EpicColors.FoundGreenBg),
                ) {
                    Text(if (isMatched) "Matched (Green)" else "Mark Matched", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onUnmatchSingle,
                    modifier = Modifier.weight(1f).height(40.dp),
                ) {
                    Text("Unmatched", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun DetailPillRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = EpicColors.TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = EpicColors.TextPrimary,
        )
    }
}

@Composable
fun NotFoundScreen(
    outcome: SearchOutcome.NotFound,
    onOpenUnmatchedSheet: () -> Unit,
    onScanAgain: () -> Unit,
    onManualCorrection: () -> Unit,
    onBackHome: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EpicColors.NotFoundRedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Cancel,
                contentDescription = "Not Found",
                tint = Color.White,
                modifier = Modifier.size(68.dp),
            )
            Text(
                text = "NOT FOUND",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.5.sp,
                modifier = Modifier.testTag("result_status_not_found"),
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Scanned EPIC",
                        style = MaterialTheme.typography.titleMedium,
                        color = EpicColors.TextSecondary,
                    )
                    Text(
                        text = "Scanned EPIC: ${outcome.queryEpic}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = EpicColors.NotFoundRedDark,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("not_found_epic_text"),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "NOT FOUND means this identifier was not present in the active sheet (${outcome.sheetName}). It does NOT mean the Voter ID card is invalid or fake.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = EpicColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )

                    if (outcome.loggedToUnmatched) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EpicColors.VerifyAmberSurface,
                            border = BorderStroke(1.dp, EpicColors.VerifyAmberBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("not_found_unmatched_saved_badge"),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = null,
                                    tint = EpicColors.VerifyAmberBg,
                                )
                                Text(
                                    text = "Recorded automatically in the separate Unmatched Sheet for ${outcome.sheetName}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EpicColors.VerifyAmberDark,
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onScanAgain,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("btn_scan_again"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = EpicColors.NotFoundRedDark,
                ),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Scan Again", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onOpenUnmatchedSheet,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("btn_view_unmatched_sheet"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Dashboard, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("View Unmatched Sheet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = onManualCorrection,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("btn_manual_correction"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EpicColors.NotFoundRedDark,
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Manual Correction", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("btn_not_found_home"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Home, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Back to Home", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerifyScanScreen(
    state: VerifyScanState,
    onEpicChange: (String) -> Unit,
    onSelectCandidate: (OcrCandidate) -> Unit,
    onSearchClick: () -> Unit,
    onRetakeClick: () -> Unit,
    onBackHome: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EpicColors.VerifyAmberBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Verification Required",
                tint = Color.White,
                modifier = Modifier.size(64.dp),
            )
            Text(
                text = "VERIFY SCAN",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.testTag("result_status_verify"),
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Please verify the detected EPIC number.",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = EpicColors.VerifyAmberDark,
                    )
                    Text(
                        text = state.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = EpicColors.TextSecondary,
                    )

                    if (state.candidates.size > 1) {
                        Text(
                            text = "Detected Candidates (tap to select):",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = EpicColors.TextPrimary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.candidates.forEach { candidate ->
                                FilterChip(
                                    selected = candidate.correctedEpic == state.editableEpic,
                                    onClick = { onSelectCandidate(candidate) },
                                    label = {
                                        Text(
                                            text = candidate.correctedEpic,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.editableEpic,
                        onValueChange = onEpicChange,
                        label = { Text("EPIC Number (e.g. XBL2873313)") },
                        singleLine = true,
                        isError = state.validationError != null,
                        supportingText = {
                            Text(
                                text = state.validationError
                                    ?: "Format: 3 uppercase letters followed by 7 digits",
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { onSearchClick() }),
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EpicColors.VerifyAmberBg,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("verify_epic_input"),
                    )

                    Button(
                        onClick = onSearchClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("btn_verify_search"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EpicColors.NavyPrimary,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Search Local Records", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onRetakeClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("btn_verify_retake"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = EpicColors.VerifyAmberDark,
                ),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Retake Scan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Home, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Back to Home", fontWeight = FontWeight.Bold)
            }
        }
    }
}
