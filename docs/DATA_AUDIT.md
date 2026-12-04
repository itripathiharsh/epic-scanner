# Data Extraction & Audit Report

## Source PDF Summary

| Metric | Verified Value |
| :--- | :--- |
| Source PDF Filename | `epic_data_1.pdf` |
| File Size | 2,340,489 bytes (~2.23 MB) |
| Source PDF SHA-256 | `774a843aaa21e164944dc2f712cd6efb96ce95daf47c690d271e66810414145a` |
| Total PDF Pages | 323 (all native vector text pages; 0 scanned image pages) |
| Total Records Extracted | 18,748 |
| Unique EPIC Identifiers | 18,744 |
| Valid EPIC Format (`^[A-Z]{3}[0-9]{7}$`) | 18,748 (100%) |
| Invalid EPIC Numbers | 0 |
| Serial Number Range | 1 – 18,748 |
| Missing Serial Numbers | 0 |
| Duplicate Serial Numbers | 0 |
| Out-of-Order Serial Numbers | 0 |
| Records Missing Core Fields (`Sr`, `Part`, `EPIC`, `Name`) | 0 |
| Records with `recived in tahsil` Populated | 241 (`"1"` on pages 301–305, Sr.No 17437–17677) |
| Records with `post office recived date` Populated | 0 (column empty across all 323 pages) |
| Records Requiring Manual Extraction Review | 0 |
| Independent `pypdf` Cross-Check Passed | 323 / 323 pages |

## Observed Table Structure & Edge Cases Handled

All 323 pages (`612.0 x 792.0` pt) share the exact repeated header row:
`Sr .No | part number | epic number | name | recived in tahsil | post office recived date`

Key structural findings addressed in [extract_pdf.py](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/scripts/extract_pdf.py):
1. **Vertically centered Serial Numbers on multi-line rows**: Whenever long voter names wrapped to two lines (e.g. `Sr.No 14` — `Shyam Prakash Dikshit`, `Sr.No 25` — `Ramesh Chandra Shukla`, `Sr.No 17419` — `ATUL KUMAR MISHRA`), PDF rendering vertically centered the `Sr .No` cell relative to the top-aligned `part number` and `epic number` cells. Using PDFium character bounding boxes and `part`/`epic` row top bands resolved every multi-line row cleanly with zero serial shifting.
2. **Multiple EPIC Prefix Families**: Although 99.98% of records begin with `XBL`, 4 valid records use distinct 3-letter prefixes:
   - `TSO1643865` — Serial `11630`, Part `241`, Page `201`
   - `UKY7491921` — Serial `12010`, Part `257`, Page `208`
   - `IXE2561850` — Serial `14473`, Part `301`, Page `250`
   - `YDG3557295` — Serial `18634`, Part `384`, Page `322`
   Therefore, validation enforces `^[A-Z]{3}[0-9]{7}$` rather than hardcoding `XBL`.

## Duplicate EPIC Identifiers Found in Source PDF

Four EPIC numbers appear twice each in `epic_data_1.pdf` (8 rows total). Every occurrence is preserved verbatim in both the extracted CSV and the Android SQLite database, and the app displays **all matching serial numbers** with an amber duplicate warning whenever scanned or searched:

| EPIC Number | Occurrences | Matching Serial Numbers | Part Numbers | PDF Pages | Name in Source PDF |
| :--- | :---: | :--- | :--- | :--- | :--- |
| `XBL2756815` | 2 | `3910`, `4359` | `74`, `78` | `68`, `76` | Khushnuma Ambar Shekh |
| `XBL2764587` | 2 | `1742`, `1789` | `30`, `31` | `31`, `31` | Anjali |
| `XBL2880953` | 2 | `9519`, `13440` | `187`, `282` | `165`, `232` | SHUBHAM KUMAR |
| `XBL2885523` | 2 | `13159`, `13651` | `279`, `285` | `227`, `236` | LALIT KUMAR |

## Generated Audit Files

- Extracted dataset: [records.csv](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/data/extracted/records.csv)
- Page & record validation CSV: [extraction_audit.csv](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/data/audit/extraction_audit.csv)
- Duplicate EPICs list: [duplicate_epics.csv](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/data/audit/duplicate_epics.csv)
- Flagged anomalies CSV: [record_anomalies.csv](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/data/audit/record_anomalies.csv)
- Summary JSON: [audit_summary.json](file:///D:/all%20farzi%20project/Govt%20app/EPICScanner/data/audit/audit_summary.json)
