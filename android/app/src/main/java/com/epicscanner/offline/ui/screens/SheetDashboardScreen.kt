package com.epicscanner.offline.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableView
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.ui.DashboardState
import com.epicscanner.offline.ui.DashboardTab
import com.epicscanner.offline.ui.theme.EpicColors
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetDashboardScreen(
    state: DashboardState,
    onSelectTab: (DashboardTab) -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (RecordFilter) -> Unit,
    onPartFilterChange: (Int?) -> Unit,
    onClearFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onSwitchSheet: (Long) -> Unit,
    onDeleteSheet: (Long) -> Unit,
    onToggleMatchRecord: (EpicRecord) -> Unit,
    onMarkRecordUnmatched: (EpicRecord) -> Unit,
    onDeleteUnmatchedEntry: (Long) -> Unit,
    onImportPdfClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onExportProcessingCsvClick: () -> Unit,
    onExportUnmatchedCsvClick: () -> Unit,
    onShareCsvClick: (DashboardTab) -> Unit,
    onDismissBanner: () -> Unit,
    onBackHome: () -> Unit,
) {
    val active = state.activeSheet
    val formatter = NumberFormat.getIntegerInstance(Locale.US)
    var sheetMenuExpanded by remember { mutableStateOf(false) }
    var showPartPicker by remember { mutableStateOf(false) }

    val hasActiveFilters = state.searchQuery.isNotBlank() ||
        state.filter != RecordFilter.ALL ||
        state.selectedPartNumber != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Sheet Dashboard",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (active != null) {
                            Text(
                                text = active.name,
                                color = Color.White.copy(alpha = 0.82f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackHome, modifier = Modifier.testTag("dashboard_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onShareCsvClick(state.selectedTab) },
                        modifier = Modifier.testTag("btn_dashboard_share_csv"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share Active Sheet CSV",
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
                .padding(paddingValues),
        ) {
            // Segmented Modern Tab Strip
            Surface(
                color = Color.White,
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFE9EFF6))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SegmentedTabButton(
                            title = "Processing (${active?.let { formatter.format(it.totalRecords) } ?: "0"})",
                            selected = state.selectedTab == DashboardTab.PROCESSING_SHEET,
                            accentColor = EpicColors.NavyPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_processing_sheet"),
                            onClick = { onSelectTab(DashboardTab.PROCESSING_SHEET) },
                        )
                        SegmentedTabButton(
                            title = "Unmatched (${active?.unmatchedCount ?: 0})",
                            selected = state.selectedTab == DashboardTab.UNMATCHED_SHEET,
                            accentColor = EpicColors.NotFoundRedBg,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_unmatched_sheet"),
                            onClick = { onSelectTab(DashboardTab.UNMATCHED_SHEET) },
                        )
                    }

                    // Search Bar
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = {
                            Text(
                                text = if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                                    "Search Serial #, EPIC, Part #, or Name..."
                                } else {
                                    "Search unmatched EPIC, Serial #, or reason..."
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = EpicColors.NavyPrimary,
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color(0xFFF8FAFC),
                            focusedContainerColor = Color.White,
                            unfocusedBorderColor = EpicColors.BorderLight,
                            focusedBorderColor = EpicColors.NavyPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_search_input"),
                    )

                    // Sleek Scrollable Filter Row: Part Number + All + Matched + Not Matched
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = state.selectedPartNumber != null,
                            onClick = { showPartPicker = true },
                            modifier = Modifier.testTag("chip_filter_part"),
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.FilterList,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = state.selectedPartNumber?.let { "Part #$it" } ?: "Part: All",
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EpicColors.NavyPrimary,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White,
                                selectedTrailingIconColor = Color.White,
                            ),
                        )

                        if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                            FilterChip(
                                selected = state.filter == RecordFilter.ALL,
                                onClick = { onFilterChange(RecordFilter.ALL) },
                                modifier = Modifier.testTag("chip_filter_all"),
                                label = { Text("All", fontWeight = FontWeight.SemiBold) },
                            )
                            FilterChip(
                                selected = state.filter == RecordFilter.MATCHED,
                                onClick = { onFilterChange(RecordFilter.MATCHED) },
                                modifier = Modifier.testTag("chip_filter_matched"),
                                leadingIcon = if (state.filter == RecordFilter.MATCHED) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                label = { Text("Matched", fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EpicColors.FoundGreenBg,
                                    selectedLabelColor = Color.White,
                                    selectedLeadingIconColor = Color.White,
                                ),
                            )
                            FilterChip(
                                selected = state.filter == RecordFilter.PENDING,
                                onClick = { onFilterChange(RecordFilter.PENDING) },
                                modifier = Modifier.testTag("chip_filter_pending"),
                                label = { Text("Not Matched", fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EpicColors.VerifyAmberBg,
                                    selectedLabelColor = Color.White,
                                ),
                            )
                        }

                        if (hasActiveFilters) {
                            TextButton(
                                onClick = onClearFilters,
                                modifier = Modifier.testTag("chip_clear_filters"),
                            ) {
                                Text("Reset Filters", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Scrollable Content: Overview Card + Active Sheet Rows / Unmatched Sheet Rows
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(
                        if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                            "dashboard_processing_list"
                        } else {
                            "dashboard_unmatched_list"
                        },
                    ),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "overview_header") {
                    DashboardOverviewCard(
                        state = state,
                        active = active,
                        formatter = formatter,
                        sheetMenuExpanded = sheetMenuExpanded,
                        onExpandMenu = { sheetMenuExpanded = true },
                        onDismissMenu = { sheetMenuExpanded = false },
                        onSwitchSheet = onSwitchSheet,
                        onDeleteSheet = onDeleteSheet,
                        onImportPdfClick = onImportPdfClick,
                        onImportCsvClick = onImportCsvClick,
                        onExportCsvClick = {
                            if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                                onExportProcessingCsvClick()
                            } else {
                                onExportUnmatchedCsvClick()
                            }
                        },
                        onDismissBanner = onDismissBanner,
                    )
                }

                if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                    items(state.processingRecords, key = { "p_${it.id}" }) { record ->
                        ProcessingSheetRecordCard(
                            record = record,
                            onToggleMatch = { onToggleMatchRecord(record) },
                            onMarkUnmatched = { onMarkRecordUnmatched(record) },
                        )
                    }
                    if (state.hasMoreRecords) {
                        item(key = "load_more") {
                            Button(
                                onClick = onLoadMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Load More Records (${state.processingRecords.size} shown)")
                            }
                        }
                    }
                    if (state.processingRecords.isEmpty() && !state.isLoading) {
                        item(key = "empty_processing") {
                            EmptyStateCard(
                                message = if (hasActiveFilters) {
                                    "No records match your current search/filter."
                                } else {
                                    "No records in this sheet."
                                },
                            )
                        }
                    }
                } else {
                    items(state.unmatchedRecords, key = { "u_${it.id}" }) { entry ->
                        UnmatchedRecordCard(
                            entry = entry,
                            onDelete = { onDeleteUnmatchedEntry(entry.id) },
                        )
                    }
                    if (state.unmatchedRecords.isEmpty() && !state.isLoading) {
                        item(key = "empty_unmatched") {
                            EmptyStateCard(
                                message = if (hasActiveFilters) {
                                    "No unmatched records match the active filter."
                                } else {
                                    "No unmatched records yet for this region sheet."
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPartPicker) {
        PartNumberPickerDialog(
            partNumbers = state.availablePartNumbers,
            selectedPart = state.selectedPartNumber,
            onSelectPart = { chosen ->
                showPartPicker = false
                onPartFilterChange(chosen)
            },
            onDismiss = { showPartPicker = false },
        )
    }
}

@Composable
private fun SegmentedTabButton(
    title: String,
    selected: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = if (selected) accentColor else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = title,
                color = if (selected) Color.White else EpicColors.TextSecondary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DashboardOverviewCard(
    state: DashboardState,
    active: RegionSheetSummary?,
    formatter: NumberFormat,
    sheetMenuExpanded: Boolean,
    onExpandMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSwitchSheet: (Long) -> Unit,
    onDeleteSheet: (Long) -> Unit,
    onImportPdfClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onExportCsvClick: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, EpicColors.BorderLight),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Region Switcher Dropdown
            Box {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onExpandMenu)
                        .testTag("btn_sheet_selector"),
                    color = Color(0xFFF3F6FA),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EpicColors.BorderLight),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.TableView,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Active Region / PDF Sheet",
                                style = MaterialTheme.typography.bodySmall,
                                color = EpicColors.TextSecondary,
                            )
                            Text(
                                text = active?.name ?: "Select Region",
                                fontWeight = FontWeight.Bold,
                                color = EpicColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                        )
                    }
                }

                DropdownMenu(
                    expanded = sheetMenuExpanded,
                    onDismissRequest = onDismissMenu,
                ) {
                    state.sheets.forEach { sheet ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sheet.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${formatter.format(sheet.matchedCount)}/${formatter.format(sheet.totalRecords)} matched • ${sheet.unmatchedCount} unmatched",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = EpicColors.TextSecondary,
                                        )
                                    }
                                    if (sheet.sheetType != SheetType.BUNDLED_PDF) {
                                        IconButton(
                                            onClick = {
                                                onDismissMenu()
                                                onDeleteSheet(sheet.id)
                                            },
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Delete uploaded sheet",
                                                tint = EpicColors.NotFoundRedBg,
                                            )
                                        }
                                    }
                                }
                            },
                            onClick = {
                                onDismissMenu()
                                onSwitchSheet(sheet.id)
                            },
                        )
                    }
                }
            }

            // 3 Visual Stat KPI Pills + Rounded Progress Bar
            if (active != null) {
                val pending = (active.totalRecords - active.matchedCount).coerceAtLeast(0)
                val ratio = if (active.totalRecords > 0) {
                    (active.matchedCount.toFloat() / active.totalRecords.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatKpiTile(
                        label = "Total Rows",
                        value = formatter.format(active.totalRecords),
                        bg = Color(0xFFEAF0F7),
                        fg = EpicColors.NavyDark,
                        modifier = Modifier.weight(1f),
                    )
                    StatKpiTile(
                        label = "Matched",
                        value = formatter.format(active.matchedCount),
                        bg = EpicColors.FoundGreenSurface,
                        fg = EpicColors.FoundGreenDark,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_matched_progress"),
                    )
                    StatKpiTile(
                        label = "Pending",
                        value = formatter.format(pending),
                        bg = EpicColors.VerifyAmberSurface,
                        fg = EpicColors.VerifyAmberDark,
                        modifier = Modifier.weight(1f),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = EpicColors.FoundGreenBg,
                        trackColor = Color(0xFFE2E8F0),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${(ratio * 100).toInt()}% Complete • ${state.availablePartNumbers.size} Parts",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = EpicColors.TextSecondary,
                        )
                        Text(
                            text = "Unmatched Log: ${active.unmatchedCount}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = EpicColors.NotFoundRedDark,
                        )
                    }
                }
            }

            // Compact Import / Export Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImportPdfClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_import_pdf"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onImportCsvClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_import_csv"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import CSV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onExportCsvClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_export_csv"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EpicColors.NavyPrimary),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export CSV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (!state.importProgressMessage.isNullOrBlank()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = state.importProgressMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = EpicColors.NavyPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (!state.statusBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFEAF0F7),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.statusBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissBanner) {
                            Text("OK", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatKpiTile(
    label: String,
    value: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bg,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = fg,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProcessingSheetRecordCard(
    record: EpicRecord,
    onToggleMatch: () -> Unit,
    onMarkUnmatched: () -> Unit,
) {
    val isMatched = record.matchStatus == MatchStatus.MATCHED
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sheet_row_${record.serialNumber}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isMatched) EpicColors.FoundGreenSurface else Color.White,
        ),
        border = BorderStroke(
            width = if (isMatched) 2.dp else 1.dp,
            color = if (isMatched) EpicColors.FoundGreenBg else EpicColors.BorderLight,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isMatched) EpicColors.FoundGreenBg else Color(0xFFEAF0F7),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "SR",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isMatched) Color.White.copy(alpha = 0.85f) else EpicColors.TextSecondary,
                    )
                    Text(
                        text = "${record.serialNumber}",
                        color = if (isMatched) Color.White else EpicColors.NavyDark,
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = record.epicNumber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isMatched) EpicColors.FoundGreenDark else EpicColors.TextPrimary,
                    )
                    if (isMatched) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = EpicColors.FoundGreenBg,
                        ) {
                            Text(
                                text = "MATCHED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = buildString {
                        append("Part ${record.partNumber} • Page ${record.sourcePage}")
                        if (record.voterName.isNotBlank()) {
                            append(" • ${record.voterName}")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = EpicColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                shape = CircleShape,
                color = if (isMatched) EpicColors.FoundGreenBg else Color(0xFFECFDF3),
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMatch),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = if (isMatched) "Unmark Matched" else "Mark Matched",
                        tint = if (isMatched) Color.White else EpicColors.FoundGreenDark,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = EpicColors.NotFoundRedSurface,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMarkUnmatched),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Mark Unmatched",
                        tint = EpicColors.NotFoundRedBg,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UnmatchedRecordCard(
    entry: UnmatchedRecord,
    onDelete: () -> Unit,
) {
    val dateStr = remember(entry.recordedAtMs) {
        SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(entry.recordedAtMs))
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("unmatched_row_${entry.epicNormalized}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = EpicColors.NotFoundRedSurface),
        border = BorderStroke(1.dp, EpicColors.NotFoundRedBg.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = entry.epicNumber,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleMedium,
                    color = EpicColors.NotFoundRedDark,
                )
                val metaText = buildString {
                    if (entry.serialNumber != null) append("Sr #${entry.serialNumber} • ")
                    if (entry.partNumber != null) append("Part ${entry.partNumber} • ")
                    append("${entry.capturedVia} • $dateStr")
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = EpicColors.TextPrimary,
                )
                Text(
                    text = entry.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = EpicColors.TextSecondary,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Remove unmatched entry",
                    tint = EpicColors.NotFoundRedDark,
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, EpicColors.BorderLight),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = EpicColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
        )
    }
}

