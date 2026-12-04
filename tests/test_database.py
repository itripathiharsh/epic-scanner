"""Automated tests verifying bundled SQLite database schema, index, integrity, and lookups."""

from __future__ import annotations

import json
import sqlite3
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
DATA_DB = ROOT / "data" / "database" / "epic_records.db"
ASSET_DB = ROOT / "android" / "app" / "src" / "main" / "assets" / "databases" / "epic_records.db"
MANIFEST_JSON = ROOT / "data" / "database" / "database_manifest.json"


def open_ro(db_path: Path) -> sqlite3.Connection:
    return sqlite3.connect(f"file:{db_path.as_posix()}?mode=ro", uri=True)


def test_database_files_match_and_pass_integrity():
    assert DATA_DB.exists()
    assert ASSET_DB.exists()
    manifest = json.loads(MANIFEST_JSON.read_text(encoding="utf-8"))
    assert manifest["total_records"] == 18748
    assert manifest["db_file_sha256"] == manifest["android_asset_sha256"]

    with open_ro(ASSET_DB) as conn:
        check = conn.execute("PRAGMA integrity_check").fetchone()
        assert check == ("ok",)
        cols = [row[1] for row in conn.execute("PRAGMA table_info(epic_records)").fetchall()]
        assert cols == [
            "id",
            "serial_number",
            "part_number",
            "epic_number",
            "epic_normalized",
            "source_page",
        ]
        # Personal name column must NOT be bundled into the app DB
        assert "name" not in cols

        total = conn.execute("SELECT COUNT(*) FROM epic_records").fetchone()[0]
        assert total == 18748


def test_index_is_used_for_lookup():
    with open_ro(ASSET_DB) as conn:
        plan = conn.execute(
            "EXPLAIN QUERY PLAN SELECT * FROM epic_records WHERE epic_normalized = ?",
            ("XBL2873313",),
        ).fetchall()
        plan_text = " ".join(str(r) for r in plan)
        assert "idx_epic_records_epic_normalized" in plan_text


def test_exact_match_single_and_duplicate_lookups():
    with open_ro(ASSET_DB) as conn:
        # Exact match for photo card XBL2873313
        rows = conn.execute(
            "SELECT serial_number, part_number, epic_number, source_page "
            "FROM epic_records WHERE epic_normalized = ? ORDER BY serial_number ASC",
            ("XBL2873313",),
        ).fetchall()
        assert rows == [(14529, 302, "XBL2873313", 251)]

        # Duplicate EPICs must return all matching serial numbers
        dup = conn.execute(
            "SELECT serial_number, part_number, source_page "
            "FROM epic_records WHERE epic_normalized = ? ORDER BY serial_number ASC",
            ("XBL2764587",),
        ).fetchall()
        assert dup == [(1742, 30, 31), (1789, 31, 31)]

        # Non-XBL prefix lookup
        non_xbl = conn.execute(
            "SELECT serial_number, part_number, epic_number, source_page "
            "FROM epic_records WHERE epic_normalized = ?",
            ("TSO1643865",),
        ).fetchall()
        assert non_xbl == [(11630, 241, "TSO1643865", 201)]

        # Non-existent valid EPIC must return empty list (no fuzzy matching)
        miss = conn.execute(
            "SELECT * FROM epic_records WHERE epic_normalized = ?",
            ("XBL0000000",),
        ).fetchall()
        assert miss == []

        # Near-match OCR typo must NOT match automatically
        near_miss = conn.execute(
            "SELECT * FROM epic_records WHERE epic_normalized = ?",
            ("XBL28733I3",),
        ).fetchall()
        assert near_miss == []


def test_metadata_table_complete():
    with open_ro(ASSET_DB) as conn:
        meta = dict(conn.execute("SELECT key, value FROM database_metadata").fetchall())
    assert meta["db_name"] == "epic_records.db"
    assert meta["db_version"] == "1"
    assert meta["total_records"] == "18748"
    assert meta["unique_epics"] == "18744"
    assert meta["duplicate_epic_groups"] == "4"
    assert meta["source_pdf_filename"] == "epic_data_1.pdf"
    assert meta["integrity_status"] == "VERIFIED"
    assert len(meta["records_sha256"]) == 64
