# EPIC Scanner — Offline Android Voter EPIC Verification System

**Install Latest Release APK (`v1.2.3`):** Download [EPICScanner-1.2.3.apk](https://github.com/itripathiharsh/epic-scanner/releases/latest/download/EPICScanner-1.2.3.apk) (or visit the [Releases](https://github.com/itripathiharsh/epic-scanner/releases) page) and install on Android 8.0 (API 26)+.

**EPIC Scanner** is a production-quality, offline-first Android application built with Kotlin, Jetpack Compose, CameraX, PDFBox-Android, on-device Google ML Kit Text Recognition, and bundled + multi-region SQLite databases.

> **Privacy Note:** This repository contains source code, extraction/audit scripts, documentation, and anonymized index metadata (`epic_records.db` with `id`, `serial_number`, `part_number`, `epic_number`, `epic_normalized`, `source_page` only). Source PDFs, voter names, personal photos, and release keystores are excluded via `.gitignore`.

## Key Capabilities & Safety Guarantees

- **Offline-First Core + Mandatory HTTPS Auto-Update**: All camera scanning, bundled on-device ML Kit OCR inference, and SQLite lookups (`epic_records.db`) work completely offline. Internet & package-install permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `REQUEST_INSTALL_PACKAGES`) are used exclusively to check `epicscanner-update.json` on startup/resume, enforce a non-dismissible blocking popup when a newer update is detected (with persistent offline lock cache and SHA-256 download verification), and fall back cleanly to offline scanning when offline with no pending cached update.
- **QR / Barcode Ignored**: No QR/barcode decoding library is included. OCR inspects printed text only and explicitly rejects India Post tracking numbers (`BX...IN`), Form Reference IDs (`S24177G6N...`), pin codes, and URLs.
- **PDF Source-of-Truth**: All **18,748** voter EPIC records across **323 pages** of `epic_data_1.pdf` are preserved faithfully without altering source identifiers.
- **Controlled OCR Uncertainty & Confusion Handling**: Position-aware substitution rules (`O/0`, `I/1`, `B/8`, `S/5`, `Z/2`, `G/6` for letters vs digits) and ambiguous/multi-candidate detections route through the amber **VERIFY SCAN** screen (`"Please verify the detected EPIC number."`) instead of risking a false `NOT FOUND`.
- **Duplicate EPIC Transparency**: Exact indexed SQLite matching returns **all** matching serial numbers and highlights an amber duplicate warning when an identifier appears multiple times in the PDF (4 duplicate EPIC pairs identified in `epic_data_1.pdf`).
- **Privacy by Design**: Personal voter names are audited in CSV reports but omitted from the bundled APK SQLite table (`epic_records`), keeping mobile result screens strictly limited to verification status, Serial Number, EPIC ID, Part Number, and source PDF Page.

## Repository Structure

```text
EPICScanner/
├── android/                         # Complete Android Studio / Gradle project
│   ├── app/src/main/
│   │   ├── AndroidManifest.xml      # CAMERA + update check/install permissions (zero OCR/DB network calls)
│   │   ├── assets/databases/
│   │   │   └── epic_records.db      # Read-only indexed SQLite asset (18,748 rows)
│   │   └── java/com/epicscanner/offline/
│   │       ├── data/                # SQLite helper, SHA-256 integrity, repository
│   │       ├── domain/ocr/          # EPIC validator, positional OCR parser, ML Kit analyzer
│   │       └── ui/                  # Theme, ViewModel, all 8 Jetpack Compose screens
│   ├── app/src/test/                # JVM unit tests + Robolectric SQLite asset tests
│   └── app/src/androidTest/         # Instrumented UI + bundled ML Kit photo OCR tests
├── data/
│   ├── source_pdf/epic_data_1.pdf   # Authoritative source PDF (323 pages)
│   ├── extracted/records.csv        # Extracted CSV dataset (18,748 rows)
│   ├── audit/
│   │   ├── extraction_audit.csv     # Page-by-page extraction & cross-check CSV
│   │   ├── duplicate_epics.csv      # Duplicate EPIC rows with serials & pages
│   │   ├── record_anomalies.csv     # Combined anomalies CSV
│   │   └── audit_summary.json       # Full validation metrics JSON
│   └── database/
│       ├── epic_records.db          # Generated SQLite database
│       └── database_manifest.json   # SHA-256 digests and schema metadata
├── scripts/
│   ├── extract_pdf.py               # PDFium coordinate extractor + pypdf cross-check
│   ├── validate_records.py          # Continuity, format, and duplicate audit
│   └── build_database.py            # SQLite builder + integrity verification
├── tests/
│   ├── real_card_vikas.jpg          # Real uploaded rotated voter slip test image
│   ├── test_extraction.py           # Extraction & audit pytest suite
│   └── test_database.py             # SQLite index, duplicate & query pytest suite
└── docs/
    ├── ARCHITECTURE.md              # Architecture & offline/OCR design decisions
    ├── DATA_AUDIT.md                # Detailed PDF extraction audit findings
    └── QA_REPORT.md                 # End-to-end test results & build verification
```

## Build & Verification Commands (D-Drive Environment)

### 1. Re-run PDF Extraction, Audit, Database Build & Python Tests

```powershell
$env:PYTHONPATH = "D:\all farzi project\Govt app\EPICScanner\.pylibs"
& "D:\dev\Tools\Python\python.exe" scripts\extract_pdf.py
& "D:\dev\Tools\Python\python.exe" scripts\validate_records.py
& "D:\dev\Tools\Python\python.exe" scripts\build_database.py
& "D:\dev\Tools\Python\python.exe" -m pytest -v tests
```

### 2. Run Android Tests & Build Debug/Release APKs

```powershell
$env:JAVA_HOME = "D:\dev\jdk"
$env:ANDROID_HOME = "D:\dev\android-sdk"
$env:GRADLE_USER_HOME = "D:\dev\gradle-home"
Set-Location "D:\all farzi project\Govt app\EPICScanner\android"
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```
