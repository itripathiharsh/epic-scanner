# EPIC Scanner — QA & Verification Report

## 1. Test Execution Summary (`v1.2.4`, `versionCode = 7`)

All automated verification suites were executed cleanly with zero failures and zero skipped assertions.

| Suite | Environment | Tests | Result | Notes |
| :--- | :--- | :---: | :---: | :--- |
| PDF Extraction & Audit (`pytest` — `tests/test_extraction.py`) | Python 3.14.10 (`pypdfium2` + `pypdf`) | 3 | **3 Passed** | Verified 323 pages, 18,748 records, `pypdf` cross-check across all pages, wrapped multi-line rows, non-`XBL` prefixes, and 4 duplicate EPIC pairs. |
| SQLite Schema & Lookup (`pytest` — `tests/test_database.py`) | Python `sqlite3` (`mode=ro`) | 4 | **4 Passed** | Verified schema, `idx_epic_records_epic_normalized` index plan usage, `PRAGMA integrity_check == ok`, zero personal names stored, duplicate EPIC multi-serial results, and exact non-fuzzy rejection. |
| JVM Unit & Robolectric Tests (`./gradlew.bat testDebugUnitTest`) | JDK 17 + Robolectric SDK 34 | 29 | **29 Passed** | `RobolectricEpicDatabaseTest` (5), `SheetWorkspaceDatabaseTest` (2 — including SQL `querySheetStats` Part #302 KPI counts & unmatched filtering), `RegionPdfParserTest` (2), `SheetCsvCodecTest` (2), `SheetPdfExporterTest` (3 — pagination, filenames, scoped KPI PDF header meta), `AppUpdateManagerTest` (4), `EpicOcrParserTest` (6), `MainViewModelTest` (5 — including live `displayStats` updates across Part filter & `Reset`). |
| Android Instrumented Tests (`./gradlew.bat connectedDebugAndroidTest`) | Android 14 (`EpicPhone_API34` emulator, Wi-Fi/Mobile Data OFF) | 6 | **6 Passed** | Verified permissions, offline DB, dynamic Part #302-scoped KPI tiles & tab counters updating away from overall `18,748` total and resetting back via `Reset`, multi-page A4 `SheetPdfExporter` + `PdfRenderer` page-count validation, zero-scroll `Scan Next`, `NOT FOUND` Unmatched Sheet, `ForceUpdateDialogUiTest`, and offline ML Kit OCR. |

## 2. Build Artifacts (`v1.2.4`)

| Artifact | Location | Size (bytes) | SHA-256 |
| :--- | :--- | :---: | :--- |
| Debug APK | `apk/EPICScanner-debug.apk` | 73,065,656 | — |
| Signed Release APK (R8 Minified) | `apk/EPICScanner-1.2.4.apk` & GitHub Release `v1.2.4` | 52,605,269 | `fc1141c1a54b0a114fb2bb39e7f7bfee74272c97572e273a6d1f409ea4f6d364` |
| Auto-Update Manifest | `epicscanner-update.json` | — | Served via `https://raw.githubusercontent.com/itripathiharsh/epic-scanner/main/epicscanner-update.json` |
| SQLite Asset Database | `android/app/src/main/assets/databases/epic_records.db` | 1,073,152 | `c401884b53e9d4e5bb75a3a477401c4c01ab364a253347795b9878634a405e89` |
