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
import androidx.compose.material.icons.filled.PictureAsPdf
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
    onExportPdfClick: (DashboardTab) -> Unit,
    onShareCsvClick: (DashboardTab) -> Unit,
    onSharePdfClick: (DashboardTab) -> Unit,
    onDismissBanner: () -> Unit,
    onBackHome: () -> Unit,
) {
    val active = state.activeSheet
    val displayStats = state.displayStats
    val formatter = NumberFormat.getIntegerInstance(Locale.US)
    var sheetMenuExpanded by remember { mutableStateOf(false) }
    var shareMenuExpanded by remember { mutableStateOf(false) }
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
                    Box {
                        IconButton(
                            onClick = { shareMenuExpanded = true },
                            modifier = Modifier.testTag("btn_dashboard_share_csv"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Share Active Sheet",
                                tint = Color.White,
                            )
                        }
                        DropdownMenu(
                            expanded = shareMenuExpanded,
                            onDismissRequest = { shareMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Share as PDF") },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                                onClick = {
                                    shareMenuExpanded = false
                                    onSharePdfClick(state.selectedTab)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Share as CSV") },
                                leadingIcon = { Icon(Icons.Filled.TableView, contentDescription = null) },
                                onClick = {
                                    shareMenuExpanded = false
                                    onShareCsvClick(state.selectedTab)
                                },
                            )
                        }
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
            // Compact Top Control Panel: Segmented Tabs + Search + Dense Filters
            Surface(
                color = Color.White,
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE9EFF6))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SegmentedTabButton(
                            title = "Sheet (${formatter.format(displayStats.totalRecords)})",
                            selected = state.selectedTab == DashboardTab.PROCESSING_SHEET,
                            accentColor = EpicColors.NavyPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_processing_sheet"),
                            onClick = { onSelectTab(DashboardTab.PROCESSING_SHEET) },
                        )
                        SegmentedTabButton(
                            title = "Unmatched (${formatter.format(displayStats.unmatchedCount)})",
                            selected = state.selectedTab == DashboardTab.UNMATCHED_SHEET,
                            accentColor = EpicColors.NotFoundRedBg,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_unmatched_sheet"),
                            onClick = { onSelectTab(DashboardTab.UNMATCHED_SHEET) },
                        )
                    }

                    // Compact Search Input
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = {
                            Text(
                                text = if (state.selectedTab == DashboardTab.PROCESSING_SHEET) {
                                    "Search Sr, EPIC, Part, Name..."
                                } else {
                                    "Search unmatched EPIC, Sr, reason..."
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 13.sp,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = EpicColors.NavyPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color(0xFFF8FAFC),
                            focusedContainerColor = Color.White,
                            unfocusedBorderColor = EpicColors.BorderLight,
                            focusedBorderColor = EpicColors.NavyPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .testTag("dashboard_search_input"),
                    )

                    // Dense Horizontal Filter Chips: Part #, All, Matched, Remaining
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = state.selectedPartNumber != null,
                            onClick = { showPartPicker = true },
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("chip_filter_part"),
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.FilterList,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = state.selectedPartNumber?.let { "Part #$it" } ?: "Part: All",
                                    fontSize = 12.sp,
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
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("chip_filter_all"),
                                label = { Text("All", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            )
                            FilterChip(
                                selected = state.filter == RecordFilter.MATCHED,
                                onClick = { onFilterChange(RecordFilter.MATCHED) },
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("chip_filter_matched"),
                                label = { Text("Matched", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EpicColors.FoundGreenBg,
                                    selectedLabelColor = Color.White,
                                ),
                            )
                            FilterChip(
                                selected = state.filter == RecordFilter.PENDING,
                                onClick = { onFilterChange(RecordFilter.PENDING) },
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("chip_filter_pending"),
                                label = { Text("Remaining", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EpicColors.VerifyAmberBg,
                                    selectedLabelColor = Color.White,
                                ),
                            )
                        }

                        if (hasActiveFilters) {
                            TextButton(
                                onClick = onClearFilters,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("chip_clear_filters"),
                            ) {
                                Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Scrollable Multi-Row Table + Overview Header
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
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        onKpiAllClick = {
                            onSelectTab(DashboardTab.PROCESSING_SHEET)
                            onFilterChange(RecordFilter.ALL)
                        },
                        onKpiMatchedClick = {
                            onSelectTab(DashboardTab.PROCESSING_SHEET)
                            onFilterChange(RecordFilter.MATCHED)
                        },
                        onKpiRemainingClick = {
                            onSelectTab(DashboardTab.PROCESSING_SHEET)
                            onFilterChange(RecordFilter.PENDING)
                        },
                        onKpiUnmatchedClick = {
                            onSelectTab(DashboardTab.UNMATCHED_SHEET)
                        },
                        onImportPdfClick = onImportPdfClick,
                        onImportCsvClick = onImportCsvClick,
                        onExportPdfClick = { onExportPdfClick(state.selectedTab) },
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
                    item(key = "table_col_header") {
                        CompactTableHeaderRow()
                    }
                    items(state.processingRecords, key = { "p_${it.id}" }) { record ->
                        CompactProcessingSheetRow(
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
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Load More (${state.processingRecords.size} shown)")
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
                        CompactUnmatchedRow(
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
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
        color = if (selected) accentColor else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = title,
                color = if (selected) Color.White else EpicColors.TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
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
    onKpiAllClick: () -> Unit,
    onKpiMatchedClick: () -> Unit,
    onKpiRemainingClick: () -> Unit,
    onKpiUnmatchedClick: () -> Unit,
    onImportPdfClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onExportPdfClick: () -> Unit,
    onExportCsvClick: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, EpicColors.BorderLight),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Compact Region Selector Row
            Box {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onExpandMenu)
                        .testTag("btn_sheet_selector"),
                    color = Color(0xFFF3F6FA),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EpicColors.BorderLight),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Filled.TableView,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = active?.name ?: "Select Region Sheet",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = EpicColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = EpicColors.NavyPrimary,
                            modifier = Modifier.size(18.dp),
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

            // 4 Interactive KPI Tiles: Total | Matched | Remaining | Unmatched
            if (active != null) {
                val stats = state.displayStats
                val remaining = stats.remainingCount
                val ratio = if (stats.totalRecords > 0) {
                    (stats.matchedCount.toFloat() / stats.totalRecords.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val pctText = String.format(Locale.US, "%.1f%%", ratio * 100f)

                if (state.isScopeFiltered) {
                    val scopeParts = buildList {
                        state.selectedPartNumber?.let { add("Part #$it") }
                        if (state.searchQuery.isNotBlank()) add("\"${state.searchQuery.trim()}\"")
                    }.joinToString(" • ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFEEF4FB))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Stats for $scopeParts",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = EpicColors.NavyPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_kpi_scope_label"),
                        )
                        Text(
                            text = "$pctText matched",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = EpicColors.FoundGreenDark,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatKpiTile(
                        label = "Total",
                        value = formatter.format(stats.totalRecords),
                        bg = Color(0xFFEAF0F7),
                        fg = EpicColors.NavyDark,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_total"),
                        onClick = onKpiAllClick,
                    )
                    StatKpiTile(
                        label = "Matched",
                        value = formatter.format(stats.matchedCount),
                        bg = EpicColors.FoundGreenSurface,
                        fg = EpicColors.FoundGreenDark,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_matched_progress"),
                        onClick = onKpiMatchedClick,
                    )
                    StatKpiTile(
                        label = "Remaining",
                        value = formatter.format(remaining),
                        bg = EpicColors.VerifyAmberSurface,
                        fg = EpicColors.VerifyAmberDark,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_remaining"),
                        onClick = onKpiRemainingClick,
                    )
                    StatKpiTile(
                        label = "Unmatched",
                        value = formatter.format(stats.unmatchedCount),
                        bg = EpicColors.NotFoundRedSurface,
                        fg = EpicColors.NotFoundRedDark,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_unmatched"),
                        onClick = onKpiUnmatchedClick,
                    )
                }

                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = EpicColors.FoundGreenBg,
                    trackColor = Color(0xFFE2E8F0),
                )
            }

            // 4 Compact Import / Export Actions: + PDF | + CSV | Export PDF | Export CSV
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onImportPdfClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("btn_import_pdf"),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("PDF In", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onImportCsvClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("btn_import_csv"),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("CSV In", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                Button(
                    onClick = onExportPdfClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("btn_export_pdf"),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF991B1B)),
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("PDF Out", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                Button(
                    onClick = onExportCsvClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("btn_export_csv"),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EpicColors.NavyPrimary),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("CSV Out", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            if (!state.importProgressMessage.isNullOrBlank()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = state.importProgressMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = EpicColors.NavyPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (!state.statusBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFEAF0F7),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onDismissBanner,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bg,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CompactTableHeaderRow() {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFE2E8F0),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("SR#", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EpicColors.NavyDark, modifier = Modifier.width(56.dp))
            Text("EPIC NUMBER", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EpicColors.NavyDark, modifier = Modifier.weight(1f))
            Text("PART/PG", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EpicColors.NavyDark, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
            Text("ACT", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EpicColors.NavyDark, modifier = Modifier.width(68.dp), textAlign = TextAlign.End)
        }
    }
}

/**
 * Dense multi-row compact item (~42-46dp tall) so 10-15+ records fit on a single screen.
 */
@Composable
private fun CompactProcessingSheetRow(
    record: EpicRecord,
    onToggleMatch: () -> Unit,
    onMarkUnmatched: () -> Unit,
) {
    val isMatched = record.matchStatus == MatchStatus.MATCHED
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sheet_row_${record.serialNumber}"),
        shape = RoundedCornerShape(9.dp),
        color = if (isMatched) EpicColors.FoundGreenSurface else Color.White,
        border = BorderStroke(
            width = if (isMatched) 1.5.dp else 0.8.dp,
            color = if (isMatched) EpicColors.FoundGreenBg else EpicColors.BorderLight,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (isMatched) EpicColors.FoundGreenBg else Color(0xFFEAF0F7),
                modifier = Modifier.width(54.dp),
            ) {
                Text(
                    text = "#${record.serialNumber}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isMatched) Color.White else EpicColors.NavyDark,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = record.epicNumber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isMatched) EpicColors.FoundGreenDark else EpicColors.TextPrimary,
                        maxLines = 1,
                    )
                    if (isMatched) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(EpicColors.FoundGreenBg),
                        )
                    }
                }
                if (record.voterName.isNotBlank()) {
                    Text(
                        text = record.voterName,
                        fontSize = 11.sp,
                        color = EpicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(
                text = "P${record.partNumber}•${record.sourcePage}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = EpicColors.TextSecondary,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.width(62.dp),
            )

            Surface(
                shape = CircleShape,
                color = if (isMatched) EpicColors.FoundGreenBg else Color(0xFFECFDF3),
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMatch),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = if (isMatched) "Unmark Matched" else "Mark Matched",
                        tint = if (isMatched) Color.White else EpicColors.FoundGreenDark,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = EpicColors.NotFoundRedSurface,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMarkUnmatched),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Mark Unmatched",
                        tint = EpicColors.NotFoundRedBg,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactUnmatchedRow(
    entry: UnmatchedRecord,
    onDelete: () -> Unit,
) {
    val dateStr = remember(entry.recordedAtMs) {
        SimpleDateFormat("dd/MM HH:mm", Locale.US).format(Date(entry.recordedAtMs))
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("unmatched_row_${entry.epicNormalized}"),
        shape = RoundedCornerShape(9.dp),
        color = EpicColors.NotFoundRedSurface,
        border = BorderStroke(0.8.dp, EpicColors.NotFoundRedBg.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.epicNumber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = EpicColors.NotFoundRedDark,
                    )
                    Text(
                        text = buildString {
                            if (entry.serialNumber != null) append("#${entry.serialNumber} ")
                            if (entry.partNumber != null) append("P${entry.partNumber} ")
                            append("(${entry.capturedVia} $dateStr)")
                        },
                        fontSize = 11.sp,
                        color = EpicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = entry.reason,
                    fontSize = 11.sp,
                    color = EpicColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Remove unmatched entry",
                    tint = EpicColors.NotFoundRedDark,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, EpicColors.BorderLight),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = EpicColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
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
