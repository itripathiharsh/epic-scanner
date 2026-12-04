"""
SQLite Database Builder for EPIC Scanner.

Builds an optimized, indexed, single-file read-only SQLite database from
validated CSV extraction output, embeds cryptographic row and source integrity
metadata, verifies SQLite integrity, and copies it into Android assets.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import shutil
import sqlite3
from pathlib import Path


DB_VERSION = 1


def compute_records_digest(records: list[dict]) -> str:
    """Compute a deterministic SHA-256 over all sorted database rows."""
    h = hashlib.sha256()
    for row in sorted(records, key=lambda r: int(r["id"])):
        line = (
            f"{int(row['id'])}|{int(row['serial_number'])}|{int(row['part_number'])}|"
            f"{row['epic_number']}|{row['epic_normalized']}|{int(row['source_page'])}\n"
        )
        h.update(line.encode("utf-8"))
    return h.hexdigest()


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def build_database(
    records_csv: Path,
    audit_summary_json: Path,
    extraction_meta_json: Path,
    out_db: Path,
    android_asset_db: Path | None,
    out_manifest: Path,
) -> dict:
    """Build SQLite database epic_records.db from validated extracted CSV."""
    with records_csv.open("r", encoding="utf-8", newline="") as f:
        records = list(csv.DictReader(f))

    if not records:
        raise ValueError(f"No records found in {records_csv}")

    summary = json.loads(audit_summary_json.read_text(encoding="utf-8"))
    meta = json.loads(extraction_meta_json.read_text(encoding="utf-8"))
    records_sha256 = compute_records_digest(records)

    out_db.parent.mkdir(parents=True, exist_ok=True)
    if out_db.exists():
        out_db.unlink()

    conn = sqlite3.connect(str(out_db))
    try:
        conn.execute("PRAGMA page_size = 4096;")
        conn.execute("PRAGMA journal_mode = DELETE;")
        conn.execute("PRAGMA synchronous = FULL;")

        conn.executescript(
            """
            CREATE TABLE epic_records (
                id INTEGER PRIMARY KEY NOT NULL,
                serial_number INTEGER NOT NULL,
                part_number INTEGER NOT NULL,
                epic_number TEXT NOT NULL,
                epic_normalized TEXT NOT NULL,
                source_page INTEGER NOT NULL
            );

            CREATE INDEX idx_epic_records_epic_normalized
                ON epic_records(epic_normalized);

            CREATE TABLE database_metadata (
                key TEXT PRIMARY KEY NOT NULL,
                value TEXT NOT NULL
            );
            """
        )

        rows_to_insert = [
            (
                int(r["id"]),
                int(r["serial_number"]),
                int(r["part_number"]),
                r["epic_number"],
                r["epic_normalized"],
                int(r["source_page"]),
            )
            for r in records
        ]

        conn.executemany(
            """
            INSERT INTO epic_records (
                id, serial_number, part_number, epic_number, epic_normalized, source_page
            ) VALUES (?, ?, ?, ?, ?, ?)
            """,
            rows_to_insert,
        )

        metadata_entries = [
            ("db_name", out_db.name),
            ("db_version", str(DB_VERSION)),
            ("total_records", str(len(rows_to_insert))),
            ("unique_epics", str(summary["unique_epic_identifiers"])),
            ("duplicate_epic_groups", str(summary["duplicate_epic_identifiers_count"])),
            ("source_pdf_filename", str(meta["source_pdf_filename"])),
            ("source_pdf_sha256", str(meta["source_pdf_sha256"])),
            ("extraction_date", str(meta["extracted_at_utc"])),
            ("records_sha256", records_sha256),
            ("integrity_status", "VERIFIED"),
        ]
        conn.executemany(
            "INSERT INTO database_metadata (key, value) VALUES (?, ?)",
            metadata_entries,
        )
        conn.commit()
        conn.execute("ANALYZE;")
        conn.execute("VACUUM;")
        integrity = conn.execute("PRAGMA integrity_check;").fetchone()
        if not integrity or integrity[0] != "ok":
            raise RuntimeError(f"SQLite integrity_check failed: {integrity}")
        conn.commit()
    finally:
        conn.close()

    if android_asset_db is not None:
        android_asset_db.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(out_db, android_asset_db)

    manifest = {
        "db_filename": out_db.name,
        "db_version": DB_VERSION,
        "db_size_bytes": out_db.stat().st_size,
        "db_file_sha256": sha256_file(out_db),
        "records_sha256": records_sha256,
        "total_records": len(records),
        "android_asset_path": str(android_asset_db) if android_asset_db else None,
        "android_asset_sha256": sha256_file(android_asset_db)
        if android_asset_db and android_asset_db.exists()
        else None,
    }
    out_manifest.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser(description="Build SQLite database for EPIC Scanner.")
    parser.add_argument("--records", type=Path, default=Path("data/extracted/records.csv"))
    parser.add_argument("--summary", type=Path, default=Path("data/audit/audit_summary.json"))
    parser.add_argument("--meta", type=Path, default=Path("data/extracted/extraction_meta.json"))
    parser.add_argument("--out-db", type=Path, default=Path("data/database/epic_records.db"))
    parser.add_argument(
        "--android-asset-db",
        type=Path,
        default=Path("android/app/src/main/assets/databases/epic_records.db"),
    )
    parser.add_argument(
        "--out-manifest",
        type=Path,
        default=Path("data/database/database_manifest.json"),
    )
    args = parser.parse_args()
    manifest = build_database(
        args.records,
        args.summary,
        args.meta,
        args.out_db,
        args.android_asset_db,
        args.out_manifest,
    )
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
