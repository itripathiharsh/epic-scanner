package com.epicscanner.offline

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.ui.AppScreen
import com.epicscanner.offline.ui.DashboardTab
import com.epicscanner.offline.ui.MainUiState
import com.epicscanner.offline.ui.MainViewModel
import com.epicscanner.offline.ui.screens.AllMatchedCelebrationDialog
import com.epicscanner.offline.ui.screens.ForceUpdateDialog
import com.epicscanner.offline.ui.screens.FoundScreen
import com.epicscanner.offline.ui.screens.HomeScreen
import com.epicscanner.offline.ui.screens.ManualSearchScreen
import com.epicscanner.offline.ui.screens.NotFoundScreen
import com.epicscanner.offline.ui.screens.ProcessingScreen
import com.epicscanner.offline.ui.screens.ScannerScreen
import com.epicscanner.offline.ui.screens.SettingsScreen
import com.epicscanner.offline.ui.screens.SheetDashboardScreen
import com.epicscanner.offline.ui.screens.VerifyScanScreen
import com.epicscanner.offline.ui.theme.EpicScannerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EpicScannerApp
        setContent {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(
                    repository = app.container.repository,
                    updateManager = app.container.updateManager,
                    pdfImporter = app.container.pdfImporter,
                ),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            val context = LocalContext.current
            val scope = rememberCoroutineScope()

            var pendingExportCsvContent by remember { mutableStateOf<String?>(null) }
            var pendingPdfExportTab by remember { mutableStateOf<DashboardTab?>(null) }

            val pdfPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    val filename = queryDisplayFilename(context, uri, "region_upload.pdf")
                    viewModel.openDashboard(DashboardTab.PROCESSING_SHEET)
                    viewModel.importRegionPdfUri(uri, filename)
                }
            }

            val csvPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    val filename = queryDisplayFilename(context, uri, "sheet_import.csv")
                    scope.launch {
                        val content = withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                                it.readText()
                            }.orEmpty()
                        }
                        viewModel.openDashboard(DashboardTab.PROCESSING_SHEET)
                        viewModel.importCsvText(content, filename)
                    }
                }
            }

            val createExportCsvLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/csv"),
            ) { uri: Uri? ->
                val csvPayload = pendingExportCsvContent
                pendingExportCsvContent = null
                if (uri != null && csvPayload != null) {
                    scope.launch(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(csvPayload)
                        }
                    }
                }
            }

            val createExportPdfLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/pdf"),
            ) { uri: Uri? ->
                val exportTab = pendingPdfExportTab
                pendingPdfExportTab = null
                if (uri != null && exportTab != null) {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    viewModel.writeDashboardPdfExport(out, exportTab)
                                } ?: error("Unable to open output file")
                            }
                        }
                    }
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.onAppResumed { installIntent ->
                            context.startActivity(installIntent)
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            EpicScannerTheme {
                BackHandler(
                    enabled = uiState.isUpdateGateLocked || uiState.currentScreen != AppScreen.HOME,
                ) {
                    if (!uiState.isUpdateGateLocked) {
                        viewModel.navigateHome()
                    }
                }

                EpicScannerNavHost(
                    uiState = uiState,
                    onScanClick = viewModel::openScanner,
                    onManualSearchClick = { viewModel.openManualSearch("") },
                    onOpenDashboardClick = { tab -> viewModel.openDashboard(tab) },
                    onUploadPdfClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    onImportCsvClick = {
                        csvPickerLauncher.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain"),
                        )
                    },
                    onExportProcessingCsvClick = {
                        scope.launch {
                            val (name, csv) = viewModel.generateProcessingSheetCsvExport()
                            pendingExportCsvContent = csv
                            createExportCsvLauncher.launch(name)
                        }
                    },
                    onExportUnmatchedCsvClick = {
                        scope.launch {
                            val (name, csv) = viewModel.generateUnmatchedSheetCsvExport()
                            pendingExportCsvContent = csv
                            createExportCsvLauncher.launch(name)
                        }
                    },
                    onExportPdfClick = { tab ->
                        pendingPdfExportTab = tab
                        createExportPdfLauncher.launch(viewModel.getSuggestedPdfFilename(tab))
                    },
                    onShareCsvClick = { tab ->
                        scope.launch {
                            val (name, csv) = if (tab == DashboardTab.PROCESSING_SHEET) {
                                viewModel.generateProcessingSheetCsvExport()
                            } else {
                                viewModel.generateUnmatchedSheetCsvExport()
                            }
                            shareFileViaFileProvider(context, name, "text/csv") { it.writeText(csv, Charsets.UTF_8) }
                        }
                    },
                    onSharePdfClick = { tab ->
                        scope.launch {
                            val name = viewModel.getSuggestedPdfFilename(tab)
                            shareFileViaFileProvider(context, name, "application/pdf") { file ->
                                file.outputStream().use { out ->
                                    viewModel.writeDashboardPdfExport(out, tab)
                                }
                            }
                        }
                    },
                    onSettingsClick = viewModel::openSettings,
                    onTorchToggle = viewModel::setTorchEnabled,
                    onLiveOcrUpdate = viewModel::onLiveOcrUpdate,
                    onCaptureStarted = viewModel::startReadingCapture,
                    onManualCaptureResult = viewModel::onManualCaptureOcrResult,
                    onVerifyEpicChange = viewModel::updateVerifyEpicInput,
                    onSelectVerifyCandidate = viewModel::selectVerifyCandidate,
                    onSubmitVerify = viewModel::submitVerifiedEpic,
                    onManualEpicChange = viewModel::updateManualEpicInput,
                    onSubmitManual = viewModel::submitManualSearch,
                    onManualCorrection = { epic -> viewModel.openManualSearch(epic) },
                    onMarkFoundMatched = viewModel::markFoundRecordsMatched,
                    onMarkFoundUnmatched = viewModel::markFoundRecordUnmatched,
                    onSelectDashboardTab = viewModel::selectDashboardTab,
                    onDashboardSearchChange = viewModel::updateDashboardSearch,
                    onDashboardFilterChange = viewModel::updateDashboardFilter,
                    onDashboardPartFilterChange = viewModel::updateDashboardPartNumber,
                    onDashboardClearFilters = viewModel::clearDashboardFilters,
                    onLoadMoreDashboardRecords = viewModel::loadMoreDashboardRecords,
                    onSwitchSheet = viewModel::switchActiveSheet,
                    onDeleteSheet = viewModel::deleteSheet,
                    onToggleMatchRecord = viewModel::toggleRecordMatchFromDashboard,
                    onMarkDashboardUnmatched = viewModel::markDashboardRecordUnmatched,
                    onDeleteUnmatchedEntry = viewModel::deleteUnmatchedEntry,
                    onDismissDashboardBanner = viewModel::clearDashboardBanner,
                    onVerifyIntegrityClick = viewModel::refreshDatabaseIntegrity,
                    onCheckUpdatesClick = viewModel::checkForUpdatesNow,
                    onUpdateFeedUrlChange = viewModel::updateFeedUrlInput,
                    onSaveFeedUrlClick = viewModel::saveAndCheckUpdateFeedUrl,
                    onResetFeedUrlClick = {
                        viewModel.resetUpdateFeedUrl()
                        viewModel.checkForUpdatesNow()
                    },
                    onBackHome = viewModel::navigateHome,
                )

                uiState.allMatchedCelebrationSheet?.let { completedSheet ->
                    AllMatchedCelebrationDialog(
                        sheet = completedSheet,
                        onExportMatchedCsv = {
                            scope.launch {
                                val (name, csv) = viewModel.generateProcessingSheetCsvExport()
                                pendingExportCsvContent = csv
                                createExportCsvLauncher.launch(name)
                            }
                        },
                        onDismiss = viewModel::dismissAllMatchedCelebration,
                    )
                }

                val updateRequired = uiState.updateGateState as? UpdateGateState.UpdateRequired
                if (updateRequired != null) {
                    ForceUpdateDialog(
                        updateState = updateRequired,
                        currentVersionName = uiState.currentVersionName,
                        currentVersionCode = uiState.currentVersionCode,
                        onStartDownloadAndInstall = {
                            viewModel.startUpdateDownloadAndInstall { installIntent ->
                                context.startActivity(installIntent)
                            }
                        },
                        onInstallApkFile = { apkFile ->
                            viewModel.installPreparedApk(apkFile) { installIntent ->
                                context.startActivity(installIntent)
                            }
                        },
                        onOpenUnknownSourcesSettings = {
                            viewModel.buildUnknownSourcesIntent()?.let { context.startActivity(it) }
                        },
                        onRecheckUpdateStatus = viewModel::checkForUpdatesNow,
                    )
                }
            }
        }
    }
}

