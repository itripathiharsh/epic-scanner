package com.epicscanner.offline.data.sheets

import com.epicscanner.offline.data.model.EpicRecord
import com.epicscanner.offline.data.model.MatchStatus
import com.epicscanner.offline.data.model.ParsedSheetRow
import com.epicscanner.offline.data.model.UnmatchedRecord
import com.epicscanner.offline.domain.ocr.EpicValidator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin RFC-4180 CSV parser and exporter for processing sheets and unmatched sheets.
 */
object SheetCsvCodec {

    fun parseImportedCsv(csvContent: String): List<ParsedSheetRow> {
        val table = parseCsvLines(csvContent)
        require(table.size >= 2) { "CSV file must contain a header row and at least one record." }

        val headers = table.first().map { it.trim().lowercase(Locale.US) }
        val epicCol = findCol(headers, listOf("epic_number", "epic", "epic number", "epic_normalized"))
            ?: throw IllegalArgumentException("CSV missing required EPIC column (epic_number / epic).")
        val serialCol = findCol(headers, listOf("serial_number", "sr", "sr .no", "sr.no", "serial"))
        val partCol = findCol(headers, listOf("part_number", "part number", "part"))
        val nameCol = findCol(headers, listOf("voter_name", "name"))
        val pageCol = findCol(headers, listOf("source_page", "page"))
        val statusCol = findCol(headers, listOf("match_status", "status"))
        val matchedAtCol = findCol(headers, listOf("matched_at_ms", "matched_at"))

        val rows = mutableListOf<ParsedSheetRow>()
        for (i in 1 until table.size) {
            val cols = table[i]
            if (cols.all { it.isBlank() }) continue
            val epicRaw = cols.getOrNull(epicCol)?.trim().orEmpty()
            val epicNorm = EpicValidator.normalize(epicRaw)
            if (!EpicValidator.isValidFormat(epicNorm)) continue

            val serial = serialCol?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() } ?: (rows.size + 1)
            val part = partCol?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() } ?: 0
            val name = nameCol?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val page = pageCol?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() } ?: 1
            val rawStatus = statusCol?.let { cols.getOrNull(it)?.trim()?.uppercase(Locale.US) }.orEmpty()
            val status = if (rawStatus == "MATCHED" || rawStatus == "GREEN") {
                MatchStatus.MATCHED
            } else {
                MatchStatus.PENDING
            }
            val matchedAt = matchedAtCol?.let { cols.getOrNull(it)?.trim()?.toLongOrNull() }

            rows += ParsedSheetRow(
                serialNumber = serial,
                partNumber = part,
                epicNumber = epicRaw,
                epicNormalized = epicNorm,
                voterName = name,
                sourcePage = page,
                matchStatus = status,
                matchedAtMs = matchedAt,
            )
        }
        require(rows.isNotEmpty()) { "No valid EPIC rows found in CSV." }
        return rows
    }

    fun exportProcessingSheetCsv(
        sheetName: String,
        records: List<EpicRecord>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("serial_number,part_number,epic_number,epic_normalized,voter_name,source_page,match_status,matched_at_utc,sheet_name")
        for (r in records) {
            sb.append(r.serialNumber).append(',')
            sb.append(r.partNumber).append(',')
            sb.append(escapeCsv(r.epicNumber)).append(',')
            sb.append(escapeCsv(r.epicNormalized)).append(',')
            sb.append(escapeCsv(r.voterName)).append(',')
            sb.append(r.sourcePage).append(',')
            sb.append(r.matchStatus.name).append(',')
            sb.append(escapeCsv(r.matchedAtMs?.let { formatUtc(it) }.orEmpty())).append(',')
            sb.appendLine(escapeCsv(sheetName))
        }
        return sb.toString()
    }

    fun exportUnmatchedSheetCsv(
        parentSheetName: String,
        records: List<UnmatchedRecord>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("id,parent_sheet,epic_number,serial_number,part_number,reason,captured_via,recorded_at_utc")
        for (r in records) {
            sb.append(r.id).append(',')
            sb.append(escapeCsv(parentSheetName)).append(',')
            sb.append(escapeCsv(r.epicNumber)).append(',')
            sb.append(r.serialNumber?.toString().orEmpty()).append(',')
            sb.append(r.partNumber?.toString().orEmpty()).append(',')
            sb.append(escapeCsv(r.reason)).append(',')
            sb.append(escapeCsv(r.capturedVia)).append(',')
            sb.appendLine(escapeCsv(formatUtc(r.recordedAtMs)))
        }
        return sb.toString()
    }

    private fun findCol(headers: List<String>, candidates: List<String>): Int? {
        for (cand in candidates) {
            val idx = headers.indexOfFirst { it == cand || it.replace("_", " ") == cand }
            if (idx >= 0) return idx
        }
        return null
    }

    internal fun parseCsvLines(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val clean = content.removePrefix("\uFEFF")

        while (i < clean.length) {
            val ch = clean[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow += field.toString()
                        field.clear()
                    }
                    '\r' -> Unit
                    '\n' -> {
                        currentRow += field.toString()
                        field.clear()
                        rows += currentRow.toList()
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow.toList()
        }
        return rows
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun formatUtc(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }
}