@Composable
private fun PartNumberPickerDialog(
    partNumbers: List<Int>,
    selectedPart: Int?,
    onSelectPart: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var partQuery by remember { mutableStateOf("") }
    val filtered = remember(partNumbers, partQuery) {
        val q = partQuery.trim()
        if (q.isEmpty()) partNumbers else partNumbers.filter { it.toString().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("part_picker_dialog"),
        title = { Text("Filter by Part Number", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = partQuery,
                    onValueChange = { partQuery = it.filter { ch -> ch.isDigit() } },
                    placeholder = { Text("Type part number (e.g. 302)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("part_search_input"),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPart(null) }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("part_option_all"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("All Part Numbers", fontWeight = FontWeight.Bold)
                            if (selectedPart == null) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = EpicColors.FoundGreenBg)
                            }
                        }
                        HorizontalDivider()
                    }
                    items(filtered, key = { it }) { part ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPart(part) }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("part_option_$part"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Part #$part", fontWeight = FontWeight.SemiBold)
                            if (selectedPart == part) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = EpicColors.FoundGreenBg)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
fun AllMatchedCelebrationDialog(
    sheet: RegionSheetSummary,
    onExportMatchedCsv: () -> Unit,
    onDismiss: () -> Unit,
) {
    val formatter = NumberFormat.getIntegerInstance(Locale.US)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("all_matched_popup"),
        icon = {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "All Matched",
                tint = EpicColors.FoundGreenBg,
                modifier = Modifier.size(48.dp),
            )
        },
        title = {
            Text(
                text = "All Matched!",
                fontWeight = FontWeight.ExtraBold,
                color = EpicColors.FoundGreenDark,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = "All ${formatter.format(sheet.totalRecords)} records in \"${sheet.name}\" are verified and marked GREEN.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onExportMatchedCsv()
                },
                colors = ButtonDefaults.buttonColors(containerColor = EpicColors.FoundGreenBg),
            ) {
                Text("Export Sheet CSV", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("btn_all_matched_ok")) {
                Text("Continue", fontWeight = FontWeight.Bold)
            }
        },
    )
}
