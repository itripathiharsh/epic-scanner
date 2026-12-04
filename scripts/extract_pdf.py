"""
PDF Extraction Script for EPIC Scanner.

Extracts all voter EPIC table records across every page of the source PDF using
coordinate-aware PDFium word extraction, cross-checks EPIC sequences against
an independent pypdf parser, and writes the raw extracted CSV dataset and
per-page extraction metadata.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import time
from dataclasses import dataclass, asdict
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

import pypdf
import pypdfium2 as pdfium


EXPECTED_HEADER = (
    "Sr .No part number epic number name recived in tahsil post office recived date"
)

# Column horizontal boundaries in PDF points verified across all pages.
COLUMN_BOUNDS: List[Tuple[str, float, float]] = [
    ("sr", 50.0, 91.2),
    ("part", 91.2, 180.0),
    ("epic", 180.0, 260.0),
    ("name", 260.0, 355.0),
    ("tahsil", 355.0, 445.0),
    ("post_date", 445.0, 560.0),
]

EPIC_REGEX = re.compile(r"^[A-Z]{3}[0-9]{7}$")
ANY_EPIC_TOKEN_REGEX = re.compile(r"\b[A-Z]{2,4}[0-9]{6,8}\b")


@dataclass
class ExtractedRecord:
    id: int
    serial_number: str
    part_number: str
    epic_number: str
    epic_normalized: str
    name: str
    received_in_tahsil: str
    post_office_received_date: str
    source_page: int
    extraction_method: str
    extraction_status: str
    notes: str


@dataclass
class PageAudit:
    page_number: int
    char_count: int
    image_count: int
    header_valid: bool
    sr_count: int
    part_count: int
    epic_count: int
    pypdf_epic_count: int
    extracted_records: int
    unclassified_words: int
    pypdf_cross_check_match: bool
    extraction_method: str
    status: str
    errors: str


def sha256_file(path: Path) -> str:
    """Compute SHA-256 hex digest of a file."""
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def extract_words_from_textpage(
    textpage: pdfium.PdfTextPage,
) -> List[Tuple[str, Tuple[float, float, float, float]]]:
    """Reconstruct words and bounding boxes from PDFium character boxes."""
    char_count = textpage.count_chars()
    words: List[Tuple[str, Tuple[float, float, float, float]]] = []
    cur_chars: List[str] = []
    cur_box: List[float] | None = None
    prev_box: Tuple[float, float, float, float] | None = None

    for idx in range(char_count):
        ch = textpage.get_text_range(idx, 1)
        if ch in ("\r", "\n", " ", "\t", "\x00"):
            if cur_chars and cur_box is not None:
                words.append(("".join(cur_chars), tuple(cur_box)))  # type: ignore[arg-type]
                cur_chars = []
                cur_box = None
            prev_box = None
            continue

        box = textpage.get_charbox(idx)
        if prev_box is not None and cur_box is not None:
            gap_x = box[0] - prev_box[2]
            dy = abs(((box[1] + box[3]) / 2.0) - ((prev_box[1] + prev_box[3]) / 2.0))
            if gap_x > 4.0 or dy > 3.0:
                words.append(("".join(cur_chars), tuple(cur_box)))  # type: ignore[arg-type]
                cur_chars = []
                cur_box = None

        cur_chars.append(ch)
        if cur_box is None:
            cur_box = [box[0], box[1], box[2], box[3]]
        else:
            cur_box[0] = min(cur_box[0], box[0])
            cur_box[1] = min(cur_box[1], box[1])
            cur_box[2] = max(cur_box[2], box[2])
            cur_box[3] = max(cur_box[3], box[3])
        prev_box = box

    if cur_chars and cur_box is not None:
        words.append(("".join(cur_chars), tuple(cur_box)))  # type: ignore[arg-type]
    return words


def assign_column(box: Tuple[float, float, float, float]) -> str | None:
    """Map a word box midpoint to its logical table column."""
    xm = (box[0] + box[2]) / 2.0
    for col_name, x0, x1 in COLUMN_BOUNDS:
        if x0 <= xm < x1:
            return col_name
    return None


def y_mid(box: Tuple[float, float, float, float]) -> float:
    return (box[1] + box[3]) / 2.0


def parse_page_records(
    page_number: int,
    words: Sequence[Tuple[str, Tuple[float, float, float, float]]],
    next_record_id: int,
    pypdf_epics: Sequence[str],
    char_count: int,
    image_count: int,
) -> Tuple[List[ExtractedRecord], PageAudit]:
    """Parse one page's positioned words into table records and page audit metrics."""
    header_words = [w for w, b in words if b[1] >= 720.0]
    header_text = " ".join(header_words)
    header_valid = header_text == EXPECTED_HEADER

    body_words = [(w, b) for w, b in words if b[1] < 720.0]
    buckets: Dict[str, List[Tuple[str, Tuple[float, float, float, float]]]] = {
        col: [] for col, _, _ in COLUMN_BOUNDS
    }
    unclassified: List[Tuple[str, Tuple[float, float, float, float]]] = []

    for word, box in body_words:
        col = assign_column(box)
        if col is None:
            unclassified.append((word, box))
        else:
            buckets[col].append((word, box))

    # Row top boundaries come from EPIC and Part tokens (always top-aligned on row's first line).
    epics = sorted(buckets["epic"], key=lambda item: -item[1][3])
    parts = sorted(buckets["part"], key=lambda item: -item[1][3])
    srs = sorted(buckets["sr"], key=lambda item: -y_mid(item[1]))

    errors: List[str] = []
    if not header_valid:
        errors.append(f"Unexpected header: {header_text!r}")
    if unclassified:
        errors.append(f"{len(unclassified)} unclassified words outside column bounds")

    row_count = len(epics)
    if len(parts) != row_count or len(srs) != row_count:
        errors.append(
            f"Column anchor count mismatch (sr={len(srs)}, part={len(parts)}, epic={row_count})"
        )

    # Row vertical bands: each row spans from below row[i].top+2.0 down to row[i+1].top+2.0 (or 0.0)
    records: List[ExtractedRecord] = []
    cur_id = next_record_id
    for idx, (epic_word, epic_box) in enumerate(epics):
        y_upper = epic_box[3] + 2.5
        y_lower = epics[idx + 1][1][3] + 2.0 if idx + 1 < row_count else 0.0

        row_notes: List[str] = []
        row_sr_tokens = [
            (w, b) for w, b in srs if y_lower < y_mid(b) <= y_upper
        ]
        row_part_tokens = [
            (w, b) for w, b in parts if y_lower < y_mid(b) <= y_upper
        ]
        row_name_tokens = [
            (w, b)
            for w, b in buckets["name"]
            if y_lower < y_mid(b) <= y_upper
        ]
        row_tahsil_tokens = [
            (w, b)
            for w, b in buckets["tahsil"]
            if y_lower < y_mid(b) <= y_upper
        ]
        row_post_tokens = [
            (w, b)
            for w, b in buckets["post_date"]
            if y_lower < y_mid(b) <= y_upper
        ]

        # Sort multi-word tokens in reading order: top-to-bottom line (-round(y_mid/4)), then left-to-right (x0).
        row_name_tokens.sort(key=lambda item: (-round(y_mid(item[1]) / 4.0), item[1][0]))

        sr_val = " ".join(w for w, _ in row_sr_tokens).strip()
        part_val = " ".join(w for w, _ in row_part_tokens).strip()
        name_val = " ".join(w for w, _ in row_name_tokens).strip()
        tahsil_val = " ".join(w for w, _ in row_tahsil_tokens).strip()
        post_val = " ".join(w for w, _ in row_post_tokens).strip()

        if len(row_sr_tokens) != 1:
            row_notes.append(f"sr_token_count={len(row_sr_tokens)}")
        if len(row_part_tokens) != 1:
            row_notes.append(f"part_token_count={len(row_part_tokens)}")
        if not name_val:
            row_notes.append("missing_name")

        epic_raw = epic_word.strip()
        epic_norm = re.sub(r"\s+", "", epic_raw).upper()
        if not EPIC_REGEX.match(epic_norm):
            row_notes.append(f"non_standard_epic:{epic_raw}")

        status = "OK" if not row_notes else "NEEDS_REVIEW"
        records.append(
            ExtractedRecord(
                id=cur_id,
                serial_number=sr_val,
                part_number=part_val,
                epic_number=epic_raw,
                epic_normalized=epic_norm,
                name=name_val,
                received_in_tahsil=tahsil_val,
                post_office_received_date=post_val,
                source_page=page_number,
                extraction_method="pdf_text_coords",
                extraction_status=status,
                notes=";".join(row_notes),
            )
        )
        cur_id += 1

    extracted_epics = [r.epic_normalized for r in records]
    cross_match = extracted_epics == list(pypdf_epics)
    if not cross_match:
        errors.append(
            f"pypdf cross-check mismatch (pdfium={len(extracted_epics)}, pypdf={len(pypdf_epics)})"
        )

    page_status = "OK" if (not errors and all(r.extraction_status == "OK" for r in records)) else "WARNING"
    audit = PageAudit(
        page_number=page_number,
        char_count=char_count,
        image_count=image_count,
        header_valid=header_valid,
        sr_count=len(srs),
        part_count=len(parts),
        epic_count=row_count,
        pypdf_epic_count=len(pypdf_epics),
        extracted_records=len(records),
        unclassified_words=len(unclassified),
        pypdf_cross_check_match=cross_match,
        extraction_method="pdf_text_coords",
        status=page_status,
        errors="; ".join(errors),
    )
    return records, audit


