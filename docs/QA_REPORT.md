# EPIC Scanner — QA & Verification Report

## 1. Test Execution Summary (`v1.2.2`, `versionCode = 5`)

All automated verification suites were executed cleanly with zero failures and zero skipped assertions.

| Suite | Environment | Tests | Result | Notes |
| :--- | :--- | :---: | :---: | :--- |
| PDF Extraction & Audit (`pytest` — `tests/test_extraction.py`) | Python 3.14.10 (`pypdfium2` + `pypdf`) | 3 | **3 Passed** | Verified 323 pages, 18,748 records, `pypdf` cross-check across all pages, wrapped multi-line rows, non-`XBL` prefixes, and 4 duplicate EPIC pairs. |
| SQLite Schema & Lookup (`pytest` — `tests/test_database.py`) | Python `sqlite3` (`mode=ro`) | 4 | **4 Passed** | Verified schema, `idx_epic_records_epic_normalized` index plan usage, `PRAGMA integrity_check == ok`, zero personal names stored, duplicate EPIC multi-serial results, and exact non-fuzzy rejection. |
| JVM Unit & Robolectric Tests (`./gradlew.bat testDebugUnitTest`) | JDK 17 + Robolectric SDK 34 | 25 | **25 Passed** | `RobolectricEpicDatabaseTest` (5), `SheetWorkspaceDatabaseTest` (2), `RegionPdfParserTest` (2), `SheetCsvCodecTest` (2), `AppUpdateManagerTest` (4 — including default public `epic-scanner` feed URL assertion, HTTPS/SHA-256 policy, cached force-lock offline, offline fallback), `EpicOcrParserTest` (6), `MainViewModelTest` (4). |
| Android Instrumented Tests (`./gradlew.bat connectedDebugAndroidTest`) | Android 14 (`EpicPhone_API34` emulator, Wi-Fi/Mobile Data OFF) | 5 | **5 Passed** | Verified permissions, offline DB, immediate zero-scroll `Scan Next` placement below `Mark Matched`/`Unmatched`, Part #302 picker + Matched/Green dashboard filter, `NOT FOUND` Unmatched Sheet, `ForceUpdateDialogUiTest` + `AllMatchedCelebrationDialog`, and offline ML Kit OCR. |

## 2. Build Artifacts (`v1.2.2`)

| Artifact | Location | Size (bytes) | SHA-256 |
| :--- | :--- | :---: | :--- |
| Debug APK | `apk/EPICScanner-debug.apk` | 73,032,888 | — |
| Signed Release APK (R8 Minified) | `apk/EPICScanner-1.2.2.apk` & GitHub Release `v1.2.2` | 52,588,881 | `2cd2ce35826a3144b0e46fce3df072f22830c5c77ea9a551e830eb31ff62bfd6` |
| Auto-Update Manifest | `epicscanner-update.json` | — | Served via `https://raw.githubusercontent.com/itripathiharsh/epic-scanner/main/epicscanner-update.json` |
| SQLite Asset Database | `android/app/src/main/assets/databases/epic_records.db` | 1,073,152 | `c401884b53e9d4e5bb75a3a477401c4c01ab364a253347795b9878634a405e89` |
