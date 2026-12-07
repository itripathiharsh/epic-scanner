package com.epicscanner.offline.ui

import android.content.Intent
import com.epicscanner.offline.data.db.EpicRepository
import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.DatabaseMetadata
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.MatchUpdateResult
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.data.update.AppUpdateManager
import com.epicscanner.offline.data.update.AppUpdateManifest
import com.epicscanner.offline.data.update.UpdateDownloadPhase
import com.epicscanner.offline.data.update.UpdateGateState
import com.epicscanner.offline.domain.ocr.OcrCandidate
import com.epicscanner.offline.domain.ocr.OcrFrameAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeEpicRepository : EpicRepository {
        val fakeMeta = DatabaseMetadata(
            dbName = "epic_records.db",
            dbVersion = "1",
            totalRecords = 18748,
            uniqueEpics = 18744,
            duplicateEpicGroups = 4,
            sourcePdfFilename = "epic_data_1.pdf",
            sourcePdfSha256 = "abc",
            extractionDate = "2026-12-04T09:00:54Z",
            expectedRecordsSha256 = "def",
            actualRecordsSha256 = "def",
            sqliteQuickCheckOk = true,
            integrityStatus = IntegrityStatus.VERIFIED,
        )

        var activeSheetId = 1L
        val records = mutableListOf(
            EpicRecord(14529, 14529, 302, "XBL2873313", "XBL2873313", 251),
            EpicRecord(1742, 1742, 30, "XBL2764587", "XBL2764587", 31),
            EpicRecord(1789, 1789, 31, "XBL2764587", "XBL2764587", 31),
        )
        val unmatched = mutableListOf<UnmatchedRecord>()

        override suspend fun warmup(): DatabaseMetadata = fakeMeta
        override suspend fun getDatabaseMetadata(verifyFullIntegrity: Boolean): DatabaseMetadata = fakeMeta
        override suspend fun lookupExact(rawEpicInput: String, searchSource: String): SearchOutcome {
            val hits = records.filter { it.epicNormalized == rawEpicInput }
            return if (hits.isNotEmpty()) {
                SearchOutcome.Found(
                    queryEpic = rawEpicInput,
                    records = hits,
                    hasDuplicates = hits.size > 1,
                    durationMs = 2L,
                    sheetId = activeSheetId,
                    sheetName = "Test Region",
                    searchSource = searchSource,
                )
            } else {
                unmatched += UnmatchedRecord(
                    id = unmatched.size + 1L,
                    parentSheetId = activeSheetId,
                    epicNumber = rawEpicInput,
                    epicNormalized = rawEpicInput,
                    serialNumber = null,
                    partNumber = null,
                    reason = "Not found",
                    capturedVia = searchSource,
                    recordedAtMs = 1L,
                )
                SearchOutcome.NotFound(
                    queryEpic = rawEpicInput,
                    durationMs = 2L,
                    sheetId = activeSheetId,
                    sheetName = "Test Region",
                    searchSource = searchSource,
                    loggedToUnmatched = true,
                )
            }
        }

        override suspend fun getActiveSheetId(): Long = activeSheetId
        override suspend fun setActiveSheet(sheetId: Long): RegionSheetSummary? {
            activeSheetId = sheetId
            return listSheets().firstOrNull { it.id == sheetId }
        }

        override suspend fun listSheets(): List<RegionSheetSummary> = listOf(
            RegionSheetSummary(
                id = 1L,
                name = "Test Region",
                sourceFilename = "test.pdf",
                sheetType = SheetType.BUNDLED_PDF,
                createdAtMs = 1L,
                totalRecords = records.size,
                matchedCount = records.count { it.matchStatus == MatchStatus.MATCHED },
                unmatchedCount = unmatched.size,
            ),
        )

        override suspend fun markRecordsMatched(sheetId: Long, recordIds: List<Int>): MatchUpdateResult {
            val before = records.count { it.matchStatus == MatchStatus.MATCHED }
            for (i in records.indices) {
                if (records[i].id in recordIds) {
                    records[i] = records[i].copy(matchStatus = MatchStatus.MATCHED, matchedAtMs = 10L)
                }
            }
            val after = records.count { it.matchStatus == MatchStatus.MATCHED }
            return MatchUpdateResult(sheetId, "Test Region", after, records.size, after >= records.size && before < records.size)
        }

        override suspend fun markRecordPending(sheetId: Long, recordId: Int): MatchUpdateResult {
            for (i in records.indices) {
                if (records[i].id == recordId) {
                    records[i] = records[i].copy(matchStatus = MatchStatus.PENDING, matchedAtMs = null)
                }
            }
            return MatchUpdateResult(sheetId, "Test Region", records.count { it.matchStatus == MatchStatus.MATCHED }, records.size, false)
        }

        override suspend fun logUnmatchedRecord(
            parentSheetId: Long,
            epicNumber: String,
            serialNumber: Int?,
            partNumber: Int?,
            reason: String,
            capturedVia: String,
        ) {
            unmatched += UnmatchedRecord(unmatched.size + 1L, parentSheetId, epicNumber, epicNumber, serialNumber, partNumber, reason, capturedVia, 1L)
        }

        override suspend fun queryDistinctPartNumbers(sheetId: Long): List<Int> =
            records.map { it.partNumber }.distinct().sorted()

        override suspend fun querySheetStats(
            sheetId: Long,
            searchQuery: String,
            partNumber: Int?,
        ): DashboardStats {
            val q = searchQuery.trim().uppercase()
            val scopedRecords = records.filter { r ->
                (partNumber == null || r.partNumber == partNumber) &&
                    (q.isEmpty() || r.epicNormalized.contains(q) || r.serialNumber.toString().contains(q) || r.partNumber.toString().contains(q))
            }
            val scopedUnmatched = unmatched.filter { u ->
                (partNumber == null || u.partNumber == partNumber) &&
                    (q.isEmpty() || u.epicNormalized.contains(q) || u.reason.uppercase().contains(q))
            }
            return DashboardStats(
                totalRecords = scopedRecords.size,
                matchedCount = scopedRecords.count { it.matchStatus == MatchStatus.MATCHED },
                unmatchedCount = scopedUnmatched.size,
            )
        }

        override suspend fun querySheetRecords(
            sheetId: Long,
            searchQuery: String,
            filter: RecordFilter,
            partNumber: Int?,
            limit: Int,
            offset: Int,
        ): List<EpicRecord> = records.filter {
            (partNumber == null || it.partNumber == partNumber) &&
                when (filter) {
                    RecordFilter.ALL -> true
                    RecordFilter.MATCHED -> it.matchStatus == MatchStatus.MATCHED
                    RecordFilter.PENDING -> it.matchStatus == MatchStatus.PENDING
                }
        }

        override suspend fun getAllSheetRecordsForExport(sheetId: Long): List<EpicRecord> = records.toList()
        override suspend fun queryUnmatchedRecords(parentSheetId: Long, searchQuery: String): List<UnmatchedRecord> = unmatched.toList()
        override suspend fun deleteUnmatchedEntry(entryId: Long) {
            unmatched.removeAll { it.id == entryId }
        }

        override suspend fun importSheet(
            name: String,
            sourceFilename: String,
            sheetType: SheetType,
            rows: List<ParsedSheetRow>,
        ): RegionSheetSummary {
            records.clear()
            rows.forEachIndexed { idx, r ->
                records += EpicRecord(idx + 1, r.serialNumber, r.partNumber, r.epicNumber, r.epicNormalized, r.sourcePage, r.voterName, r.matchStatus, r.matchedAtMs)
            }
            return listSheets().first()
        }

        override suspend fun deleteSheet(sheetId: Long): Long = 1L
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun manualSearchValidatesInputAndTransitionsToFoundOrNotFound() = runTest {
        val vm = MainViewModel(FakeEpicRepository())
        advanceUntilIdle()
        assertTrue(vm.uiState.value.dbReady)

        vm.openManualSearch()
        assertEquals(AppScreen.MANUAL_SEARCH, vm.uiState.value.currentScreen)

        vm.updateManualEpicInput("BAD12")
        vm.submitManualSearch()
        assertNotNull(vm.uiState.value.manualValidationError)
        assertEquals(AppScreen.MANUAL_SEARCH, vm.uiState.value.currentScreen)

        vm.updateManualEpicInput("XBL2873313")
        vm.submitManualSearch()
        advanceUntilIdle()
        assertEquals(AppScreen.FOUND, vm.uiState.value.currentScreen)

        vm.openManualSearch()
        vm.updateManualEpicInput("XBL9999999")
        vm.submitManualSearch()
        advanceUntilIdle()
        assertEquals(AppScreen.NOT_FOUND, vm.uiState.value.currentScreen)
    }

    @Test
    fun matchedAndUnmatchedActionsAndAllMatchedPopupWorkCleanly() = runTest {
        val repo = FakeEpicRepository()
        val vm = MainViewModel(repo)
        advanceUntilIdle()

        // Match XBL2873313 -> 1 of 3 matched
        vm.searchEpic("XBL2873313")
        advanceUntilIdle()
        vm.markFoundRecordsMatched(listOf(14529))
        advanceUntilIdle()
        val outcomeAfterMatch = vm.uiState.value.searchOutcome as SearchOutcome.Found
        assertEquals(MatchStatus.MATCHED, outcomeAfterMatch.records.first().matchStatus)

        // Mark duplicate XBL2764587 unmatched -> writes to Unmatched Sheet
        vm.searchEpic("XBL2764587")
        advanceUntilIdle()
        vm.markFoundRecordUnmatched(repo.records[1])
        advanceUntilIdle()
        assertTrue(repo.unmatched.any { it.epicNormalized == "XBL2764587" })

        // Now mark remaining 2 records matched -> all 3 matched -> triggers All Matched celebration popup!
        vm.markFoundRecordsMatched(listOf(1742, 1789))
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.allMatchedCelebrationSheet)
    }

    @Test
    fun uncertainOcrNavigatesToVerifyScanAndAllowsUserConfirmation() = runTest {
        val vm = MainViewModel(FakeEpicRepository())
        advanceUntilIdle()

        vm.openScanner()
        val candidate = OcrCandidate(
            rawText = "XBL28733I3",
            correctedEpic = "XBL2873313",
            correctionCount = 1,
            appliedCorrections = listOf("pos 9: 'I'->'1'"),
            meanConfidence = 0.85f,
            inGuideRoi = true,
            wasSplitToken = false,
        )
        vm.onLiveOcrUpdate(
            OcrFrameAnalysis.UncertainNeedsVerification(
                primaryCandidate = candidate,
                alternativeCandidates = listOf(candidate),
                reason = "Applied OCR correction",
            ),
        )
        assertEquals(AppScreen.VERIFY_SCAN, vm.uiState.value.currentScreen)
        assertEquals("XBL2873313", vm.uiState.value.verifyScan.editableEpic)

        vm.submitVerifiedEpic()
        advanceUntilIdle()
        assertEquals(AppScreen.FOUND, vm.uiState.value.currentScreen)
    }

    @Test
    fun mandatoryUpdateLocksNavigationUntilUpdatedVersionMatches() = runTest {
        var currentRemoteVersion = 4
        val fakeUpdateManager = object : AppUpdateManager {
            override fun getManifestUrl(): String = "https://example.com/epicscanner-update.json"
            override fun setManifestUrl(url: String): Boolean = true
            override fun resetManifestUrlToDefault() {}
            override fun loadInitialGateState(currentVersionCode: Int): UpdateGateState = UpdateGateState.Checking
            override suspend fun checkForUpdates(currentVersionCode: Int): UpdateGateState {
                return if (currentRemoteVersion > currentVersionCode) {
                    UpdateGateState.UpdateRequired(
                        manifest = AppUpdateManifest(
                            latestVersionCode = currentRemoteVersion,
                            latestVersionName = "1.3.0",
                            minRequiredVersionCode = currentRemoteVersion,
                            apkUrl = "https://example.com/app-v4.apk",
                            apkSha256 = null,
                            apkSizeBytes = 42_000_000L,
                            releaseNotes = "Important bug fix",
                            forceUpdate = true,
                        ),
                    )
                } else {
                    UpdateGateState.UpToDate(getManifestUrl(), 123L)
                }
            }

            override suspend fun downloadUpdateApk(
                manifest: AppUpdateManifest,
                onProgress: (Long, Long) -> Unit,
            ): Result<File> = Result.failure(UnsupportedOperationException())

            override fun prepareInstall(apkFile: File): UpdateDownloadPhase = UpdateDownloadPhase.Idle
            override fun buildInstallIntent(apkFile: File): Intent = Intent()
            override fun buildUnknownSourcesIntent(): Intent = Intent()
        }

        val vm = MainViewModel(
            repository = FakeEpicRepository(),
            updateManager = fakeUpdateManager,
            appVersionCode = 3,
            appVersionName = "1.2.0",
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isUpdateGateLocked)
        assertTrue(vm.uiState.value.updateGateState is UpdateGateState.UpdateRequired)

        vm.openScanner()
        assertEquals(AppScreen.HOME, vm.uiState.value.currentScreen)
        vm.openDashboard()
        assertEquals(AppScreen.HOME, vm.uiState.value.currentScreen)

        currentRemoteVersion = 3
        vm.checkForUpdatesNow()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isUpdateGateLocked)
        vm.openDashboard()
        assertEquals(AppScreen.DASHBOARD, vm.uiState.value.currentScreen)
    }

    @Test
    fun dashboardPdfFilenamesAndFiltersUpdateState() = runTest {
        val vm = MainViewModel(FakeEpicRepository())
        advanceUntilIdle()

        vm.openDashboard()
        advanceUntilIdle()

        assertEquals(3, vm.uiState.value.dashboard.displayStats.totalRecords)
        assertEquals(0, vm.uiState.value.dashboard.displayStats.matchedCount)
        assertEquals(3, vm.uiState.value.dashboard.displayStats.remainingCount)

        assertEquals("Test_Region_sheet.pdf", vm.getSuggestedPdfFilename(DashboardTab.PROCESSING_SHEET))
        assertEquals("Test_Region_unmatched.pdf", vm.getSuggestedPdfFilename(DashboardTab.UNMATCHED_SHEET))

        vm.updateDashboardPartNumber(302)
        vm.updateDashboardFilter(RecordFilter.PENDING)
        advanceUntilIdle()
        assertEquals(302, vm.uiState.value.dashboard.selectedPartNumber)
        assertEquals(RecordFilter.PENDING, vm.uiState.value.dashboard.filter)
        assertTrue(vm.uiState.value.dashboard.isScopeFiltered)
        assertEquals(1, vm.uiState.value.dashboard.displayStats.totalRecords)
        assertEquals(0, vm.uiState.value.dashboard.displayStats.matchedCount)
        assertEquals(1, vm.uiState.value.dashboard.displayStats.remainingCount)

        vm.toggleRecordMatchFromDashboard(vm.uiState.value.dashboard.processingRecords.first())
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.dashboard.displayStats.totalRecords)
        assertEquals(1, vm.uiState.value.dashboard.displayStats.matchedCount)
        assertEquals(0, vm.uiState.value.dashboard.displayStats.remainingCount)

        vm.clearDashboardFilters()
        advanceUntilIdle()
        assertEquals(null, vm.uiState.value.dashboard.selectedPartNumber)
        assertEquals(RecordFilter.ALL, vm.uiState.value.dashboard.filter)
        assertFalse(vm.uiState.value.dashboard.isScopeFiltered)
        assertEquals(3, vm.uiState.value.dashboard.displayStats.totalRecords)
        assertEquals(1, vm.uiState.value.dashboard.displayStats.matchedCount)
        assertEquals(2, vm.uiState.value.dashboard.displayStats.remainingCount)
    }
}