def extract_pdf(
    pdf_path: Path,
    records_csv_path: Path,
    page_audit_csv_path: Path,
    meta_json_path: Path,
) -> Tuple[List[ExtractedRecord], List[PageAudit], dict]:
    """Extract all records from every page of pdf_path and persist artifacts."""
    t0 = time.time()
    doc = pdfium.PdfDocument(str(pdf_path))
    reader = pypdf.PdfReader(str(pdf_path))

    total_pages = len(doc)
    if len(reader.pages) != total_pages:
        raise RuntimeError(
            f"Page count mismatch: pdfium={total_pages}, pypdf={len(reader.pages)}"
        )

    all_records: List[ExtractedRecord] = []
    page_audits: List[PageAudit] = []
    next_id = 1

    for page_idx in range(total_pages):
        page_no = page_idx + 1
        page = doc[page_idx]
        textpage = page.get_textpage()
        char_count = textpage.count_chars()
        image_count = sum(
            1 for _ in page.get_objects(filter=[pdfium.raw.FPDF_PAGEOBJ_IMAGE])
        )
        if char_count < 50:
            textpage.close()
            page.close()
            raise RuntimeError(
                f"Page {page_no} has insufficient embedded text ({char_count} chars); OCR fallback required."
            )

        words = extract_words_from_textpage(textpage)
        textpage.close()
        page.close()

        pypdf_text = reader.pages[page_idx].extract_text() or ""
        pypdf_epics = [
            tok.upper()
            for tok in re.findall(r"\b[A-Za-z]{3}[0-9]{7}\b", pypdf_text)
        ]

        page_records, page_audit = parse_page_records(
            page_number=page_no,
            words=words,
            next_record_id=next_id,
            pypdf_epics=pypdf_epics,
            char_count=char_count,
            image_count=image_count,
        )
        all_records.extend(page_records)
        page_audits.append(page_audit)
        next_id += len(page_records)

    doc.close()
    elapsed = round(time.time() - t0, 3)

    records_csv_path.parent.mkdir(parents=True, exist_ok=True)
    page_audit_csv_path.parent.mkdir(parents=True, exist_ok=True)
    meta_json_path.parent.mkdir(parents=True, exist_ok=True)

    record_fields = list(ExtractedRecord.__dataclass_fields__.keys())
    with records_csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=record_fields)
        writer.writeheader()
        for rec in all_records:
            writer.writerow(asdict(rec))

    audit_fields = list(PageAudit.__dataclass_fields__.keys())
    with page_audit_csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=audit_fields)
        writer.writeheader()
        for pa in page_audits:
            writer.writerow(asdict(pa))

    meta = {
        "source_pdf_filename": pdf_path.name,
        "source_pdf_size_bytes": pdf_path.stat().st_size,
        "source_pdf_sha256": sha256_file(pdf_path),
        "total_pdf_pages": total_pages,
        "total_records_extracted": len(all_records),
        "pages_with_warnings": sum(1 for p in page_audits if p.status != "OK"),
        "pypdf_cross_check_passed_pages": sum(
            1 for p in page_audits if p.pypdf_cross_check_match
        ),
        "extraction_elapsed_seconds": elapsed,
        "extracted_at_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
    }
    meta_json_path.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    return all_records, page_audits, meta


def main() -> None:
    parser = argparse.ArgumentParser(description="Extract EPIC voter records from PDF.")
    parser.add_argument(
        "--pdf",
        type=Path,
        default=Path("data/source_pdf/epic_data_1.pdf"),
    )
    parser.add_argument(
        "--out-records",
        type=Path,
        default=Path("data/extracted/records.csv"),
    )
    parser.add_argument(
        "--out-page-audit",
        type=Path,
        default=Path("data/audit/page_extraction_audit.csv"),
    )
    parser.add_argument(
        "--out-meta",
        type=Path,
        default=Path("data/extracted/extraction_meta.json"),
    )
    args = parser.parse_args()
    _, _, meta = extract_pdf(
        args.pdf, args.out_records, args.out_page_audit, args.out_meta
    )
    print(json.dumps(meta, indent=2))


if __name__ == "__main__":
    main()
