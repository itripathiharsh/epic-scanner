package com.epicscanner.offline.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.epicscanner.offline.data.model.DatabaseMetadata
import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.IntegrityStatus
import java.io.File
import java.security.MessageDigest

/**
 * Thread-safe, read-only SQLite access helper backed by the bundled asset database.
 *
 * Copies `assets/databases/epic_records.db` atomically to `noBackupFilesDir` on first
 * run and opens it strictly in `OPEN_READONLY` mode so the PDF dataset remains
 * immutable during runtime.
 */
class EpicDatabaseHelper(
    private val context: Context,
    private val assetPath: String = DEFAULT_ASSET_PATH,
    private val targetFileName: String = TARGET_DB_FILENAME,
) {
    private val dbLock = Any()

    @Volatile
    private var readableDb: SQLiteDatabase? = null

    fun ensureDatabaseOpen(): SQLiteDatabase {
        readableDb?.let { if (it.isOpen) return it }
        synchronized(dbLock) {
            readableDb?.let { if (it.isOpen) return it }
            val dbFile = prepareDatabaseFile()
            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )
            readableDb = db
            return db
        }
    }

    private fun prepareDatabaseFile(): File {
        val targetDir = context.noBackupFilesDir ?: context.filesDir
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val dbFile = File(targetDir, targetFileName)
        val markerFile = File(targetDir, "$targetFileName.sha256")
        val assetSha256 = computeAssetSha256()

        val alreadyUpToDate = dbFile.exists() &&
            dbFile.length() > 0L &&
            markerFile.exists() &&
            markerFile.readText().trim() == assetSha256

        if (!alreadyUpToDate) {
            val tmpFile = File(targetDir, "$targetFileName.tmp")
            if (tmpFile.exists()) tmpFile.delete()
            context.assets.open(assetPath).use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.fd.sync()
                }
            }
            if (dbFile.exists()) dbFile.delete()
            check(tmpFile.renameTo(dbFile)) {
                "Failed to move staged database into ${dbFile.absolutePath}"
            }
            markerFile.writeText(assetSha256)
        }
        return dbFile
    }

    private fun computeAssetSha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        context.assets.open(assetPath).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun findExactByNormalizedEpic(normalizedEpic: String): List<EpicRecord> {
        val db = ensureDatabaseOpen()
        val sql = """
            SELECT id, serial_number, part_number, epic_number, epic_normalized, source_page
            FROM epic_records
            WHERE epic_normalized = ?
            ORDER BY serial_number ASC, id ASC
        """.trimIndent()

        val results = mutableListOf<EpicRecord>()
        db.rawQuery(sql, arrayOf(normalizedEpic)).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val srIdx = cursor.getColumnIndexOrThrow("serial_number")
            val partIdx = cursor.getColumnIndexOrThrow("part_number")
            val epicIdx = cursor.getColumnIndexOrThrow("epic_number")
            val normIdx = cursor.getColumnIndexOrThrow("epic_normalized")
            val pageIdx = cursor.getColumnIndexOrThrow("source_page")
            while (cursor.moveToNext()) {
                results += EpicRecord(
                    id = cursor.getInt(idIdx),
                    serialNumber = cursor.getInt(srIdx),
                    partNumber = cursor.getInt(partIdx),
                    epicNumber = cursor.getString(epicIdx),
                    epicNormalized = cursor.getString(normIdx),
                    sourcePage = cursor.getInt(pageIdx),
                )
            }
        }
        return results
    }

    fun loadDatabaseMetadata(verifyFullHash: Boolean = true): DatabaseMetadata {
        return try {
            val db = ensureDatabaseOpen()
            val metaMap = mutableMapOf<String, String>()
            db.rawQuery("SELECT key, value FROM database_metadata", null).use { cursor ->
                while (cursor.moveToNext()) {
                    metaMap[cursor.getString(0)] = cursor.getString(1)
                }
            }

            val actualCount = db.rawQuery("SELECT COUNT(*) FROM epic_records", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }

            val quickCheckOk = db.rawQuery("PRAGMA quick_check", null).use { cursor ->
                cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
            }

            val expectedSha = metaMap["records_sha256"].orEmpty()
            val actualSha = if (verifyFullHash) computeLiveRecordsSha256(db) else null
            val expectedCount = metaMap["total_records"]?.toIntOrNull() ?: -1

            val isIntegrityOk = quickCheckOk &&
                actualCount > 0 &&
                actualCount == expectedCount &&
                (!verifyFullHash || actualSha == expectedSha)

            DatabaseMetadata(
                dbName = metaMap["db_name"] ?: "epic_records.db",
                dbVersion = metaMap["db_version"] ?: "1",
                totalRecords = actualCount,
                uniqueEpics = metaMap["unique_epics"]?.toIntOrNull() ?: 0,
                duplicateEpicGroups = metaMap["duplicate_epic_groups"]?.toIntOrNull() ?: 0,
                sourcePdfFilename = metaMap["source_pdf_filename"] ?: "epic_data_1.pdf",
                sourcePdfSha256 = metaMap["source_pdf_sha256"].orEmpty(),
                extractionDate = metaMap["extraction_date"].orEmpty(),
                expectedRecordsSha256 = expectedSha,
                actualRecordsSha256 = actualSha,
                sqliteQuickCheckOk = quickCheckOk,
                integrityStatus = if (isIntegrityOk) IntegrityStatus.VERIFIED else IntegrityStatus.ERROR,
                errorMessage = if (isIntegrityOk) null else "Checksum or record count verification failed",
            )
        } catch (t: Throwable) {
            DatabaseMetadata(
                dbName = "epic_records.db",
                dbVersion = "1",
                totalRecords = 0,
                uniqueEpics = 0,
                duplicateEpicGroups = 0,
                sourcePdfFilename = "epic_data_1.pdf",
                sourcePdfSha256 = "",
                extractionDate = "",
                expectedRecordsSha256 = "",
                actualRecordsSha256 = null,
                sqliteQuickCheckOk = false,
                integrityStatus = IntegrityStatus.ERROR,
                errorMessage = t.message ?: "Unable to open local database",
            )
        }
    }

    private fun computeLiveRecordsSha256(db: SQLiteDatabase): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sql = """
            SELECT id, serial_number, part_number, epic_number, epic_normalized, source_page
            FROM epic_records
            ORDER BY id ASC
        """.trimIndent()
        db.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                val rowLine = buildString {
                    append(cursor.getInt(0)).append('|')
                    append(cursor.getInt(1)).append('|')
                    append(cursor.getInt(2)).append('|')
                    append(cursor.getString(3)).append('|')
                    append(cursor.getString(4)).append('|')
                    append(cursor.getInt(5)).append('\n')
                }
                digest.update(rowLine.toByteArray(Charsets.UTF_8))
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun close() {
        synchronized(dbLock) {
            readableDb?.close()
            readableDb = null
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH = "databases/epic_records.db"
        const val TARGET_DB_FILENAME = "epic_records_v1.db"
    }
}
