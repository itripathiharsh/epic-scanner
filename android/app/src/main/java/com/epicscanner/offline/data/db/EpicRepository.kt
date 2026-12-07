package com.epicscanner.offline.data.db

import android.os.SystemClock
import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.DatabaseMetadata
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchUpdateResult
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SearchOutcome
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.domain.ocr.EpicValidator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface EpicRepository {
    suspend fun warmup(): DatabaseMetadata
    suspend fun getDatabaseMetadata(verifyFullIntegrity: Boolean = true): DatabaseMetadata
    suspend fun lookupExact(rawEpicInput: String, searchSource: String = "MANUAL"): SearchOutcome

    suspend fun getActiveSheetId(): Long
    suspend fun setActiveSheet(sheetId: Long): RegionSheetSummary?
    suspend fun listSheets(): List<RegionSheetSummary>
    suspend fun markRecordsMatched(sheetId: Long, recordIds: List<Int>): MatchUpdateResult
    suspend fun markRecordPending(sheetId: Long, recordId: Int): MatchUpdateResult
    suspend fun logUnmatchedRecord(
        parentSheetId: Long,
        epicNumber: String,
        serialNumber: Int?,
        partNumber: Int?,
        reason: String,
        capturedVia: String,
    )
    suspend fun queryDistinctPartNumbers(sheetId: Long): List<Int>
    suspend fun querySheetStats(
        sheetId: Long,
        searchQuery: String = "",
        partNumber: Int? = null,
    ): DashboardStats
    suspend fun querySheetRecords(
        sheetId: Long,
        searchQuery: String = "",
        filter: RecordFilter = RecordFilter.ALL,
        partNumber: Int? = null,
        limit: Int = 250,
        offset: Int = 0,
    ): List<EpicRecord>
    suspend fun getAllSheetRecordsForExport(sheetId: Long): List<EpicRecord>
    suspend fun queryUnmatchedRecords(parentSheetId: Long, searchQuery: String = ""): List<UnmatchedRecord>
    suspend fun deleteUnmatchedEntry(entryId: Long)
    suspend fun importSheet(
        name: String,
        sourceFilename: String,
        sheetType: SheetType,
        rows: List<ParsedSheetRow>,
    ): RegionSheetSummary
    suspend fun deleteSheet(sheetId: Long): Long
}

