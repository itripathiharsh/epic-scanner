# EPIC Scanner — System Architecture

## 1. End-to-End Architecture

```
Source PDF (epic_data_1.pdf, 323 pages, 18,748 rows)
   └─ scripts/extract_pdf.py (PDFium char-box parser + pypdf cross-check)
       └─ scripts/validate_records.py (continuity, duplicates, format audit)
           └─ scripts/build_database.py (read-only SQLite + SHA-256 metadata)
               └─ android/app/src/main/assets/databases/epic_records.db
                   └─ Android MVVM App (100% Offline, Zero INTERNET Permission)
```

## 2. Offline-First Design & Mandatory Auto-Update

- **Core Scanning 100% Offline**: All OCR inference (`com.google.mlkit:text-recognition:16.0.1`), CameraX preview/capture, manual lookups, and read-only SQLite queries (`epic_records.db`) work completely without network access.
- **Documented Permission Exception for Auto-Update**: `AndroidManifest.xml` declares `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`, and `REQUEST_INSTALL_PACKAGES` solely so `GitHubAppUpdateManager` can check `epicscanner-update.json` over HTTPS and install verified APK updates via `FileProvider`. Cleartext HTTP traffic remains disabled (`usesCleartextTraffic="false"`), and both update manifest and APK URLs enforce `https://` + optional SHA-256 verification.
- **Blocking Gate & Offline Cached Policy**:
  - When a remote manifest reports `latestVersionCode > BuildConfig.VERSION_CODE` (`forceUpdate: true` or `current < minRequiredVersionCode`), `MainViewModel` locks all navigation behind a non-dismissible `ForceUpdateDialog` (`dismissOnBackPress = false`, `dismissOnClickOutside = false`) and persists the update state locally so turning off Wi-Fi cannot bypass it.
  - Once installed (`currentVersionCode >= cachedLatestVersionCode`), startup clears the lock automatically. If the device has no internet connection and no mandatory update is cached locally, the check gracefully yields `OfflineSkipped` so offline EPIC verification continues uninterrupted.
- **Zero QR/Barcode Decoding**: No barcode/QR library is included. `EpicOcrParser` operates purely on optical text lines and explicitly rejects Postal barcodes (`^[A-Z]{2}[0-9]{9}[A-Z]{2}$`, e.g. `BX876245875IN`), Form Reference IDs (`S24177G6N...`), and URLs.
- **Minimal Personal Data Exposure**: While the audit pipeline validates `name` in CSV reports, the mobile APK database `epic_records` stores only `id`, `serial_number`, `part_number`, `epic_number`, `epic_normalized`, and `source_page`.

## 3. Android Application Layers (MVVM)

- **Data Layer (`com.epicscanner.offline.data`)**:
  - `EpicDatabaseHelper`: Atomically copies `assets/databases/epic_records.db` to `noBackupFilesDir` (verified via asset SHA-256 marker), opens strictly in `SQLiteDatabase.OPEN_READONLY`, uses parameterized queries on indexed `epic_normalized`, and computes live row-level SHA-256 + `PRAGMA quick_check` for runtime integrity reporting.
  - `SqliteEpicRepository`: Coroutine `Dispatchers.IO` wrapper exposing `warmup()`, `getDatabaseMetadata()`, and `lookupExact()`. Exact matching only; never uses fuzzy database matching.
- **Domain OCR Layer (`com.epicscanner.offline.domain.ocr`)**:
  - `EpicValidator`: Strict `^[A-Z]{3}[0-9]{7}$` format validator and canonical normalizer (`trim().uppercase()`).
  - `EpicOcrParser`: Pure Kotlin post-processor prioritizing the centered scanning guide ROI, filtering postal/envelope noise, performing position-aware character confusion mapping (`O/0`, `I/1`, `B/8`, `S/5`, `Z/2`, `G/6` for positions `0..2` vs `3..9`), tracking frame-to-frame stability for automatic live scans, and routing ambiguous/multi-candidate/corrected/low-confidence reads to the amber `VERIFY SCAN` screen.
  - `CameraOcrAnalyzer`: CameraX `ImageAnalysis.Analyzer` + manual bitmap capture with automatic `0° / 90° / 270° / 180°` fallback on the cropped guide ROI to support rotated Voter ID cards and folded speed-post slips.
- **UI Layer (`com.epicscanner.offline.ui`)**:
  - `MainViewModel` + Compose Material 3 (`EpicScannerTheme`) driving all 8 screens (`HomeScreen`, `ScannerScreen`, `ProcessingScreen`, `FoundScreen` [Green], `NotFoundScreen` [Red], `VerifyScanScreen` [Amber], `ManualSearchScreen`, `SettingsScreen`).
  - Lightweight manual DI via `AppContainer` in `EpicScannerApp` + `MainViewModel.Factory` (selected over Hilt to minimize build overhead while preserving clean constructor-injected testability).
