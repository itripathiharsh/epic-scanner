package com.epicscanner.offline.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.epicscanner.offline.data.model.DashboardStats
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.MatchUpdateResult
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.data.model.RecordFilter
import com.epicscanner.offline.data.model.RegionSheetSummary
import com.epicscanner.offline.data.model.SheetType
import com.epicscanner.offline.data.model.UnmatchedRecord

/**
 * Writable local SQLite workspace storing:
 * 1) Multi-region imported PDF/CSV voter sheets (`sheets` + `sheet_records`)
 * 2) Per-record match tracking (`PENDING` vs `MATCHED`)
 * 3) Dedicated separate `unmatched_records` log per processing sheet.
 *
 * Seeds the default region from the read-only bundled `epic_records.db` on first open.
 */
class SheetWorkspaceDatabaseHelper(
    context: Context,
    private val bundledHelper: EpicDatabaseHelper,
    dbName: String = WORKSPACE_DB_NAME,
) : SQLiteOpenHelper(context, dbName, null, WORKSPACE_DB_VERSION) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val seedLock = Any()

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sheets (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                source_filename TEXT NOT NULL,
                sheet_type TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                total_records INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE sheet_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sheet_id INTEGER NOT NULL,
                serial_number INTEGER NOT NULL,
                part_number INTEGER NOT NULL,
                epic_number TEXT NOT NULL,
                epic_normalized TEXT NOT NULL,
                voter_name TEXT NOT NULL DEFAULT '',
                source_page INTEGER NOT NULL DEFAULT 1,
                match_status TEXT NOT NULL DEFAULT 'PENDING',
                matched_at_ms INTEGER,
                FOREIGN KEY(sheet_id) REFERENCES sheets(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )

        db.execSQL(
            "CREATE INDEX idx_sr_sheet_epic ON sheet_records(sheet_id, epic_normalized)",
        )
        db.execSQL(
            "CREATE INDEX idx_sr_sheet_status_serial ON sheet_records(sheet_id, match_status, serial_number, id)",
        )
        db.execSQL(
            "CREATE INDEX idx_sr_sheet_serial ON sheet_records(sheet_id, serial_number, id)",
        )
        db.execSQL(
            "CREATE INDEX idx_sr_sheet_part_serial ON sheet_records(sheet_id, part_number, serial_number, id)",
        )

        db.execSQL(
            """
            CREATE TABLE unmatched_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                parent_sheet_id INTEGER NOT NULL,
                epic_number TEXT NOT NULL,
                epic_normalized TEXT NOT NULL,
                serial_number INTEGER,
                part_number INTEGER,
                reason TEXT NOT NULL,
                captured_via TEXT NOT NULL,
                recorded_at_ms INTEGER NOT NULL,
                FOREIGN KEY(parent_sheet_id) REFERENCES sheets(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_unmatched_parent_epic ON unmatched_records(parent_sheet_id, epic_normalized)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_sr_sheet_part_serial ON sheet_records(sheet_id, part_number, serial_number, id)",
            )
        }
    }

    fun ensureDefaultSheetSeeded(): Long {
        val db = writableDatabase
        synchronized(seedLock) {
            val existingCount = db.rawQuery("SELECT COUNT(*) FROM sheets", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            if (existingCount > 0) {
                val activeId = getActiveSheetId()
                if (activeId > 0 && sheetExists(db, activeId)) {
                    return activeId
                }
                val firstId = db.rawQuery("SELECT id FROM sheets ORDER BY id ASC LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else 1L
                }
                setActiveSheetId(firstId)
                return firstId
            }

            val bundledDb = bundledHelper.ensureDatabaseOpen()
            val bundledMeta = bundledHelper.loadDatabaseMetadata(verifyFullHash = false)
            val now = System.currentTimeMillis()
            var seededSheetId = 1L

            db.beginTransaction()
            try {
                val sheetValues = ContentValues().apply {
                    put("name", "Default Region (${bundledMeta.sourcePdfFilename})")
                    put("source_filename", bundledMeta.sourcePdfFilename)
                    put("sheet_type", SheetType.BUNDLED_PDF.name)
                    put("created_at_ms", now)
                    put("total_records", bundledMeta.totalRecords)
                }
                seededSheetId = db.insertOrThrow("sheets", null, sheetValues)

                val stmt = db.compileStatement(
                    """
                    INSERT INTO sheet_records (
                        sheet_id, serial_number, part_number, epic_number,
                        epic_normalized, voter_name, source_page, match_status, matched_at_ms
                    ) VALUES (?, ?, ?, ?, ?, '', ?, 'PENDING', NULL)
                    """.trimIndent(),
                )

                var insertedCount = 0
                bundledDb.rawQuery(
                    """
                    SELECT serial_number, part_number, epic_number, epic_normalized, source_page
                    FROM epic_records
                    ORDER BY id ASC
                    """.trimIndent(),
                    null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        stmt.clearBindings()
                        stmt.bindLong(1, seededSheetId)
                        stmt.bindLong(2, cursor.getLong(0))
                        stmt.bindLong(3, cursor.getLong(1))
                        stmt.bindString(4, cursor.getString(2))
                        stmt.bindString(5, cursor.getString(3))
                        stmt.bindLong(6, cursor.getLong(4))
                        stmt.executeInsert()
                        insertedCount++
                    }
                }
                stmt.close()

                db.execSQL(
                    "UPDATE sheets SET total_records = ? WHERE id = ?",
                    arrayOf(insertedCount, seededSheetId),
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

            setActiveSheetId(seededSheetId)
            return seededSheetId
        }
    }

    fun getActiveSheetId(): Long = prefs.getLong(KEY_ACTIVE_SHEET_ID, -1L)

    fun setActiveSheetId(sheetId: Long) {
        prefs.edit().putLong(KEY_ACTIVE_SHEET_ID, sheetId).apply()
    }

    fun listSheets(): List<RegionSheetSummary> {
        ensureDefaultSheetSeeded()
        val db = readableDatabase
        val sql = """
            SELECT
                s.id,
                s.name,
                s.source_filename,
                s.sheet_type,
                s.created_at_ms,
                s.total_records,
                COALESCE((
                    SELECT COUNT(*) FROM sheet_records sr
                    WHERE sr.sheet_id = s.id AND sr.match_status = 'MATCHED'
                ), 0) AS matched_count,
                COALESCE((
                    SELECT COUNT(*) FROM unmatched_records ur
                    WHERE ur.parent_sheet_id = s.id
                ), 0) AS unmatched_count
            FROM sheets s
            ORDER BY s.id ASC
        """.trimIndent()

        val result = mutableListOf<RegionSheetSummary>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                result += RegionSheetSummary(
                    id = c.getLong(0),
                    name = c.getString(1),
                    sourceFilename = c.getString(2),
                    sheetType = SheetType.valueOf(c.getString(3)),
                    createdAtMs = c.getLong(4),
                    totalRecords = c.getInt(5),
                    matchedCount = c.getInt(6),
                    unmatchedCount = c.getInt(7),
                )
            }
        }
        return result
    }

    fun getSheetSummary(sheetId: Long): RegionSheetSummary? =
        listSheets().firstOrNull { it.id == sheetId }

    fun findExactByNormalizedEpic(sheetId: Long, normalizedEpic: String): List<EpicRecord> {
        val db = readableDatabase
        val sql = """
            SELECT id, serial_number, part_number, epic_number, epic_normalized,
                   source_page, voter_name, match_status, matched_at_ms
            FROM sheet_records
            WHERE sheet_id = ? AND epic_normalized = ?
            ORDER BY serial_number ASC, id ASC
        """.trimIndent()

        val list = mutableListOf<EpicRecord>()
        db.rawQuery(sql, arrayOf(sheetId.toString(), normalizedEpic)).use { c ->
            while (c.moveToNext()) {
                list += c.toEpicRecord()
            }
        }
        return list
    }

    fun markRecordsMatched(sheetId: Long, recordIds: List<Int>): MatchUpdateResult {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        var matchedBefore = 0
        var matchedAfter = 0
        var total = 0
        var sheetName = ""

        db.beginTransaction()
        try {
            matchedBefore = countMatched(db, sheetId)
            if (recordIds.isNotEmpty()) {
                val stmt = db.compileStatement(
                    "UPDATE sheet_records SET match_status = 'MATCHED', matched_at_ms = ? WHERE sheet_id = ? AND id = ?",
                )
                for (rid in recordIds) {
                    stmt.clearBindings()
                    stmt.bindLong(1, now)
                    stmt.bindLong(2, sheetId)
                    stmt.bindLong(3, rid.toLong())
                    stmt.executeUpdateDelete()
                }
                stmt.close()
            }
            matchedAfter = countMatched(db, sheetId)
            total = countTotal(db, sheetId)
            sheetName = readSheetName(db, sheetId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return MatchUpdateResult(
            sheetId = sheetId,
            sheetName = sheetName,
            matchedCount = matchedAfter,
            totalRecords = total,
            justCompletedAllMatched = total > 0 && matchedAfter >= total && matchedBefore < total,
        )
    }

    fun markRecordPending(sheetId: Long, recordId: Int): MatchUpdateResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "UPDATE sheet_records SET match_status = 'PENDING', matched_at_ms = NULL WHERE sheet_id = ? AND id = ?",
                arrayOf(sheetId, recordId),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val matched = countMatched(db, sheetId)
        val total = countTotal(db, sheetId)
        return MatchUpdateResult(
            sheetId = sheetId,
            sheetName = readSheetName(db, sheetId),
            matchedCount = matched,
            totalRecords = total,
            justCompletedAllMatched = false,
        )
    }

    fun recordUnmatchedEntry(
        parentSheetId: Long,
        epicNumber: String,
        epicNormalized: String,
        serialNumber: Int?,
        partNumber: Int?,
        reason: String,
        capturedVia: String,
    ) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val existingId = findExistingUnmatchedId(db, parentSheetId, epicNormalized, serialNumber)
            val values = ContentValues().apply {
                put("parent_sheet_id", parentSheetId)
                put("epic_number", epicNumber)
                put("epic_normalized", epicNormalized)
                if (serialNumber != null) put("serial_number", serialNumber) else putNull("serial_number")
                if (partNumber != null) put("part_number", partNumber) else putNull("part_number")
                put("reason", reason)
                put("captured_via", capturedVia)
                put("recorded_at_ms", now)
            }
            if (existingId != null) {
                db.update("unmatched_records", values, "id = ?", arrayOf(existingId.toString()))
            } else {
                db.insertOrThrow("unmatched_records", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun queryDistinctPartNumbers(sheetId: Long): List<Int> {
        val db = readableDatabase
        val parts = mutableListOf<Int>()
        db.rawQuery(
            "SELECT DISTINCT part_number FROM sheet_records WHERE sheet_id = ? ORDER BY part_number ASC",
            arrayOf(sheetId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                parts += c.getInt(0)
            }
        }
        return parts
    }

    private fun buildSheetRecordsWhere(
        sheetId: Long,
        searchQuery: String,
        filter: RecordFilter,
        partNumber: Int?,
    ): Pair<String, Array<String>> {
        val args = mutableListOf(sheetId.toString())
        val where = StringBuilder("sheet_id = ?")

        if (partNumber != null) {
            where.append(" AND part_number = ?")
            args.add(partNumber.toString())
        }

        when (filter) {
            RecordFilter.ALL -> Unit
            RecordFilter.MATCHED -> where.append(" AND match_status = 'MATCHED'")
            RecordFilter.PENDING -> where.append(" AND match_status = 'PENDING'")
        }

        val q = searchQuery.trim()
        if (q.isNotEmpty()) {
            val like = "%${q.uppercase()}%"
            where.append(
                " AND (epic_normalized LIKE ? OR CAST(serial_number AS TEXT) LIKE ? OR CAST(part_number AS TEXT) LIKE ? OR UPPER(voter_name) LIKE ?)",
            )
            args.add(like)
            args.add(like)
            args.add(like)
            args.add(like)
        }

        return where.toString() to args.toTypedArray()
    }

    private fun buildUnmatchedWhere(
        parentSheetId: Long,
        searchQuery: String,
        partNumber: Int?,
    ): Pair<String, Array<String>> {
        val args = mutableListOf(parentSheetId.toString())
        val where = StringBuilder("parent_sheet_id = ?")

        if (partNumber != null) {
            where.append(" AND part_number = ?")
            args.add(partNumber.toString())
        }

        val q = searchQuery.trim()
        if (q.isNotEmpty()) {
            val like = "%${q.uppercase()}%"
            where.append(" AND (epic_normalized LIKE ? OR COALESCE(CAST(serial_number AS TEXT), '') LIKE ? OR UPPER(reason) LIKE ?)")
            args.add(like)
            args.add(like)
            args.add(like)
        }

        return where.toString() to args.toTypedArray()
    }

    fun querySheetStats(
        sheetId: Long,
        searchQuery: String = "",
        partNumber: Int? = null,
    ): DashboardStats {
        val db = readableDatabase
        val (whereSql, args) = buildSheetRecordsWhere(
            sheetId = sheetId,
            searchQuery = searchQuery,
            filter = RecordFilter.ALL,
            partNumber = partNumber,
        )
        var total = 0
        var matched = 0
        db.rawQuery(
            """
            SELECT
                COUNT(*) AS total_count,
                COALESCE(SUM(CASE WHEN match_status = 'MATCHED' THEN 1 ELSE 0 END), 0) AS matched_count
            FROM sheet_records
            WHERE $whereSql
            """.trimIndent(),
            args,
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0)
                matched = c.getInt(1)
            }
        }

        val (uWhereSql, uArgs) = buildUnmatchedWhere(
            parentSheetId = sheetId,
            searchQuery = searchQuery,
            partNumber = partNumber,
        )
        val unmatched = db.rawQuery(
            "SELECT COUNT(*) FROM unmatched_records WHERE $uWhereSql",
            uArgs,
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        return DashboardStats(
            totalRecords = total,
            matchedCount = matched,
            unmatchedCount = unmatched,
        )
    }

    fun querySheetRecords(
        sheetId: Long,
        searchQuery: String,
        filter: RecordFilter,
        partNumber: Int?,
        limit: Int,
        offset: Int,
    ): List<EpicRecord> {
        val db = readableDatabase
        val (whereSql, args) = buildSheetRecordsWhere(
            sheetId = sheetId,
            searchQuery = searchQuery,
            filter = filter,
            partNumber = partNumber,
        )

        val sql = """
            SELECT id, serial_number, part_number, epic_number, epic_normalized,
                   source_page, voter_name, match_status, matched_at_ms
            FROM sheet_records
            WHERE $whereSql
            ORDER BY serial_number ASC, id ASC
            LIMIT $limit OFFSET $offset
        """.trimIndent()

        val list = mutableListOf<EpicRecord>()
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += c.toEpicRecord()
            }
        }
        return list
    }

    fun getAllSheetRecordsForExport(sheetId: Long): List<EpicRecord> =
        querySheetRecords(sheetId, "", RecordFilter.ALL, partNumber = null, limit = 1_000_000, offset = 0)

    fun queryUnmatchedRecords(
        parentSheetId: Long,
        searchQuery: String = "",
        partNumber: Int? = null,
    ): List<UnmatchedRecord> {
        val db = readableDatabase
        val (whereSql, args) = buildUnmatchedWhere(
            parentSheetId = parentSheetId,
            searchQuery = searchQuery,
            partNumber = partNumber,
        )

        val sql = """
            SELECT id, parent_sheet_id, epic_number, epic_normalized,
                   serial_number, part_number, reason, captured_via, recorded_at_ms
            FROM unmatched_records
            WHERE $whereSql
            ORDER BY recorded_at_ms DESC, id DESC
        """.trimIndent()

        val list = mutableListOf<UnmatchedRecord>()
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list += UnmatchedRecord(
                    id = c.getLong(0),
                    parentSheetId = c.getLong(1),
                    epicNumber = c.getString(2),
                    epicNormalized = c.getString(3),
                    serialNumber = if (c.isNull(4)) null else c.getInt(4),
                    partNumber = if (c.isNull(5)) null else c.getInt(5),
                    reason = c.getString(6),
                    capturedVia = c.getString(7),
                    recordedAtMs = c.getLong(8),
                )
            }
        }
        return list
    }

    fun deleteUnmatchedEntry(entryId: Long) {
        writableDatabase.delete("unmatched_records", "id = ?", arrayOf(entryId.toString()))
    }

    fun insertNewSheet(
        name: String,
        sourceFilename: String,
        sheetType: SheetType,
        rows: List<ParsedSheetRow>,
    ): RegionSheetSummary {
        require(rows.isNotEmpty()) { "Cannot import an empty sheet ($sourceFilename)." }
        val db = writableDatabase
        val now = System.currentTimeMillis()
        var newSheetId = -1L

        db.beginTransaction()
        try {
            val sheetValues = ContentValues().apply {
                put("name", name)
                put("source_filename", sourceFilename)
                put("sheet_type", sheetType.name)
                put("created_at_ms", now)
                put("total_records", rows.size)
            }
            newSheetId = db.insertOrThrow("sheets", null, sheetValues)

            val stmt = db.compileStatement(
                """
                INSERT INTO sheet_records (
                    sheet_id, serial_number, part_number, epic_number,
                    epic_normalized, voter_name, source_page, match_status, matched_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            )
            for (row in rows) {
                stmt.clearBindings()
                stmt.bindLong(1, newSheetId)
                stmt.bindLong(2, row.serialNumber.toLong())
                stmt.bindLong(3, row.partNumber.toLong())
                stmt.bindString(4, row.epicNumber)
                stmt.bindString(5, row.epicNormalized)
                stmt.bindString(6, row.voterName)
                stmt.bindLong(7, row.sourcePage.toLong())
                stmt.bindString(8, row.matchStatus.name)
                if (row.matchedAtMs != null) {
                    stmt.bindLong(9, row.matchedAtMs)
                } else {
                    stmt.bindNull(9)
                }
                stmt.executeInsert()
            }
            stmt.close()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        setActiveSheetId(newSheetId)
        return checkNotNull(getSheetSummary(newSheetId))
    }

    fun deleteSheet(sheetId: Long): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("sheets", "id = ?", arrayOf(sheetId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val remaining = listSheets()
        val nextId = if (remaining.isNotEmpty()) {
            remaining.first().id
        } else {
            ensureDefaultSheetSeeded()
        }
        setActiveSheetId(nextId)
        return nextId
    }

    private fun findExistingUnmatchedId(
        db: SQLiteDatabase,
        parentSheetId: Long,
        epicNormalized: String,
        serialNumber: Int?,
    ): Long? {
        val sql = if (serialNumber != null) {
            "SELECT id FROM unmatched_records WHERE parent_sheet_id = ? AND epic_normalized = ? AND serial_number = ? LIMIT 1"
        } else {
            "SELECT id FROM unmatched_records WHERE parent_sheet_id = ? AND epic_normalized = ? AND serial_number IS NULL LIMIT 1"
        }
        val args = if (serialNumber != null) {
            arrayOf(parentSheetId.toString(), epicNormalized, serialNumber.toString())
        } else {
            arrayOf(parentSheetId.toString(), epicNormalized)
        }
        return db.rawQuery(sql, args).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }
    }

    private fun sheetExists(db: SQLiteDatabase, sheetId: Long): Boolean =
        db.rawQuery("SELECT 1 FROM sheets WHERE id = ? LIMIT 1", arrayOf(sheetId.toString())).use {
            it.moveToFirst()
        }

    private fun countMatched(db: SQLiteDatabase, sheetId: Long): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM sheet_records WHERE sheet_id = ? AND match_status = 'MATCHED'",
            arrayOf(sheetId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun countTotal(db: SQLiteDatabase, sheetId: Long): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM sheet_records WHERE sheet_id = ?",
            arrayOf(sheetId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun readSheetName(db: SQLiteDatabase, sheetId: Long): String =
        db.rawQuery(
            "SELECT name FROM sheets WHERE id = ?",
            arrayOf(sheetId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else "" }

    private fun android.database.Cursor.toEpicRecord(): EpicRecord = EpicRecord(
        id = getInt(0),
        serialNumber = getInt(1),
        partNumber = getInt(2),
        epicNumber = getString(3),
        epicNormalized = getString(4),
        sourcePage = getInt(5),
        voterName = getString(6),
        matchStatus = runCatching { MatchStatus.valueOf(getString(7)) }.getOrDefault(MatchStatus.PENDING),
        matchedAtMs = if (isNull(8)) null else getLong(8),
    )

    companion object {
        private const val WORKSPACE_DB_NAME = "epic_sheets_workspace.db"
        private const val WORKSPACE_DB_VERSION = 2
        private const val PREFS_NAME = "epic_workspace_prefs"
        private const val KEY_ACTIVE_SHEET_ID = "active_sheet_id"
    }
}
