"""
Data Validation and Audit Script for EPIC Scanner.

Audits extracted voter records from CSV, identifies duplicate EPIC numbers,
missing or duplicate serial numbers, invalid EPIC formats, missing core
fields, and page-level extraction errors, and exports CSV/JSON audit files.
"""

from __future__ import annotations

import argparse
import csv
import json
import re
from collections import Counter, defaultdict
from pathlib import Path
from typing import Dict, List


EPIC_STRICT_RE = re.compile(r"^[A-Z]{3}[0-9]{7}$")


def find_missing_integers(present: set[int], expected_min: int, expected_max: int) -> List[int]:
    """Return sorted missing integers within [expected_min, expected_max]."""
    return [n for n in range(expected_min, expected_max + 1) if n not in present]


def validate_records(
    records_csv: Path,
    page_audit_csv: Path,
    extraction_meta_json: Path,
    out_audit_csv: Path,
    out_duplicates_csv: Path,
    out_anomalies_csv: Path,
    out_summary_json: Path,
) -> dict:
    """Validate all extracted records and generate audit artifacts."""
    with records_csv.open("r", encoding="utf-8", newline="") as f:
        records = list(csv.DictReader(f))

    with page_audit_csv.open("r", encoding="utf-8", newline="") as f:
        page_audits = list(csv.DictReader(f))

    meta = json.loads(extraction_meta_json.read_text(encoding="utf-8"))

    valid_epics = 0
    invalid_epic_rows: List[dict] = []
    missing_core_field_rows: List[dict] = []
    manual_verification_rows: List[dict] = []
    epic_groups: Dict[str, List[dict]] = defaultdict(list)
    serial_groups: Dict[int, List[dict]] = defaultdict(list)
    out_of_order_serials: List[dict] = []
    non_integer_parts: List[dict] = []
    prefix_counts: Counter[str] = Counter()

    prev_serial = 0
    tahsil_non_empty = 0
    post_date_non_empty = 0

    for row in records:
        epic_raw = row["epic_number"]
        epic_norm = row["epic_normalized"]
        serial_str = row["serial_number"].strip()
        part_str = row["part_number"].strip()
        name_str = row["name"].strip()

        if row["received_in_tahsil"].strip():
            tahsil_non_empty += 1
        if row["post_office_received_date"].strip():
            post_date_non_empty += 1

        epic_groups[epic_norm].append(row)
        if len(epic_norm) >= 3:
            prefix_counts[epic_norm[:3]] += 1

        row_issues: List[str] = []
        if EPIC_STRICT_RE.match(epic_raw):
            valid_epics += 1
        else:
            invalid_epic_rows.append(row)
            row_issues.append("INVALID_EPIC_FORMAT")

        if not serial_str or not part_str or not epic_raw or not name_str:
            missing_core_field_rows.append(row)
            row_issues.append("MISSING_CORE_FIELD")

        try:
            serial_int = int(serial_str)
            serial_groups[serial_int].append(row)
            if serial_int <= prev_serial:
                out_of_order_serials.append(row)
                row_issues.append("OUT_OF_ORDER_SERIAL")
            prev_serial = serial_int
        except ValueError:
            row_issues.append("NON_INTEGER_SERIAL")

        if not part_str.isdigit():
            non_integer_parts.append(row)
            row_issues.append("NON_INTEGER_PART")

        if row["extraction_status"] != "OK" or row["notes"]:
            row_issues.append(f"EXTRACTION_NOTE:{row['notes']}")

        if row_issues:
            manual_verification_rows.append(
                {
                    "id": row["id"],
                    "serial_number": row["serial_number"],
                    "part_number": row["part_number"],
                    "epic_number": row["epic_number"],
                    "source_page": row["source_page"],
                    "issues": ";".join(row_issues),
                }
            )

    # Serial continuity checks
    if serial_groups:
        min_sr = min(serial_groups.keys())
        max_sr = max(serial_groups.keys())
        missing_serials = find_missing_integers(set(serial_groups.keys()), 1, max_sr)
    else:
        min_sr = 0
        max_sr = 0
        missing_serials = []

    duplicate_serials = {
        sr: rows for sr, rows in serial_groups.items() if len(rows) > 1
    }

    duplicate_epics = {
        epic: rows for epic, rows in epic_groups.items() if len(rows) > 1
    }

    # Build duplicate_epics.csv
    out_duplicates_csv.parent.mkdir(parents=True, exist_ok=True)
    dup_rows_flat: List[dict] = []
    for epic, rows in sorted(duplicate_epics.items()):
        all_serials = "|".join(r["serial_number"] for r in rows)
        all_pages = "|".join(r["source_page"] for r in rows)
        for occ_idx, r in enumerate(rows, start=1):
            dup_rows_flat.append(
                {
                    "epic_normalized": epic,
                    "epic_number": r["epic_number"],
                    "occurrence_index": occ_idx,
                    "total_occurrences": len(rows),
                    "serial_number": r["serial_number"],
                    "part_number": r["part_number"],
                    "name": r["name"],
                    "source_page": r["source_page"],
                    "all_matching_serials": all_serials,
                    "all_matching_pages": all_pages,
                }
            )

    dup_fields = [
        "epic_normalized",
        "epic_number",
        "occurrence_index",
        "total_occurrences",
        "serial_number",
        "part_number",
        "name",
        "source_page",
        "all_matching_serials",
        "all_matching_pages",
    ]
    with out_duplicates_csv.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=dup_fields)
        writer.writeheader()
        writer.writerows(dup_rows_flat)

    # Map duplicate epics by page for unified page-level extraction_audit.csv
    dups_per_page: Counter[int] = Counter()
    invalid_per_page: Counter[int] = Counter()
    missing_fields_per_page: Counter[int] = Counter()
    for rows in duplicate_epics.values():
        for r in rows:
            dups_per_page[int(r["source_page"])] += 1
    for r in invalid_epic_rows:
        invalid_per_page[int(r["source_page"])] += 1
    for r in missing_core_field_rows:
        missing_fields_per_page[int(r["source_page"])] += 1

    # Write combined page + validation audit CSV to data/audit/extraction_audit.csv
    audit_fields = [
        "page_number",
        "extraction_method",
        "header_valid",
        "extracted_records",
        "valid_epics_on_page",
        "invalid_epics_on_page",
        "duplicate_epic_rows_on_page",
        "missing_core_fields_on_page",
        "pypdf_cross_check_match",
        "status",
        "errors",
    ]
    with out_audit_csv.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=audit_fields)
        writer.writeheader()
        for pa in page_audits:
            pno = int(pa["page_number"])
            ext_count = int(pa["extracted_records"])
            inv_count = invalid_per_page[pno]
            writer.writerow(
                {
                    "page_number": pno,
                    "extraction_method": pa["extraction_method"],
                    "header_valid": pa["header_valid"],
                    "extracted_records": ext_count,
                    "valid_epics_on_page": ext_count - inv_count,
                    "invalid_epics_on_page": inv_count,
                    "duplicate_epic_rows_on_page": dups_per_page[pno],
                    "missing_core_fields_on_page": missing_fields_per_page[pno],
                    "pypdf_cross_check_match": pa["pypdf_cross_check_match"],
                    "status": pa["status"],
                    "errors": pa["errors"],
                }
            )

    # Write anomalies CSV (including duplicates flagged separately + any manual verification rows)
    anom_fields = [
        "anomaly_type",
        "epic_number",
        "serial_number",
        "part_number",
        "source_page",
        "details",
    ]
    with out_anomalies_csv.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=anom_fields)
        writer.writeheader()
        for item in manual_verification_rows:
            writer.writerow(
                {
                    "anomaly_type": "MANUAL_VERIFICATION",
                    "epic_number": item["epic_number"],
                    "serial_number": item["serial_number"],
                    "part_number": item["part_number"],
                    "source_page": item["source_page"],
                    "details": item["issues"],
                }
            )
        for item in dup_rows_flat:
            writer.writerow(
                {
                    "anomaly_type": "DUPLICATE_EPIC",
                    "epic_number": item["epic_number"],
                    "serial_number": item["serial_number"],
                    "part_number": item["part_number"],
                    "source_page": item["source_page"],
                    "details": f"Appears {item['total_occurrences']} times; matching serials={item['all_matching_serials']}",
                }
            )

    errors_by_page = {
        int(pa["page_number"]): pa["errors"]
        for pa in page_audits
        if pa["errors"].strip() or pa["status"] != "OK"
    }

    summary = {
        "source_pdf_filename": meta["source_pdf_filename"],
        "source_pdf_sha256": meta["source_pdf_sha256"],
        "total_pdf_pages": int(meta["total_pdf_pages"]),
        "total_records_extracted": len(records),
        "unique_epic_identifiers": len(epic_groups),
        "total_valid_epic_numbers": valid_epics,
        "total_invalid_epic_numbers": len(invalid_epic_rows),
        "duplicate_epic_identifiers_count": len(duplicate_epics),
        "duplicate_epic_total_rows": sum(len(v) for v in duplicate_epics.values()),
        "serial_number_min": min_sr,
        "serial_number_max": max_sr,
        "missing_serial_numbers_count": len(missing_serials),
        "missing_serial_numbers": missing_serials,
        "duplicate_serial_numbers_count": len(duplicate_serials),
        "out_of_order_serial_numbers_count": len(out_of_order_serials),
        "non_integer_part_numbers_count": len(non_integer_parts),
        "records_with_missing_core_fields_count": len(missing_core_field_rows),
        "records_with_received_in_tahsil": tahsil_non_empty,
        "records_with_post_office_received_date": post_date_non_empty,
        "records_requiring_manual_verification_count": len(manual_verification_rows),
        "extraction_errors_by_page": errors_by_page,
        "pypdf_cross_check_passed_pages": int(meta["pypdf_cross_check_passed_pages"]),
        "epic_prefix_distribution": dict(prefix_counts.most_common()),
        "duplicate_epics_summary": [
            {
                "epic_number": epic,
                "occurrences": len(rows),
                "serial_numbers": [int(r["serial_number"]) for r in rows],
                "part_numbers": [r["part_number"] for r in rows],
                "source_pages": [int(r["source_page"]) for r in rows],
            }
            for epic, rows in sorted(duplicate_epics.items())
        ],
    }
    out_summary_json.write_text(json.dumps(summary, indent=2), encoding="utf-8")
    return summary


def main() -> None:
    parser = argparse.ArgumentParser(description="Validate extracted EPIC voter records.")
    parser.add_argument("--records", type=Path, default=Path("data/extracted/records.csv"))
    parser.add_argument("--page-audit", type=Path, default=Path("data/audit/page_extraction_audit.csv"))
    parser.add_argument("--meta", type=Path, default=Path("data/extracted/extraction_meta.json"))
    parser.add_argument("--out-audit", type=Path, default=Path("data/audit/extraction_audit.csv"))
    parser.add_argument("--out-duplicates", type=Path, default=Path("data/audit/duplicate_epics.csv"))
    parser.add_argument("--out-anomalies", type=Path, default=Path("data/audit/record_anomalies.csv"))
    parser.add_argument("--out-summary", type=Path, default=Path("data/audit/audit_summary.json"))
    args = parser.parse_args()

    summary = validate_records(
        args.records,
        args.page_audit,
        args.meta,
        args.out_audit,
        args.out_duplicates,
        args.out_anomalies,
        args.out_summary,
    )
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