class SqliteEpicRepository(
    private val dbHelper: EpicDatabaseHelper,
    private val workspaceHelper: SheetWorkspaceDatabaseHelper? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : EpicRepository {

    override suspend fun warmup(): DatabaseMetadata = withContext(ioDispatcher) {
        dbHelper.ensureDatabaseOpen()
        workspaceHelper?.ensureDefaultSheetSeeded()
        dbHelper.loadDatabaseMetadata(verifyFullHash = true)
    }

    override suspend fun getDatabaseMetadata(verifyFullIntegrity: Boolean): DatabaseMetadata =
        withContext(ioDispatcher) {
            dbHelper.loadDatabaseMetadata(verifyFullHash = verifyFullIntegrity)
        }

    override suspend fun lookupExact(rawEpicInput: String, searchSource: String): SearchOutcome =
        withContext(ioDispatcher) {
            val normalized = EpicValidator.normalize(rawEpicInput)
            val startMs = SystemClock.elapsedRealtime()
            val ws = workspaceHelper

            if (ws != null) {
                val activeId = ws.ensureDefaultSheetSeeded()
                val summary = ws.getSheetSummary(activeId)
                val sheetName = summary?.name ?: "Active Sheet"
                val matches = ws.findExactByNormalizedEpic(activeId, normalized)
                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)

                if (matches.isEmpty()) {
                    ws.recordUnmatchedEntry(
                        parentSheetId = activeId,
                        epicNumber = normalized,
                        epicNormalized = normalized,
                        serialNumber = null,
                        partNumber = null,
                        reason = "Not found in $sheetName",
                        capturedVia = searchSource,
                    )
                    SearchOutcome.NotFound(
                        queryEpic = normalized,
                        durationMs = elapsed,
                        sheetId = activeId,
                        sheetName = sheetName,
                        searchSource = searchSource,
                        loggedToUnmatched = true,
                    )
                } else {
                    SearchOutcome.Found(
                        queryEpic = normalized,
                        records = matches,
                        hasDuplicates = matches.size > 1,
                        durationMs = elapsed,
                        sheetId = activeId,
                        sheetName = sheetName,
                        searchSource = searchSource,
                    )
                }
            } else {
                val matches = dbHelper.findExactByNormalizedEpic(normalized)
                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                if (matches.isEmpty()) {
                    SearchOutcome.NotFound(
                        queryEpic = normalized,
                        durationMs = elapsed,
                        searchSource = searchSource,
                    )
                } else {
                    SearchOutcome.Found(
                        queryEpic = normalized,
                        records = matches,
                        hasDuplicates = matches.size > 1,
                        durationMs = elapsed,
                        searchSource = searchSource,
                    )
                }
            }
        }

    override suspend fun getActiveSheetId(): Long = withContext(ioDispatcher) {
        workspaceHelper?.ensureDefaultSheetSeeded() ?: 1L
    }

    override suspend fun setActiveSheet(sheetId: Long): RegionSheetSummary? = withContext(ioDispatcher) {
        val ws = workspaceHelper ?: return@withContext null
        ws.setActiveSheetId(sheetId)
        ws.getSheetSummary(sheetId)
    }

    override suspend fun listSheets(): List<RegionSheetSummary> = withContext(ioDispatcher) {
        workspaceHelper?.listSheets().orEmpty()
    }

    override suspend fun markRecordsMatched(sheetId: Long, recordIds: List<Int>): MatchUpdateResult =
        withContext(ioDispatcher) {
            checkNotNull(workspaceHelper).markRecordsMatched(sheetId, recordIds)
        }

    override suspend fun markRecordPending(sheetId: Long, recordId: Int): MatchUpdateResult =
        withContext(ioDispatcher) {
            checkNotNull(workspaceHelper).markRecordPending(sheetId, recordId)
        }

    override suspend fun logUnmatchedRecord(
        parentSheetId: Long,
        epicNumber: String,
        serialNumber: Int?,
        partNumber: Int?,
        reason: String,
        capturedVia: String,
    ) = withContext(ioDispatcher) {
        val norm = EpicValidator.normalize(epicNumber)
        workspaceHelper?.recordUnmatchedEntry(
            parentSheetId = parentSheetId,
            epicNumber = epicNumber.trim(),
            epicNormalized = norm,
            serialNumber = serialNumber,
            partNumber = partNumber,
            reason = reason,
            capturedVia = capturedVia,
        )
        Unit
    }

    override suspend fun queryDistinctPartNumbers(sheetId: Long): List<Int> =
        withContext(ioDispatcher) {
            workspaceHelper?.queryDistinctPartNumbers(sheetId).orEmpty()
        }

    override suspend fun querySheetStats(
        sheetId: Long,
        searchQuery: String,
        partNumber: Int?,
    ): DashboardStats = withContext(ioDispatcher) {
        workspaceHelper?.querySheetStats(sheetId, searchQuery, partNumber) ?: DashboardStats()
    }

    override suspend fun querySheetRecords(
        sheetId: Long,
        searchQuery: String,
        filter: RecordFilter,
        partNumber: Int?,
        limit: Int,
        offset: Int,
    ): List<EpicRecord> = withContext(ioDispatcher) {
        workspaceHelper?.querySheetRecords(sheetId, searchQuery, filter, partNumber, limit, offset).orEmpty()
    }

    override suspend fun getAllSheetRecordsForExport(sheetId: Long): List<EpicRecord> =
        withContext(ioDispatcher) {
            workspaceHelper?.getAllSheetRecordsForExport(sheetId).orEmpty()
        }

    override suspend fun queryUnmatchedRecords(
        parentSheetId: Long,
        searchQuery: String,
    ): List<UnmatchedRecord> = withContext(ioDispatcher) {
        workspaceHelper?.queryUnmatchedRecords(parentSheetId, searchQuery).orEmpty()
    }

    override suspend fun deleteUnmatchedEntry(entryId: Long) = withContext(ioDispatcher) {
        workspaceHelper?.deleteUnmatchedEntry(entryId)
        Unit
    }

    override suspend fun importSheet(
        name: String,
        sourceFilename: String,
        sheetType: SheetType,
        rows: List<ParsedSheetRow>,
    ): RegionSheetSummary = withContext(ioDispatcher) {
        checkNotNull(workspaceHelper).insertNewSheet(name, sourceFilename, sheetType, rows)
    }

    override suspend fun deleteSheet(sheetId: Long): Long = withContext(ioDispatcher) {
        workspaceHelper?.deleteSheet(sheetId) ?: 1L
    }
}
