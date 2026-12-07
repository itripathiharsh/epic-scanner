package com.epicscanner.offline.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.epicscanner.offline.BuildConfig
import com.epicscanner.offline.data.db.EpicRepository
import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.DatabaseMetadata
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.data.sheets.PdfExportFormatter
import com.epicscanner.offline.data.sheets.RegionPdfImporter
import com.epicscanner.offline.data.sheets.SheetCsvCodec
import com.epicscanner.offline.data.sheets.SheetPdfExporter
import com.epicscanner.offline.data.update.AppUpdateManager
import com.epicscanner.offline.data.update.UpdateDownloadPhase
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.domain.ocr.EpicValidator
import com.epicscanner.offline.domain.ocr.OcrCandidate
import com.epicscanner.offline.domain.ocr.OcrFrameAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

enum class AppScreen {
    HOME,
    SCANNER,
    PROCESSING,
    FOUND,
    NOT_FOUND,
    VERIFY_SCAN,
    MANUAL_SEARCH,
    DASHBOARD,
    SETTINGS,
}

enum class DashboardTab {
    PROCESSING_SHEET,
    UNMATCHED_SHEET,
}

@Immutable
data class DashboardState(
    val sheets: List<RegionSheetSummary> = emptyList(),
    val activeSheetId: Long = 1L,
    val selectedTab: DashboardTab = DashboardTab.PROCESSING_SHEET,
    val searchQuery: String = "",
    val filter: RecordFilter = RecordFilter.ALL,
    val selectedPartNumber: Int? = null,
    val availablePartNumbers: List<Int> = emptyList(),
    val processingRecords: List<EpicRecord> = emptyList(),
    val unmatchedRecords: List<UnmatchedRecord> = emptyList(),
    val scopedStats: DashboardStats = DashboardStats(),
    val currentLimit: Int = PAGE_STEP,
    val hasMoreRecords: Boolean = false,
    val isLoading: Boolean = false,
    val importProgressMessage: String? = null,
    val statusBanner: String? = null,
) {
    val activeSheet: RegionSheetSummary?
        get() = sheets.firstOrNull { it.id == activeSheetId } ?: sheets.firstOrNull()

    val isScopeFiltered: Boolean
        get() = selectedPartNumber != null || searchQuery.isNotBlank()

    val displayStats: DashboardStats
        get() = if (isScopeFiltered) {
            scopedStats
        } else if (scopedStats.totalRecords > 0 || scopedStats.unmatchedCount > 0) {
            scopedStats
        } else {
            DashboardStats(
                totalRecords = activeSheet?.totalRecords ?: 0,
                matchedCount = activeSheet?.matchedCount ?: 0,
                unmatchedCount = activeSheet?.unmatchedCount ?: 0,
            )
        }

    companion object {
        const val PAGE_STEP = 200
    }
}

@Immutable
data class VerifyScanState(
    val editableEpic: String = "",
    val candidates: List<OcrCandidate> = emptyList(),
    val reason: String = "Please verify the detected EPIC number.",
    val validationError: String? = null,
)

@Immutable
data class MainUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val processingMessage: String = "Reading EPIC Number...",
    val dbReady: Boolean = false,
    val dbLoading: Boolean = true,
    val dbMetadata: DatabaseMetadata? = null,
    val searchOutcome: SearchOutcome? = null,
    val verifyScan: VerifyScanState = VerifyScanState(),
    val manualEpicInput: String = "",
    val manualValidationError: String? = null,
    val scannerStatusMessage: String = "Align the 10-character EPIC number inside the box",
    val isTorchEnabled: Boolean = false,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val updateGateState: UpdateGateState = UpdateGateState.Checking,
    val updateFeedUrlInput: String = BuildConfig.DEFAULT_UPDATE_MANIFEST_URL,
    val updateFeedUrlMessage: String? = null,
    val dashboard: DashboardState = DashboardState(),
    val allMatchedCelebrationSheet: RegionSheetSummary? = null,
) {
    val isUpdateGateLocked: Boolean
        get() = updateGateState is UpdateGateState.UpdateRequired
}

