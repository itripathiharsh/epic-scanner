"""Automated tests verifying PDF extraction completeness and audit invariants."""

from __future__ import annotations

import csv
import json
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
RECORDS_CSV = ROOT / "data" / "extracted" / "records.csv"
AUDIT_CSV = ROOT / "data" / "audit" / "extraction_audit.csv"
DUP_CSV = ROOT / "data" / "audit" / "duplicate_epics.csv"
SUMMARY_JSON = ROOT / "data" / "audit" / "audit_summary.json"


def load_records() -> list[dict]:
    with RECORDS_CSV.open("r", encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def test_total_counts_and_audit_zero_errors():
    summary = json.loads(SUMMARY_JSON.read_text(encoding="utf-8"))
    assert summary["total_pdf_pages"] == 323
    assert summary["total_records_extracted"] == 18748
    assert summary["total_valid_epic_numbers"] == 18748
    assert summary["total_invalid_epic_numbers"] == 0
    assert summary["missing_serial_numbers_count"] == 0
    assert summary["duplicate_serial_numbers_count"] == 0
    assert summary["out_of_order_serial_numbers_count"] == 0
    assert summary["records_with_missing_core_fields_count"] == 0
    assert summary["pypdf_cross_check_passed_pages"] == 323
    assert summary["extraction_errors_by_page"] == {}

    with AUDIT_CSV.open("r", encoding="utf-8", newline="") as f:
        audit_rows = list(csv.DictReader(f))
    assert len(audit_rows) == 323
    assert all(r["header_valid"] == "True" for r in audit_rows)
    assert all(r["pypdf_cross_check_match"] == "True" for r in audit_rows)
    assert sum(int(r["extracted_records"]) for r in audit_rows) == 18748


def test_spot_check_known_and_wrapped_records():
    rows = load_records()
    by_sr = {int(r["serial_number"]): r for r in rows}

    assert by_sr[1]["epic_number"] == "XBL2794329"
    assert by_sr[1]["part_number"] == "1"
    assert by_sr[1]["name"] == "Janhvi Pandey"
    assert int(by_sr[1]["source_page"]) == 1

    # Wrapped multi-line names verified not to shift serial numbers
    assert by_sr[14]["epic_number"] == "XBL2794287"
    assert by_sr[14]["name"] == "Shyam Prakash Dikshit"
    assert by_sr[25]["epic_number"] == "XBL2794220"
    assert by_sr[25]["name"] == "Ramesh Chandra Shukla"
    assert by_sr[17419]["epic_number"] == "XBL2742617"
    assert by_sr[17419]["part_number"] == "358"
    assert by_sr[17419]["name"] == "ATUL KUMAR MISHRA"

    # Real photo card verification (media_1796374339788_42284fae.jpg)
    assert by_sr[14529]["epic_number"] == "XBL2873313"
    assert by_sr[14529]["part_number"] == "302"
    assert by_sr[14529]["name"] == "Vikas"
    assert int(by_sr[14529]["source_page"]) == 251

    # Non-XBL prefixes preserved faithfully
    assert by_sr[11630]["epic_number"] == "TSO1643865"
    assert by_sr[12010]["epic_number"] == "UKY7491921"
    assert by_sr[14473]["epic_number"] == "IXE2561850"
    assert by_sr[18634]["epic_number"] == "YDG3557295"

    # Tail record
    assert by_sr[18748]["epic_number"] == "XBL2904506"
    assert by_sr[18748]["part_number"] == "385"
    assert int(by_sr[18748]["source_page"]) == 323


def test_duplicate_epics_report_exact():
    with DUP_CSV.open("r", encoding="utf-8", newline="") as f:
        dup_rows = list(csv.DictReader(f))
    assert len(dup_rows) == 8
    by_epic: dict[str, list[int]] = {}
    for r in dup_rows:
        by_epic.setdefault(r["epic_normalized"], []).append(int(r["serial_number"]))
    assert by_epic == {
        "XBL2756815": [3910, 4359],
        "XBL2764587": [1742, 1789],
        "XBL2880953": [9519, 13440],
        "XBL2885523": [13159, 13651],
    }
