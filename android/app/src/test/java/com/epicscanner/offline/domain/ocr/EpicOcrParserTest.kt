package com.epicscanner.offline.domain.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpicOcrParserTest {

    @Test
    fun validator_acceptsStandard3LettersPlus7DigitsOnly() {
        assertTrue(EpicValidator.isValidFormat("XBL2873313"))
        assertTrue(EpicValidator.isValidFormat("tso1643865"))
        assertTrue(EpicValidator.isValidFormat(" UKY 7491921 "))
        assertFalse(EpicValidator.isValidFormat("BX876245875IN"))
        assertFalse(EpicValidator.isValidFormat("S24177G6N0602261201427"))
        assertFalse(EpicValidator.isValidFormat("XBL28733I3"))
        assertFalse(EpicValidator.isValidFormat("XB12873313"))
    }

    @Test
    fun parser_filtersDecoysFromRealEnvelopePhotoAndRequiresFrameStability() {
        val parser = EpicOcrParser()
        val roiBox = NormalizedRect(0.35f, 0.45f, 0.65f, 0.52f)
        val outsideBox = NormalizedRect(0.05f, 0.10f, 0.90f, 0.20f)

        val realCardLines = listOf(
            OcrLineInput("M2164258", box = outsideBox),
            OcrLineInput("Form Ref No. S24177G6N0602261201427 S24A177P0302", box = outsideBox),
            OcrLineInput("https://voters.eci.gov.in Helpline 1950", box = outsideBox),
            OcrLineInput("BX876245875IN", box = roiBox, elements = listOf(OcrElementInput("BX876245875IN", 0.96f, roiBox))),
            OcrLineInput("XBL2873313", box = roiBox, elements = listOf(OcrElementInput("XBL2873313", 0.95f, roiBox))),
            OcrLineInput("229126", box = outsideBox),
        )

        // Frame 1: holds steady before committing
        val first = parser.analyzeFrame(realCardLines, manualCapture = false)
        assertTrue(first is OcrFrameAnalysis.ScanningNoCandidate)

        // Frame 2: same high-confidence ROI read triggers confident match
        val second = parser.analyzeFrame(realCardLines, manualCapture = false)
        assertTrue(second is OcrFrameAnalysis.ConfidentMatch)
        val match = second as OcrFrameAnalysis.ConfidentMatch
        assertEquals("XBL2873313", match.epicNumber)
        assertEquals(0, match.candidate.correctionCount)
    }

    @Test
    fun parser_appliesControlledPositionalCorrectionsAndRoutesToVerify() {
        val parser = EpicOcrParser()
        val roiBox = NormalizedRect(0.3f, 0.48f, 0.7f, 0.54f)

        // Confused: pos 1 '8'->'B', pos 8 'I'->'1' (2 corrections total)
        val confusedLine = listOf(
            OcrLineInput(
                text = "X8L28733I3",
                box = roiBox,
                elements = listOf(OcrElementInput("X8L28733I3", 0.90f, roiBox)),
            ),
        )

        val analysis = parser.analyzeFrame(confusedLine, manualCapture = true)
        assertTrue(analysis is OcrFrameAnalysis.UncertainNeedsVerification)
        val verify = analysis as OcrFrameAnalysis.UncertainNeedsVerification
        assertEquals("XBL2873313", verify.primaryCandidate?.correctedEpic)
        assertEquals(2, verify.primaryCandidate?.correctionCount)
        assertTrue(verify.reason.contains("correction", ignoreCase = true))
    }

    @Test
    fun parser_handlesAllSpecifiedConfusionPairsInBothDirections() {
        val parser = EpicOcrParser()
        val roi = NormalizedRect(0.4f, 0.5f, 0.6f, 0.55f)

        // Digit-to-letter in prefix: '0'->O, '1'->I
        val prefixCorrected = parser.extractCandidates(
            listOf(OcrLineInput("01X1234567", box = roi)),
            guideRoi = roi,
        )
        assertEquals("OIX1234567", prefixCorrected.single().correctedEpic)

        // Letter-to-digit in numeric positions: B->8, S->5, Z->2, G->6 (exceeds 2 max -> rejected cleanly)
        val tooManyErrors = parser.extractCandidates(
            listOf(OcrLineInput("XBLBSZGO12", box = roi)),
            guideRoi = roi,
        )
        assertTrue(tooManyErrors.isEmpty())

        // Exactly 2 digit substitutions (Z->2, G->6) -> accepted as candidate for verification
        val twoDigitErrors = parser.extractCandidates(
            listOf(OcrLineInput("XBLZ873G13", box = roi)),
            guideRoi = roi,
        )
        assertEquals("XBL2873613", twoDigitErrors.single().correctedEpic)
    }

    @Test
    fun parser_multipleCandidatesTriggerVerificationNeverRandomPick() {
        val parser = EpicOcrParser()
        val roi = NormalizedRect(0.3f, 0.45f, 0.7f, 0.55f)
        val lines = listOf(
            OcrLineInput("XBL2873313", box = roi, elements = listOf(OcrElementInput("XBL2873313", 0.95f, roi))),
            OcrLineInput("TSO1643865", box = roi, elements = listOf(OcrElementInput("TSO1643865", 0.93f, roi))),
        )

        val result = parser.analyzeFrame(lines, manualCapture = false)
        assertTrue(result is OcrFrameAnalysis.UncertainNeedsVerification)
        val verify = result as OcrFrameAnalysis.UncertainNeedsVerification
        assertEquals(2, verify.alternativeCandidates.size)
        assertTrue(verify.reason.contains("Multiple", ignoreCase = true))
    }

    @Test
    fun parser_lowConfidenceOrNoCandidateNeverDeclaresNotFound() {
        val parser = EpicOcrParser()
        val roi = NormalizedRect(0.3f, 0.45f, 0.7f, 0.55f)

        val lowConf = parser.analyzeFrame(
            listOf(
                OcrLineInput("XBL2873313", box = roi, elements = listOf(OcrElementInput("XBL2873313", 0.41f, roi))),
            ),
            manualCapture = true,
        )
        assertTrue(lowConf is OcrFrameAnalysis.UncertainNeedsVerification)

        val emptyCapture = parser.analyzeFrame(
            listOf(OcrLineInput("blurry illegible 1234", box = roi)),
            manualCapture = true,
        )
        assertTrue(emptyCapture is OcrFrameAnalysis.UncertainNeedsVerification)
        assertNull((emptyCapture as OcrFrameAnalysis.UncertainNeedsVerification).primaryCandidate)
    }
}
