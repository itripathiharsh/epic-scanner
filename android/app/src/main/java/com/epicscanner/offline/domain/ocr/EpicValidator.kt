package com.epicscanner.offline.domain.ocr

import java.util.Locale

/**
 * Validates and normalizes Indian Voter EPIC identifiers against the observed PDF rule:
 * exactly 3 uppercase ASCII letters followed by 7 ASCII digits (`^[A-Z]{3}[0-9]{7}$`).
 */
object EpicValidator {
    private val EPIC_REGEX = Regex("^[A-Z]{3}[0-9]{7}$")
    private val WHITESPACE_OR_HYPHEN = Regex("[\\s\\-]+")

    fun normalize(rawInput: String): String =
        rawInput.trim()
            .replace(WHITESPACE_OR_HYPHEN, "")
            .uppercase(Locale.US)

    fun isValidFormat(rawOrNormalized: String): Boolean =
        EPIC_REGEX.matches(normalize(rawOrNormalized))

    fun validationError(rawInput: String): String? {
        val normalized = normalize(rawInput)
        if (normalized.isEmpty()) {
            return "Enter an EPIC number (example: XBL2873313)."
        }
        if (normalized.length != 10) {
            return "EPIC number must be 10 characters (3 letters + 7 digits), currently ${normalized.length}."
        }
        val prefix = normalized.substring(0, 3)
        val digits = normalized.substring(3)
        if (!prefix.all { it in 'A'..'Z' }) {
            return "First 3 characters must be uppercase letters (A-Z), got '$prefix'."
        }
        if (!digits.all { it in '0'..'9' }) {
            return "Last 7 characters must be digits (0-9), got '$digits'."
        }
        return null
    }
}