private fun queryDisplayFilename(context: Context, uri: Uri, fallback: String): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val name = c.getString(0)
            if (!name.isNullOrBlank()) return name
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: fallback
}

private suspend fun shareFileViaFileProvider(
    context: Context,
    filename: String,
    mimeType: String,
    writer: suspend (File) -> Unit,
) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
        val out = File(dir, filename)
        writer(out)
        out
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Export Sheet"))
}

@Composable
fun EpicScannerNavHost(
    uiState: MainUiState,
    onScanClick: () -> Unit,
    onManualSearchClick: () -> Unit,
    onOpenDashboardClick: (DashboardTab) -> Unit,
    onUploadPdfClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onExportProcessingCsvClick: () -> Unit,
    onExportUnmatchedCsvClick: () -> Unit,
    onExportPdfClick: (DashboardTab) -> Unit,
    onShareCsvClick: (DashboardTab) -> Unit,
    onSharePdfClick: (DashboardTab) -> Unit,
    onSettingsClick: () -> Unit,
    onTorchToggle: (Boolean) -> Unit,
    onLiveOcrUpdate: (com.epicscanner.offline.domain.ocr.OcrFrameAnalysis) -> Unit,
    onCaptureStarted: () -> Unit,
    onManualCaptureResult: (com.epicscanner.offline.domain.ocr.OcrFrameAnalysis) -> Unit,
    onVerifyEpicChange: (String) -> Unit,
    onSelectVerifyCandidate: (com.epicscanner.offline.domain.ocr.OcrCandidate) -> Unit,
    onSubmitVerify: () -> Unit,
    onManualEpicChange: (String) -> Unit,
    onSubmitManual: () -> Unit,
    onManualCorrection: (String) -> Unit,
    onMarkFoundMatched: (List<Int>) -> Unit,
    onMarkFoundUnmatched: (com.epicscanner.offline.data.model.EpicRecord) -> Unit,
    onSelectDashboardTab: (DashboardTab) -> Unit,
    onDashboardSearchChange: (String) -> Unit,
    onDashboardFilterChange: (com.epicscanner.offline.data.model.RecordFilter) -> Unit,
    onDashboardPartFilterChange: (Int?) -> Unit,
    onDashboardClearFilters: () -> Unit,
    onLoadMoreDashboardRecords: () -> Unit,
    onSwitchSheet: (Long) -> Unit,
    onDeleteSheet: (Long) -> Unit,
    onToggleMatchRecord: (com.epicscanner.offline.data.model.EpicRecord) -> Unit,
    onMarkDashboardUnmatched: (com.epicscanner.offline.data.model.EpicRecord) -> Unit,
    onDeleteUnmatchedEntry: (Long) -> Unit,
    onDismissDashboardBanner: () -> Unit,
    onVerifyIntegrityClick: () -> Unit,
    onCheckUpdatesClick: () -> Unit,
    onUpdateFeedUrlChange: (String) -> Unit,
    onSaveFeedUrlClick: () -> Unit,
    onResetFeedUrlClick: () -> Unit,
    onBackHome: () -> Unit,
) {
    when (uiState.currentScreen) {
        AppScreen.HOME -> HomeScreen(
            uiState = uiState,
            onScanClick = onScanClick,
            onManualSearchClick = onManualSearchClick,
            onOpenDashboardClick = { onOpenDashboardClick(DashboardTab.PROCESSING_SHEET) },
            onUploadPdfClick = onUploadPdfClick,
            onSettingsClick = onSettingsClick,
        )

        AppScreen.SCANNER -> ScannerScreen(
            statusMessage = uiState.scannerStatusMessage,
            isTorchEnabled = uiState.isTorchEnabled,
            onTorchToggle = onTorchToggle,
            onLiveOcrUpdate = onLiveOcrUpdate,
            onCaptureStarted = onCaptureStarted,
            onManualCaptureResult = onManualCaptureResult,
            onManualEntryClick = onManualSearchClick,
            onBackClick = onBackHome,
        )

        AppScreen.PROCESSING -> ProcessingScreen(
            message = uiState.processingMessage,
        )

        AppScreen.FOUND -> {
            val found = uiState.searchOutcome as? SearchOutcome.Found
            if (found != null) {
                FoundScreen(
                    outcome = found,
                    onMarkMatched = onMarkFoundMatched,
                    onMarkUnmatched = onMarkFoundUnmatched,
                    onOpenDashboard = { onOpenDashboardClick(DashboardTab.PROCESSING_SHEET) },
                    onOpenUnmatchedSheet = { onOpenDashboardClick(DashboardTab.UNMATCHED_SHEET) },
                    onScanNext = onScanClick,
                    onBackHome = onBackHome,
                )
            } else {
                onBackHome()
            }
        }

        AppScreen.NOT_FOUND -> {
            val notFound = uiState.searchOutcome as? SearchOutcome.NotFound
            if (notFound != null) {
                NotFoundScreen(
                    outcome = notFound,
                    onOpenUnmatchedSheet = { onOpenDashboardClick(DashboardTab.UNMATCHED_SHEET) },
                    onScanAgain = onScanClick,
                    onManualCorrection = { onManualCorrection(notFound.queryEpic) },
                    onBackHome = onBackHome,
                )
            } else {
                onBackHome()
            }
        }

        AppScreen.VERIFY_SCAN -> VerifyScanScreen(
            state = uiState.verifyScan,
            onEpicChange = onVerifyEpicChange,
            onSelectCandidate = onSelectVerifyCandidate,
            onSearchClick = onSubmitVerify,
            onRetakeClick = onScanClick,
            onBackHome = onBackHome,
        )

        AppScreen.MANUAL_SEARCH -> ManualSearchScreen(
            input = uiState.manualEpicInput,
            validationError = uiState.manualValidationError,
            onInputChange = onManualEpicChange,
            onSubmitSearch = onSubmitManual,
            onOpenScanner = onScanClick,
            onBackHome = onBackHome,
        )

        AppScreen.DASHBOARD -> SheetDashboardScreen(
            state = uiState.dashboard,
            onSelectTab = onSelectDashboardTab,
            onSearchChange = onDashboardSearchChange,
            onFilterChange = onDashboardFilterChange,
            onPartFilterChange = onDashboardPartFilterChange,
            onClearFilters = onDashboardClearFilters,
            onLoadMore = onLoadMoreDashboardRecords,
            onSwitchSheet = onSwitchSheet,
            onDeleteSheet = onDeleteSheet,
            onToggleMatchRecord = onToggleMatchRecord,
            onMarkRecordUnmatched = onMarkDashboardUnmatched,
            onDeleteUnmatchedEntry = onDeleteUnmatchedEntry,
            onImportPdfClick = onUploadPdfClick,
            onImportCsvClick = onImportCsvClick,
            onExportProcessingCsvClick = onExportProcessingCsvClick,
            onExportUnmatchedCsvClick = onExportUnmatchedCsvClick,
            onExportPdfClick = onExportPdfClick,
            onShareCsvClick = onShareCsvClick,
            onSharePdfClick = onSharePdfClick,
            onDismissBanner = onDismissDashboardBanner,
            onBackHome = onBackHome,
        )

        AppScreen.SETTINGS -> SettingsScreen(
            metadata = uiState.dbMetadata,
            isRefreshing = uiState.dbLoading,
            updateGateState = uiState.updateGateState,
            updateFeedUrlInput = uiState.updateFeedUrlInput,
            updateFeedUrlMessage = uiState.updateFeedUrlMessage,
            onVerifyIntegrityClick = onVerifyIntegrityClick,
            onCheckUpdatesClick = onCheckUpdatesClick,
            onUpdateFeedUrlChange = onUpdateFeedUrlChange,
            onSaveFeedUrlClick = onSaveFeedUrlClick,
            onResetFeedUrlClick = onResetFeedUrlClick,
            onBackHome = onBackHome,
        )
    }
}
