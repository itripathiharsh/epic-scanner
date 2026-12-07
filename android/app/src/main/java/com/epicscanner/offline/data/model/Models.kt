package com.epicscanner.offline.data.model

data class EpicRecord(
    val id: Int,
    val serialNumber: Int,
    val partNumber: Int,
    val epicNumber: String,
    val epicNormalized: String,
    val sourcePage: Int,
    val voterName: String = "",
    val matchStatus: MatchStatus = MatchStatus.PENDING,
    val matchedAtMs: Long? = null,
)

enum class MatchStatus {
    PENDING,
    MATCHED,
}

enum class SheetType {
    BUNDLED_PDF,
    IMPORTED_PDF,
    IMPORTED_CSV,
}

enum class RecordFilter {
    ALL,
    MATCHED,
    PENDING,
}

data class RegionSheetSummary(
    val id: Long,
    val name: String,
    val sourceFilename: String,
    val sheetType: SheetType,
    val createdAtMs: Long,
    val totalRecords: Int,
    val matchedCount: Int,
    val unmatchedCount: Int,
) {
    val isAllMatched: Boolean
        get() = totalRecords > 0 && matchedCount >= totalRecords
}

data class DashboardStats(
    val totalRecords: Int = 0,
    val matchedCount: Int = 0,
    val unmatchedCount: Int = 0,
) {
    val remainingCount: Int
        get() = (totalRecords - matchedCount).coerceAtLeast(0)
}

data class UnmatchedRecord(
    val id: Long,
    val parentSheetId: Long,
    val epicNumber: String,
    val epicNormalized: String,
    val serialNumber: Int?,
    val partNumber: Int?,
    val reason: String,
    val capturedVia: String,
    val recordedAtMs: Long,
)

data class ParsedSheetRow(
    val serialNumber: Int,
    val partNumber: Int,
    val epicNumber: String,
    val epicNormalized: String,
    val voterName: String = "",
    val sourcePage: Int = 1,
    val matchStatus: MatchStatus = MatchStatus.PENDING,
    val matchedAtMs: Long? = null,
)

data class MatchUpdateResult(
    val sheetId: Long,
    val sheetName: String,
    val matchedCount: Int,
    val totalRecords: Int,
    val justCompletedAllMatched: Boolean,
)

enum class IntegrityStatus {
    VERIFIED,
    ERROR,
}

data class DatabaseMetadata(
    val dbName: String,
    val dbVersion: String,
    val totalRecords: Int,
    val uniqueEpics: Int,
    val duplicateEpicGroups: Int,
    val sourcePdfFilename: String,
    val sourcePdfSha256: String,
    val extractionDate: String,
    val expectedRecordsSha256: String,
    val actualRecordsSha256: String?,
    val sqliteQuickCheckOk: Boolean,
    val integrityStatus: IntegrityStatus,
    val errorMessage: String? = null,
)

sealed interface SearchOutcome {
    val queryEpic: String
    val durationMs: Long
    val sheetId: Long
    val sheetName: String
    val searchSource: String

    data class Found(
        override val queryEpic: String,
        val records: List<EpicRecord>,
        val hasDuplicates: Boolean,
        override val durationMs: Long,
        override val sheetId: Long = 1L,
        override val sheetName: String = "epic_data_1.pdf",
        override val searchSource: String = "MANUAL",
        val loggedToUnmatched: Boolean = false,
    ) : SearchOutcome

    data class NotFound(
        override val queryEpic: String,
        override val durationMs: Long,
        override val sheetId: Long = 1L,
        override val sheetName: String = "epic_data_1.pdf",
        override val searchSource: String = "MANUAL",
        val loggedToUnmatched: Boolean = false,
    ) : SearchOutcome
}
