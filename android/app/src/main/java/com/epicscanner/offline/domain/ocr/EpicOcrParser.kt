package com.epicscanner.offline.domain.ocr

import java.util.Locale

/**
 * Pure Kotlin OCR post-processor for printed Indian Voter EPIC numbers (`^[A-Z]{3}[0-9]{7}$`).
 *
 * Key safety design:
 * - Rejects postal barcodes (`BX876245875IN`), form reference numbers (`S24177G6N...`),
 *   envelope codes (`M2164258`), pin codes, URLs, and QR payloads completely.
 * - Uses strict positional correction rules for OCR confusions (`O/0`, `I/1`, `B/8`, `S/5`,
 *   `Z/2`, `G/6`) based on character position (0..2 = letters, 3..9 = digits), tracking how
 *   many substitutions were applied.
 * - Never randomly picks among multiple distinct EPIC candidates.
 * - Routes uncertain, corrected, low-confidence, out-of-ROI, or multi-candidate reads to
 *   VERIFY SCAN (`UncertainNeedsVerification`) instead of risking a false FOUND or NOT FOUND.
 */
class EpicOcrParser(
    private val minElementConfidence: Float = 0.72f,
    private val requiredStableFramesWithConfidence: Int = 2,
    private val requiredStableFramesWithoutConfidence: Int = 3,
) {
    private val recentRoiHistory = ArrayDeque<String>(MAX_HISTORY)

    fun resetStability() {
        recentRoiHistory.clear()
    }

    fun analyzeFrame(
        lines: List<OcrLineInput>,
        guideRoi: NormalizedRect = NormalizedRect.DEFAULT_SCAN_GUIDE,
        manualCapture: Boolean = false,
    ): OcrFrameAnalysis {
        val candidates = extractCandidates(lines, guideRoi)
        if (candidates.isEmpty()) {
            return if (manualCapture) {
                OcrFrameAnalysis.UncertainNeedsVerification(
                    primaryCandidate = null,
                    alternativeCandidates = emptyList(),
                    reason = "No readable EPIC number found. Retake with the EPIC code inside the frame or enter manually.",
                )
            } else {
                OcrFrameAnalysis.ScanningNoCandidate(
                    message = "Align the 10-character EPIC number inside the box",
                )
            }
        }

        val roiCandidates = candidates.filter { it.inGuideRoi }
        val activePool = if (roiCandidates.isNotEmpty()) roiCandidates else candidates
        val distinctEpics = activePool.map { it.correctedEpic }.distinct()

        // Multiple distinct EPICs found in active region -> never choose randomly.
        if (distinctEpics.size > 1) {
            return OcrFrameAnalysis.UncertainNeedsVerification(
                primaryCandidate = activePool.first(),
                alternativeCandidates = activePool.distinctBy { it.correctedEpic },
                reason = "Multiple possible EPIC numbers detected (${distinctEpics.joinToString(", ")}). Please select or confirm.",
            )
        }

        val best = activePool.first()

        // Any OCR character substitution, split token, out-of-ROI capture, or low ML confidence
        // goes through human verification rather than risking an accidental NOT FOUND.
        val confidenceOk = best.meanConfidence == null ||
            best.meanConfidence <= 0f ||
            best.meanConfidence >= minElementConfidence
        val hasMeasuredConfidence = best.meanConfidence != null && best.meanConfidence > 0f

        val cleanRoiCandidate = best.inGuideRoi &&
            best.correctionCount == 0 &&
            !best.wasSplitToken &&
            confidenceOk

        if (!cleanRoiCandidate) {
            if (!manualCapture) {
                // During live preview, avoid snapping immediately on outside-ROI or low-confidence text.
                if (!best.inGuideRoi) {
                    return OcrFrameAnalysis.ScanningNoCandidate(
                        message = "Center the printed EPIC (${best.correctedEpic}) inside the green guide",
                    )
                }
                return OcrFrameAnalysis.UncertainNeedsVerification(
                    primaryCandidate = best,
                    alternativeCandidates = listOf(best),
                    reason = buildUncertaintyReason(best, confidenceOk),
                )
            }
            return OcrFrameAnalysis.UncertainNeedsVerification(
                primaryCandidate = best,
                alternativeCandidates = activePool.distinctBy { it.correctedEpic },
                reason = buildUncertaintyReason(best, confidenceOk),
            )
        }

        // Track clean ROI stability across consecutive frames
        recentRoiHistory.addLast(best.correctedEpic)
        while (recentRoiHistory.size > MAX_HISTORY) {
            recentRoiHistory.removeFirst()
        }
        val hits = recentRoiHistory.count { it == best.correctedEpic }
        val threshold = if (hasMeasuredConfidence) {
            requiredStableFramesWithConfidence
        } else {
            requiredStableFramesWithoutConfidence
        }

        return if (manualCapture || hits >= threshold) {
            OcrFrameAnalysis.ConfidentMatch(
                epicNumber = best.correctedEpic,
                candidate = best,
                stabilityHits = hits,
            )
        } else {
            OcrFrameAnalysis.ScanningNoCandidate(
                message = "Hold steady to confirm ${best.correctedEpic}...",
            )
        }
    }

    internal fun extractCandidates(
        lines: List<OcrLineInput>,
        guideRoi: NormalizedRect,
    ): List<OcrCandidate> {
        val rawCandidates = mutableListOf<OcrCandidate>()

        for (line in lines) {
            if (isUrlOrNonEpicContext(line.text)) continue

            val tokens = tokenizeLine(line, guideRoi)
            for (token in tokens) {
                parseTokenToCandidate(token, wasSplitToken = false)
                    ?.let { rawCandidates += it }
            }

            // Support OCR splits such as "XBL 2873313" across two adjacent elements on one line
            for (i in 0 until tokens.lastIndex) {
                val first = tokens[i]
                val second = tokens[i + 1]
                val combinedText = first.cleanText + second.cleanText
                if (combinedText.length == 10 &&
                    first.cleanText.length in 2..4 &&
                    second.cleanText.length in 6..8
                ) {
                    val combinedConf = averageConfidences(listOf(first.confidence, second.confidence))
                    val inRoi = first.inGuideRoi || second.inGuideRoi
                    parseCombinedStringsToCandidate(
                        rawDisplay = "${first.rawText} ${second.rawText}",
                        clean10 = combinedText,
                        confidence = combinedConf,
                        inGuideRoi = inRoi,
                        wasSplitToken = true,
                    )?.let { rawCandidates += it }
                }
            }
        }

        // Deduplicate by correctedEpic keeping highest-ranked instance
        return rawCandidates
            .sortedWith(
                compareByDescending<OcrCandidate> { it.inGuideRoi }
                    .thenBy { it.correctionCount }
                    .thenBy { it.wasSplitToken }
                    .thenByDescending { it.meanConfidence ?: 0.5f },
            )
            .distinctBy { it.correctedEpic }
    }

    private fun tokenizeLine(line: OcrLineInput, guideRoi: NormalizedRect): List<TokenUnit> {
        return if (line.elements.isNotEmpty()) {
            line.elements.mapNotNull { el ->
                val stripped = stripEdgePunctuation(el.text)
                if (stripped.isEmpty()) null
                else TokenUnit(
                    rawText = el.text.trim(),
                    cleanText = stripped,
                    confidence = el.confidence,
                    inGuideRoi = el.box?.let { guideRoi.containsCenterOf(it) }
                        ?: line.box?.let { guideRoi.containsCenterOf(it) }
                        ?: true,
                )
            }
        } else {
            val lineInRoi = line.box?.let { guideRoi.containsCenterOf(it) } ?: true
            line.text.trim().split(Regex("\\s+")).mapNotNull { word ->
                val stripped = stripEdgePunctuation(word)
                if (stripped.isEmpty()) null
                else TokenUnit(
                    rawText = word,
                    cleanText = stripped,
                    confidence = null,
                    inGuideRoi = lineInRoi,
                )
            }
        }
    }

    private fun parseTokenToCandidate(
        token: TokenUnit,
        wasSplitToken: Boolean,
    ): OcrCandidate? {
        val clean = token.cleanText
        if (clean.length != 10) return null
        if (INDIA_POST_TRACKING_REGEX.matches(clean)) return null
        return parseCombinedStringsToCandidate(
            rawDisplay = token.rawText,
            clean10 = clean,
            confidence = token.confidence,
            inGuideRoi = token.inGuideRoi,
            wasSplitToken = wasSplitToken,
        )
    }

    private fun parseCombinedStringsToCandidate(
        rawDisplay: String,
        clean10: String,
        confidence: Float?,
        inGuideRoi: Boolean,
        wasSplitToken: Boolean,
    ): OcrCandidate? {
        if (clean10.length != 10) return null
        // Reject tokens containing non-alphanumeric junk inside
        if (!clean10.all { it.isLetterOrDigit() }) return null
        if (INDIA_POST_TRACKING_REGEX.matches(clean10)) return null

        val outChars = CharArray(10)
        val corrections = mutableListOf<String>()

        // Positions 0..2: expect uppercase ASCII letters A..Z
        for (idx in 0..2) {
            val ch = clean10[idx]
            val upper = ch.uppercaseChar()
            if (upper in 'A'..'Z') {
                outChars[idx] = upper
            } else {
                val mapped = DIGIT_TO_LETTER[ch] ?: return null
                outChars[idx] = mapped
                corrections += "pos ${idx + 1}: '$ch'->'$mapped'"
            }
        }

        // Positions 3..9: expect ASCII digits 0..9
        for (idx in 3..9) {
            val ch = clean10[idx]
            if (ch in '0'..'9') {
                outChars[idx] = ch
            } else {
                val mapped = LETTER_TO_DIGIT[ch] ?: LETTER_TO_DIGIT[ch.uppercaseChar()] ?: return null
                outChars[idx] = mapped
                corrections += "pos ${idx + 1}: '$ch'->'$mapped'"
            }
        }

        // Allow at most 2 OCR confusion substitutions to avoid hallucinating IDs from noise
        if (corrections.size > 2) return null

        val corrected = String(outChars)
        if (!EpicValidator.isValidFormat(corrected)) return null

        return OcrCandidate(
            rawText = rawDisplay,
            correctedEpic = corrected,
            correctionCount = corrections.size,
            appliedCorrections = corrections,
            meanConfidence = confidence,
            inGuideRoi = inGuideRoi,
            wasSplitToken = wasSplitToken,
        )
    }

    private fun buildUncertaintyReason(candidate: OcrCandidate, confidenceOk: Boolean): String {
        return when {
            candidate.correctionCount > 0 ->
                "Applied OCR correction (${candidate.appliedCorrections.joinToString(", ")}). Please verify before searching."
            candidate.wasSplitToken ->
                "EPIC characters appeared spaced apart (${candidate.rawText}). Please verify."
            !confidenceOk ->
                "Low OCR confidence for ${candidate.correctedEpic}. Please verify before searching."
            !candidate.inGuideRoi ->
                "EPIC detected outside the scanning box. Please verify."
            else ->
                "Please verify the detected EPIC number."
        }
    }

    private fun isUrlOrNonEpicContext(lineText: String): Boolean {
        val upper = lineText.uppercase(Locale.US)
        return upper.contains("HTTP") ||
            upper.contains("WWW.") ||
            upper.contains("GOV.IN")
    }

    private fun stripEdgePunctuation(raw: String): String {
        val trimmed = raw.trim { !it.isLetterOrDigit() }
        // Ignore hyphenated words like PIN-229126 or multi-segment URLs containing '/'
        if (trimmed.contains('/')) return ""
        return trimmed
    }

    private fun averageConfidences(values: List<Float?>): Float? {
        val present = values.filterNotNull().filter { it > 0f }
        return if (present.isEmpty()) null else present.average().toFloat()
    }

    private data class TokenUnit(
        val rawText: String,
        val cleanText: String,
        val confidence: Float?,
        val inGuideRoi: Boolean,
    )

    companion object {
        private const val MAX_HISTORY = 3
        private val INDIA_POST_TRACKING_REGEX = Regex("^[A-Za-z]{2}[0-9]{9}[A-Za-z]{2}$")

        // Strictly limited OCR character-confusion pairs in alphabetic positions (0..2)
        private val DIGIT_TO_LETTER = mapOf(
            '0' to 'O',
            '1' to 'I',
            '8' to 'B',
            '5' to 'S',
            '2' to 'Z',
            '6' to 'G',
        )

        // Strictly limited OCR character-confusion pairs in numeric positions (3..9)
        private val LETTER_TO_DIGIT = mapOf(
            'O' to '0',
            'o' to '0',
            'I' to '1',
            'i' to '1',
            'l' to '1',
            'L' to '1',
            'B' to '8',
            'S' to '5',
            's' to '5',
            'Z' to '2',
            'z' to '2',
            'G' to '6',
        )
    }
}