class MainViewModel(
    private val repository: EpicRepository,
    private val updateManager: AppUpdateManager? = null,
    private val pdfImporter: RegionPdfImporter? = null,
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
    private val appVersionName: String = BuildConfig.VERSION_NAME,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MainUiState(
            currentVersionCode = appVersionCode,
            currentVersionName = appVersionName,
            updateFeedUrlInput = updateManager?.getManifestUrl() ?: BuildConfig.DEFAULT_UPDATE_MANIFEST_URL,
            updateGateState = updateManager?.loadInitialGateState(appVersionCode)
                ?: UpdateGateState.OfflineSkipped(
                    manifestUrl = "",
                    statusMessage = "Auto-update disabled in test harness.",
                ),
        ),
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private var dashboardRefreshJob: Job? = null

    init {
        initializeDatabase()
        if (updateManager != null) {
            checkForUpdatesNow()
        }
    }

    fun initializeDatabase() {
        viewModelScope.launch {
            _uiState.update { it.copy(dbLoading = true) }
            val meta = repository.warmup()
            val sheets = repository.listSheets()
            val activeId = repository.getActiveSheetId()
            _uiState.update {
                it.copy(
                    dbLoading = false,
                    dbReady = meta.integrityStatus == IntegrityStatus.VERIFIED,
                    dbMetadata = meta,
                    dashboard = it.dashboard.copy(
                        sheets = sheets,
                        activeSheetId = activeId,
                    ),
                )
            }
            refreshDashboardData()
        }
    }

    fun refreshDatabaseIntegrity() {
        viewModelScope.launch {
            _uiState.update { it.copy(dbLoading = true) }
            val meta = repository.getDatabaseMetadata(verifyFullIntegrity = true)
            _uiState.update {
                it.copy(
                    dbLoading = false,
                    dbReady = meta.integrityStatus == IntegrityStatus.VERIFIED,
                    dbMetadata = meta,
                )
            }
        }
    }

    // ---- Auto-Update Controls ----

    fun checkForUpdatesNow() {
        val manager = updateManager ?: return
        viewModelScope.launch {
            val currentGate = _uiState.value.updateGateState
            if (currentGate is UpdateGateState.UpdateRequired &&
                currentGate.downloadPhase is UpdateDownloadPhase.Downloading
            ) {
                return@launch
            }
            if (currentGate !is UpdateGateState.UpdateRequired) {
                _uiState.update { it.copy(updateGateState = UpdateGateState.Checking) }
            }
            val nextState = manager.checkForUpdates(appVersionCode)
            _uiState.update { state ->
                val mergedState = if (
                    nextState is UpdateGateState.UpdateRequired &&
                    state.updateGateState is UpdateGateState.UpdateRequired &&
                    state.updateGateState.manifest.latestVersionCode == nextState.manifest.latestVersionCode &&
                    state.updateGateState.downloadPhase !is UpdateDownloadPhase.Idle
                ) {
                    nextState.copy(downloadPhase = state.updateGateState.downloadPhase)
                } else {
                    nextState
                }
                val resultMessage = when (mergedState) {
                    is UpdateGateState.UpToDate ->
                        "Up to date (v$appVersionName • build $appVersionCode)"
                    is UpdateGateState.OfflineSkipped ->
                        mergedState.statusMessage
                    is UpdateGateState.CheckError ->
                        mergedState.statusMessage
                    is UpdateGateState.UpdateRequired ->
                        "Update v${mergedState.manifest.latestVersionName} available!"
                    UpdateGateState.Checking -> state.updateFeedUrlMessage
                }
                state.copy(
                    updateGateState = mergedState,
                    updateFeedUrlMessage = if (state.currentScreen == AppScreen.SETTINGS) resultMessage else state.updateFeedUrlMessage,
                    isTorchEnabled = if (mergedState is UpdateGateState.UpdateRequired) false else state.isTorchEnabled,
                )
            }
        }
    }

    fun onAppResumed(onAutoLaunchInstaller: ((Intent) -> Unit)? = null) {
        val manager = updateManager ?: return
        val gate = _uiState.value.updateGateState
        if (gate is UpdateGateState.UpdateRequired) {
            val phase = gate.downloadPhase
            if (phase is UpdateDownloadPhase.PermissionRequired) {
                val apkFile = File(phase.apkPath)
                val updatedPhase = manager.prepareInstall(apkFile)
                _uiState.update {
                    it.copy(updateGateState = gate.copy(downloadPhase = updatedPhase))
                }
                if (updatedPhase is UpdateDownloadPhase.ReadyToInstall && onAutoLaunchInstaller != null) {
                    onAutoLaunchInstaller(manager.buildInstallIntent(apkFile))
                }
                return
            }
        }
        checkForUpdatesNow()
    }

    fun startUpdateDownloadAndInstall(onReadyToLaunchIntent: (Intent) -> Unit) {
        val manager = updateManager ?: return
        val gate = _uiState.value.updateGateState as? UpdateGateState.UpdateRequired ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateGateState = gate.copy(
                        downloadPhase = UpdateDownloadPhase.Downloading(
                            downloadedBytes = 0L,
                            totalBytes = gate.manifest.apkSizeBytes ?: -1L,
                        ),
                    ),
                )
            }

            val result = manager.downloadUpdateApk(gate.manifest) { downloaded, total ->
                _uiState.update { state ->
                    val active = state.updateGateState
                    if (active is UpdateGateState.UpdateRequired) {
                        state.copy(
                            updateGateState = active.copy(
                                downloadPhase = UpdateDownloadPhase.Downloading(downloaded, total),
                            ),
                        )
                    } else {
                        state
                    }
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    val phase = manager.prepareInstall(apkFile)
                    _uiState.update { state ->
                        val active = state.updateGateState as? UpdateGateState.UpdateRequired
                        if (active != null) {
                            state.copy(updateGateState = active.copy(downloadPhase = phase))
                        } else {
                            state
                        }
                    }
                    if (phase is UpdateDownloadPhase.ReadyToInstall) {
                        onReadyToLaunchIntent(manager.buildInstallIntent(apkFile))
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        val active = state.updateGateState as? UpdateGateState.UpdateRequired
                        if (active != null) {
                            state.copy(
                                updateGateState = active.copy(
                                    downloadPhase = UpdateDownloadPhase.Failed(
                                        error.message ?: "Download failed. Check internet connection and retry.",
                                    ),
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
        }
    }

    fun installPreparedApk(apkFile: File, onReadyToLaunchIntent: (Intent) -> Unit) {
        val manager = updateManager ?: return
        val gate = _uiState.value.updateGateState as? UpdateGateState.UpdateRequired ?: return
        val phase = manager.prepareInstall(apkFile)
        _uiState.update {
            it.copy(updateGateState = gate.copy(downloadPhase = phase))
        }
        if (phase is UpdateDownloadPhase.ReadyToInstall) {
            onReadyToLaunchIntent(manager.buildInstallIntent(apkFile))
        }
    }

    fun buildUnknownSourcesIntent(): Intent? = updateManager?.buildUnknownSourcesIntent()

    fun updateFeedUrlInput(newUrl: String) {
        _uiState.update {
            it.copy(
                updateFeedUrlInput = newUrl,
                updateFeedUrlMessage = null,
            )
        }
    }

    fun saveAndCheckUpdateFeedUrl() {
        val manager = updateManager ?: return
        val saved = manager.setManifestUrl(_uiState.value.updateFeedUrlInput)
        if (!saved) {
            _uiState.update {
                it.copy(updateFeedUrlMessage = "Update URL must start with https://")
            }
            return
        }
        _uiState.update {
            it.copy(updateFeedUrlMessage = "Update feed URL saved. Checking...")
        }
        checkForUpdatesNow()
    }

    fun resetUpdateFeedUrl() {
        val manager = updateManager ?: return
        manager.resetManifestUrlToDefault()
        _uiState.update {
            it.copy(
                updateFeedUrlInput = manager.getManifestUrl(),
                updateFeedUrlMessage = "Reset to default GitHub update feed.",
            )
        }
    }

    // ---- Navigation ----

    fun navigateHome() {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.HOME,
                isTorchEnabled = false,
                manualValidationError = null,
            )
        }
        refreshDashboardData()
    }

    fun openScanner() {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.SCANNER,
                scannerStatusMessage = "Align the 10-character EPIC number inside the box",
                isTorchEnabled = false,
            )
        }
    }

    fun openManualSearch(prefillEpic: String = "") {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.MANUAL_SEARCH,
                manualEpicInput = EpicValidator.normalize(prefillEpic),
                manualValidationError = null,
                isTorchEnabled = false,
            )
        }
    }

    fun openDashboard(tab: DashboardTab = DashboardTab.PROCESSING_SHEET) {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.DASHBOARD,
                isTorchEnabled = false,
                dashboard = it.dashboard.copy(
                    selectedTab = tab,
                    statusBanner = null,
                ),
            )
        }
        refreshDashboardData()
    }

    fun openSettings() {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.SETTINGS,
                isTorchEnabled = false,
                updateFeedUrlMessage = null,
            )
        }
    }

    fun setTorchEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isTorchEnabled = enabled) }
    }

    // ---- OCR & Search Flows ----

    fun onLiveOcrUpdate(analysis: OcrFrameAnalysis) {
        if (_uiState.value.isUpdateGateLocked) return
        if (_uiState.value.currentScreen != AppScreen.SCANNER) return

        when (analysis) {
            is OcrFrameAnalysis.ConfidentMatch -> {
                searchEpic(analysis.epicNumber, showReadingStage = false, searchSource = "SCAN")
            }
            is OcrFrameAnalysis.UncertainNeedsVerification -> {
                _uiState.update {
                    it.copy(
                        currentScreen = AppScreen.VERIFY_SCAN,
                        isTorchEnabled = false,
                        verifyScan = VerifyScanState(
                            editableEpic = analysis.primaryCandidate?.correctedEpic.orEmpty(),
                            candidates = analysis.alternativeCandidates,
                            reason = analysis.reason,
                            validationError = null,
                        ),
                    )
                }
            }
            is OcrFrameAnalysis.ScanningNoCandidate -> {
                _uiState.update { it.copy(scannerStatusMessage = analysis.message) }
            }
        }
    }

    fun startReadingCapture() {
        if (_uiState.value.isUpdateGateLocked) return
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.PROCESSING,
                processingMessage = "Reading EPIC Number...",
                isTorchEnabled = false,
            )
        }
    }

    fun onManualCaptureOcrResult(analysis: OcrFrameAnalysis) {
        if (_uiState.value.isUpdateGateLocked) return
        when (analysis) {
            is OcrFrameAnalysis.ConfidentMatch -> {
                searchEpic(analysis.epicNumber, showReadingStage = false, searchSource = "SCAN")
            }
            is OcrFrameAnalysis.UncertainNeedsVerification -> {
                _uiState.update {
                    it.copy(
                        currentScreen = AppScreen.VERIFY_SCAN,
                        verifyScan = VerifyScanState(
                            editableEpic = analysis.primaryCandidate?.correctedEpic.orEmpty(),
                            candidates = analysis.alternativeCandidates,
                            reason = analysis.reason,
                            validationError = null,
                        ),
                    )
                }
            }
            is OcrFrameAnalysis.ScanningNoCandidate -> {
                _uiState.update {
                    it.copy(
                        currentScreen = AppScreen.VERIFY_SCAN,
                        verifyScan = VerifyScanState(
                            editableEpic = "",
                            candidates = emptyList(),
                            reason = analysis.message,
                            validationError = null,
                        ),
                    )
                }
            }
        }
    }

    fun updateVerifyEpicInput(input: String) {
        val cleaned = input.uppercase().filter { it.isLetterOrDigit() }.take(10)
        _uiState.update { state ->
            state.copy(
                verifyScan = state.verifyScan.copy(
                    editableEpic = cleaned,
                    validationError = null,
                ),
            )
        }
    }

    fun selectVerifyCandidate(candidate: OcrCandidate) {
        _uiState.update { state ->
            state.copy(
                verifyScan = state.verifyScan.copy(
                    editableEpic = candidate.correctedEpic,
                    validationError = null,
                ),
            )
        }
    }

    fun submitVerifiedEpic() {
        if (_uiState.value.isUpdateGateLocked) return
        val raw = _uiState.value.verifyScan.editableEpic
        val error = EpicValidator.validationError(raw)
        if (error != null) {
            _uiState.update { state ->
                state.copy(
                    verifyScan = state.verifyScan.copy(validationError = error),
                )
            }
            return
        }
        searchEpic(EpicValidator.normalize(raw), showReadingStage = false, searchSource = "VERIFY_SCAN")
    }

    fun updateManualEpicInput(input: String) {
        val cleaned = input.uppercase().filter { it.isLetterOrDigit() }.take(10)
        _uiState.update {
            it.copy(
                manualEpicInput = cleaned,
                manualValidationError = null,
            )
        }
    }

    fun submitManualSearch() {
        if (_uiState.value.isUpdateGateLocked) return
        val raw = _uiState.value.manualEpicInput
        val error = EpicValidator.validationError(raw)
        if (error != null) {
            _uiState.update { it.copy(manualValidationError = error) }
            return
        }
        searchEpic(EpicValidator.normalize(raw), showReadingStage = false, searchSource = "MANUAL")
    }

    fun searchEpic(
        normalizedOrRawEpic: String,
        showReadingStage: Boolean = false,
        searchSource: String = "MANUAL",
    ) {
        if (_uiState.value.isUpdateGateLocked) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    currentScreen = AppScreen.PROCESSING,
                    processingMessage = if (showReadingStage) "Reading EPIC Number..." else "Checking Local Records...",
                    isTorchEnabled = false,
                )
            }
            val outcome = repository.lookupExact(normalizedOrRawEpic, searchSource)
            _uiState.update { state ->
                state.copy(
                    searchOutcome = outcome,
                    currentScreen = when (outcome) {
                        is SearchOutcome.Found -> AppScreen.FOUND
                        is SearchOutcome.NotFound -> AppScreen.NOT_FOUND
                    },
                )
            }
            refreshDashboardData()
        }
    }

    // ---- Match / Unmatched Actions ----

    fun markFoundRecordsMatched(recordIds: List<Int>) {
        val found = _uiState.value.searchOutcome as? SearchOutcome.Found ?: return
        viewModelScope.launch {
            val result = repository.markRecordsMatched(found.sheetId, recordIds)
            val now = System.currentTimeMillis()
            val idSet = recordIds.toSet()
            val updatedRecords = found.records.map { rec ->
                if (rec.id in idSet) {
                    rec.copy(matchStatus = MatchStatus.MATCHED, matchedAtMs = now)
                } else {
                    rec
                }
            }
            _uiState.update {
                it.copy(
                    searchOutcome = found.copy(
                        records = updatedRecords,
                        loggedToUnmatched = false,
                    ),
                )
            }
            refreshDashboardData(completedSheetCheck = if (result.justCompletedAllMatched) found.sheetId else null)
        }
    }

    fun markFoundRecordUnmatched(record: EpicRecord? = null) {
        val found = _uiState.value.searchOutcome as? SearchOutcome.Found ?: return
        val target = record ?: found.records.firstOrNull()
        viewModelScope.launch {
            repository.logUnmatchedRecord(
                parentSheetId = found.sheetId,
                epicNumber = found.queryEpic,
                serialNumber = target?.serialNumber,
                partNumber = target?.partNumber,
                reason = "Operator marked Unmatched (${found.sheetName})",
                capturedVia = found.searchSource,
            )
            // Keep processing record unmarked (pending) if previously clicked matched by mistake
            if (target != null && target.matchStatus == MatchStatus.MATCHED) {
                repository.markRecordPending(found.sheetId, target.id)
            }
            val refreshedRecords = found.records.map { rec ->
                if (target != null && rec.id == target.id) {
                    rec.copy(matchStatus = MatchStatus.PENDING, matchedAtMs = null)
                } else {
                    rec
                }
            }
            _uiState.update {
                it.copy(
                    searchOutcome = found.copy(
                        records = refreshedRecords,
                        loggedToUnmatched = true,
                    ),
                )
            }
            refreshDashboardData()
        }
    }

    fun toggleRecordMatchFromDashboard(record: EpicRecord) {
        val sheetId = _uiState.value.dashboard.activeSheetId
        viewModelScope.launch {
            if (record.matchStatus == MatchStatus.MATCHED) {
                repository.markRecordPending(sheetId, record.id)
                refreshDashboardData()
            } else {
                val res = repository.markRecordsMatched(sheetId, listOf(record.id))
                refreshDashboardData(completedSheetCheck = if (res.justCompletedAllMatched) sheetId else null)
            }
        }
    }

    fun markDashboardRecordUnmatched(record: EpicRecord) {
        val sheetId = _uiState.value.dashboard.activeSheetId
        val sheetName = _uiState.value.dashboard.activeSheet?.name ?: "Active Sheet"
        viewModelScope.launch {
            if (record.matchStatus == MatchStatus.MATCHED) {
                repository.markRecordPending(sheetId, record.id)
            }
            repository.logUnmatchedRecord(
                parentSheetId = sheetId,
                epicNumber = record.epicNumber,
                serialNumber = record.serialNumber,
                partNumber = record.partNumber,
                reason = "Marked Unmatched from Dashboard ($sheetName)",
                capturedVia = "DASHBOARD",
            )
            _uiState.update {
                it.copy(
                    dashboard = it.dashboard.copy(
                        statusBanner = "Serial ${record.serialNumber} (${record.epicNumber}) written to Unmatched Sheet.",
                    ),
                )
            }
            refreshDashboardData()
        }
    }

    fun deleteUnmatchedEntry(entryId: Long) {
        viewModelScope.launch {
            repository.deleteUnmatchedEntry(entryId)
            refreshDashboardData()
        }
    }

    fun dismissAllMatchedCelebration() {
        _uiState.update { it.copy(allMatchedCelebrationSheet = null) }
    }

    // ---- Sheet Dashboard Queries & Region Switching ----

    fun selectDashboardTab(tab: DashboardTab) {
        _uiState.update {
            it.copy(dashboard = it.dashboard.copy(selectedTab = tab))
        }
    }

    fun updateDashboardSearch(query: String) {
        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    searchQuery = query,
                    currentLimit = DashboardState.PAGE_STEP,
                ),
            )
        }
        refreshDashboardData()
    }

    fun updateDashboardFilter(filter: RecordFilter) {
        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    filter = filter,
                    currentLimit = DashboardState.PAGE_STEP,
                ),
            )
        }
        refreshDashboardData()
    }

    fun updateDashboardPartNumber(partNumber: Int?) {
        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    selectedPartNumber = partNumber,
                    currentLimit = DashboardState.PAGE_STEP,
                ),
            )
        }
        refreshDashboardData()
    }

    fun clearDashboardFilters() {
        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    searchQuery = "",
                    filter = RecordFilter.ALL,
                    selectedPartNumber = null,
                    currentLimit = DashboardState.PAGE_STEP,
                ),
            )
        }
        refreshDashboardData()
    }

    fun loadMoreDashboardRecords() {
        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    currentLimit = it.dashboard.currentLimit + DashboardState.PAGE_STEP,
                ),
            )
        }
        refreshDashboardData()
    }

    fun switchActiveSheet(sheetId: Long) {
        viewModelScope.launch {
            repository.setActiveSheet(sheetId)
            _uiState.update {
                it.copy(
                    dashboard = it.dashboard.copy(
                        activeSheetId = sheetId,
                        currentLimit = DashboardState.PAGE_STEP,
                        searchQuery = "",
                        filter = RecordFilter.ALL,
                        selectedPartNumber = null,
                        scopedStats = DashboardStats(),
                        statusBanner = null,
                    ),
                )
            }
            refreshDashboardData()
        }
    }

    fun deleteSheet(sheetId: Long) {
        viewModelScope.launch {
            val nextId = repository.deleteSheet(sheetId)
            _uiState.update {
                it.copy(
                    dashboard = it.dashboard.copy(
                        activeSheetId = nextId,
                        currentLimit = DashboardState.PAGE_STEP,
                        statusBanner = "Sheet deleted.",
                    ),
                )
            }
            refreshDashboardData()
        }
    }

    fun clearDashboardBanner() {
        _uiState.update {
            it.copy(dashboard = it.dashboard.copy(statusBanner = null))
        }
    }

    // ---- PDF & CSV Import / Export ----

    fun importRegionPdfUri(uri: Uri, displayFilename: String) {
        val importer = pdfImporter ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    dashboard = it.dashboard.copy(
                        isLoading = true,
                        importProgressMessage = "Preparing PDF import ($displayFilename)...",
                        statusBanner = null,
                    ),
                )
            }
            runCatching {
                val parsed = importer.importFromUri(uri, displayFilename) { cur, total ->
                    _uiState.update { state ->
                        state.copy(
                            dashboard = state.dashboard.copy(
                                importProgressMessage = "Importing PDF page $cur of $total...",
                            ),
                        )
                    }
                }
                val sheet = repository.importSheet(
                    name = parsed.sheetName,
                    sourceFilename = parsed.sourceFilename,
                    sheetType = SheetType.IMPORTED_PDF,
                    rows = parsed.rows,
                )
                sheet to parsed
            }.fold(
                onSuccess = { (sheet, parsed) ->
                    val ocrSuffix = if (parsed.ocrPagesCount > 0) {
                        " (${parsed.ocrPagesCount} scanned page(s) via OCR)"
                    } else {
                        ""
                    }
                    _uiState.update {
                        it.copy(
                            dashboard = it.dashboard.copy(
                                activeSheetId = sheet.id,
                                isLoading = false,
                                importProgressMessage = null,
                                selectedTab = DashboardTab.PROCESSING_SHEET,
                                statusBanner = "Imported ${sheet.totalRecords} records from ${sheet.sourceFilename}$ocrSuffix.",
                            ),
                        )
                    }
                    refreshDashboardData()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            dashboard = it.dashboard.copy(
                                isLoading = false,
                                importProgressMessage = null,
                                statusBanner = "PDF import failed: ${err.message}",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun importCsvText(csvContent: String, displayFilename: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    dashboard = it.dashboard.copy(
                        isLoading = true,
                        importProgressMessage = "Importing CSV sheet ($displayFilename)...",
                        statusBanner = null,
                    ),
                )
            }
            runCatching {
                val parsedRows = SheetCsvCodec.parseImportedCsv(csvContent)
                val cleanName = displayFilename.substringBeforeLast('.').ifBlank { "Imported CSV Sheet" }
                repository.importSheet(
                    name = cleanName,
                    sourceFilename = displayFilename,
                    sheetType = SheetType.IMPORTED_CSV,
                    rows = parsedRows,
                )
            }.fold(
                onSuccess = { sheet ->
                    _uiState.update {
                        it.copy(
                            dashboard = it.dashboard.copy(
                                activeSheetId = sheet.id,
                                isLoading = false,
                                importProgressMessage = null,
                                selectedTab = DashboardTab.PROCESSING_SHEET,
                                statusBanner = "Imported ${sheet.totalRecords} records from ${sheet.sourceFilename}.",
                            ),
                        )
                    }
                    refreshDashboardData()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            dashboard = it.dashboard.copy(
                                isLoading = false,
                                importProgressMessage = null,
                                statusBanner = "CSV import failed: ${err.message}",
                            ),
                        )
                    }
                },
            )
        }
    }

    suspend fun generateProcessingSheetCsvExport(): Pair<String, String> {
        val active = _uiState.value.dashboard.activeSheet
        val sheetId = active?.id ?: repository.getActiveSheetId()
        val sheetName = active?.name ?: "epic_sheet"
        val rows = repository.getAllSheetRecordsForExport(sheetId)
        val csv = SheetCsvCodec.exportProcessingSheetCsv(sheetName, rows)
        val safeBase = sheetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeBase}_processing.csv" to csv
    }

    suspend fun generateUnmatchedSheetCsvExport(): Pair<String, String> {
        val active = _uiState.value.dashboard.activeSheet
        val sheetId = active?.id ?: repository.getActiveSheetId()
        val sheetName = active?.name ?: "epic_sheet"
        val unmatched = repository.queryUnmatchedRecords(sheetId, "")
        val csv = SheetCsvCodec.exportUnmatchedSheetCsv(sheetName, unmatched)
        val safeBase = sheetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeBase}_unmatched.csv" to csv
    }

    fun getSuggestedPdfFilename(tab: DashboardTab): String {
        val active = _uiState.value.dashboard.activeSheet
        val sheetName = active?.name ?: "epic_sheet"
        return PdfExportFormatter.suggestedFilename(
            sheetName = sheetName,
            isUnmatched = tab == DashboardTab.UNMATCHED_SHEET,
            extension = "pdf",
        )
    }

    suspend fun writeDashboardPdfExport(
        output: OutputStream,
        tab: DashboardTab,
    ) = withContext(Dispatchers.IO) {
        val dash = _uiState.value.dashboard
        val active = dash.activeSheet
        val sheetId = active?.id ?: repository.getActiveSheetId()
        val isUnmatched = tab == DashboardTab.UNMATCHED_SHEET
        val filterDesc = PdfExportFormatter.buildFilterDescription(
            filter = dash.filter,
            partNumber = dash.selectedPartNumber,
            searchQuery = dash.searchQuery,
            isUnmatchedTab = isUnmatched,
        )
        val scopedStats = repository.querySheetStats(
            sheetId = sheetId,
            searchQuery = dash.searchQuery,
            partNumber = dash.selectedPartNumber,
        )
        val meta = SheetPdfExporter.buildMeta(active, filterDesc, scopedStats)

        _uiState.update {
            it.copy(
                dashboard = it.dashboard.copy(
                    importProgressMessage = "Generating PDF export...",
                ),
            )
        }

        try {
            if (isUnmatched) {
                val rawUnmatched = repository.queryUnmatchedRecords(sheetId, dash.searchQuery)
                val unmatched = if (dash.selectedPartNumber != null) {
                    rawUnmatched.filter { it.partNumber == dash.selectedPartNumber }
                } else {
                    rawUnmatched
                }
                SheetPdfExporter.writeUnmatchedSheetPdf(output, meta, unmatched) { p, tot ->
                    if (p == 1 || p % 5 == 0 || p == tot) {
                        _uiState.update { state ->
                            state.copy(
                                dashboard = state.dashboard.copy(
                                    importProgressMessage = "Writing PDF page $p of $tot...",
                                ),
                            )
                        }
                    }
                }
            } else {
                val filteredRecords = repository.querySheetRecords(
                    sheetId = sheetId,
                    searchQuery = dash.searchQuery,
                    filter = dash.filter,
                    partNumber = dash.selectedPartNumber,
                    limit = 1_000_000,
                    offset = 0,
                )
                SheetPdfExporter.writeProcessingSheetPdf(output, meta, filteredRecords) { p, tot ->
                    if (p == 1 || p % 10 == 0 || p == tot) {
                        _uiState.update { state ->
                            state.copy(
                                dashboard = state.dashboard.copy(
                                    importProgressMessage = "Writing PDF page $p of $tot...",
                                ),
                            )
                        }
                    }
                }
            }

            _uiState.update { state ->
                state.copy(
                    dashboard = state.dashboard.copy(
                        importProgressMessage = null,
                        statusBanner = "PDF exported ($filterDesc).",
                    ),
                )
            }
        } catch (t: Throwable) {
            _uiState.update { state ->
                state.copy(
                    dashboard = state.dashboard.copy(
                        importProgressMessage = null,
                        statusBanner = "PDF export failed: ${t.message}",
                    ),
                )
            }
            throw t
        }
    }

    private fun refreshDashboardData(completedSheetCheck: Long? = null) {
        dashboardRefreshJob?.cancel()
        dashboardRefreshJob = viewModelScope.launch {
            val sheets = repository.listSheets()
            val activeId = if (sheets.any { it.id == _uiState.value.dashboard.activeSheetId }) {
                _uiState.value.dashboard.activeSheetId
            } else {
                repository.getActiveSheetId()
            }
            val dash = _uiState.value.dashboard
            val stats = repository.querySheetStats(
                sheetId = activeId,
                searchQuery = dash.searchQuery,
                partNumber = dash.selectedPartNumber,
            )
            val fetchedPlusOne = repository.querySheetRecords(
                sheetId = activeId,
                searchQuery = dash.searchQuery,
                filter = dash.filter,
                partNumber = dash.selectedPartNumber,
                limit = dash.currentLimit + 1,
                offset = 0,
            )
            val partNumbers = repository.queryDistinctPartNumbers(activeId)
            val hasMore = fetchedPlusOne.size > dash.currentLimit
            val pageRecords = if (hasMore) fetchedPlusOne.dropLast(1) else fetchedPlusOne
            val allUnmatched = repository.queryUnmatchedRecords(activeId, dash.searchQuery)
            val unmatched = if (dash.selectedPartNumber != null) {
                allUnmatched.filter { it.partNumber == dash.selectedPartNumber }
            } else {
                allUnmatched
            }
            val completedSheet = completedSheetCheck?.let { cid ->
                sheets.firstOrNull { it.id == cid && it.isAllMatched }
            }

            _uiState.update { state ->
                state.copy(
                    dashboard = state.dashboard.copy(
                        sheets = sheets,
                        activeSheetId = activeId,
                        availablePartNumbers = partNumbers,
                        processingRecords = pageRecords,
                        unmatchedRecords = unmatched,
                        scopedStats = stats,
                        hasMoreRecords = hasMore,
                        isLoading = false,
                    ),
                    allMatchedCelebrationSheet = completedSheet ?: state.allMatchedCelebrationSheet,
                )
            }
        }
    }

    class Factory(
        private val repository: EpicRepository,
        private val updateManager: AppUpdateManager? = null,
        private val pdfImporter: RegionPdfImporter? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(repository, updateManager, pdfImporter) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
