# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""PDF tools (to image/text, merge, split, rotate, reverse, compress) using pypdf / PyMuPDF."""

from __future__ import annotations

from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError


def _require_pypdf():
    try:
        from pypdf import PdfReader, PdfWriter  # type: ignore
        return PdfReader, PdfWriter
    except ImportError as exc:
        raise ConverterError("PDF operations require pypdf. Run: pip install -r requirements.txt") from exc


def convert_pdf(input_path: Path, output_path: Path, fmt: str) -> Path:
    target = fmt.lower().lstrip(".")
    if target == "txt":
        PdfReader, _ = _require_pypdf()
        reader = PdfReader(str(input_path))
        text = "\n\n---\n\n".join((p.extract_text() or "").strip() for p in reader.pages)
        output_path.write_text(text, encoding="utf-8")
        return output_path

    if target in ("png", "jpg", "jpeg", "tiff", "bmp"):
        try:
            import fitz  # type: ignore
        except ImportError as exc:
            raise ConverterError("Rendering PDF pages to images requires PyMuPDF. Run: pip install -r requirements.txt") from exc
        doc = fitz.open(str(input_path))
        if doc.page_count == 0:
            raise ConverterError("PDF has 0 pages.")
        pix = doc[0].get_pixmap(dpi=150)
        if target in ("jpg", "jpeg", "bmp", "tiff"):
            from PIL import Image  # type: ignore
            import io
            img = Image.open(io.BytesIO(pix.tobytes("png"))).convert("RGB")
            save_fmt = "JPEG" if target in ("jpg", "jpeg") else target.upper()
            img.save(output_path, format=save_fmt)
        else:
            pix.save(str(output_path))
        return output_path

    raise ConverterError(f"Unsupported PDF output format: {fmt}")


def merge_pdfs(input_paths: list[Path], output_path: Path) -> Path:
    PdfReader, PdfWriter = _require_pypdf()
    writer = PdfWriter()
    for p in input_paths:
        reader = PdfReader(str(p))
        for page in reader.pages:
            writer.add_page(page)
    with output_path.open("wb") as fh:
        writer.write(fh)
    return output_path


def split_pdf(input_path: Path, output_dir: Path) -> list[Path]:
    PdfReader, PdfWriter = _require_pypdf()
    output_dir.mkdir(parents=True, exist_ok=True)
    reader = PdfReader(str(input_path))
    outputs: list[Path] = []
    for i, page in enumerate(reader.pages, start=1):
        writer = PdfWriter()
        writer.add_page(page)
        out = output_dir / f"{input_path.stem}_page_{i}.pdf"
        with out.open("wb") as fh:
            writer.write(fh)
        outputs.append(out)
    return outputs


def rotate_pdf(input_path: Path, output_path: Path, degrees: int = 90) -> Path:
    PdfReader, PdfWriter = _require_pypdf()
    reader = PdfReader(str(input_path))
    writer = PdfWriter()
    for page in reader.pages:
        page.rotate(degrees)
        writer.add_page(page)
    with output_path.open("wb") as fh:
        writer.write(fh)
    return output_path


def reverse_pdf(input_path: Path, output_path: Path) -> Path:
    PdfReader, PdfWriter = _require_pypdf()
    reader = PdfReader(str(input_path))
    writer = PdfWriter()
    for page in reversed(list(reader.pages)):
        writer.add_page(page)
    with output_path.open("wb") as fh:
        writer.write(fh)
    return output_path


def compress_pdf(input_path: Path, output_path: Path) -> Path:
    PdfReader, PdfWriter = _require_pypdf()
    reader = PdfReader(str(input_path))
    writer = PdfWriter()
    for page in reader.pages:
        page.compress_content_streams()
        writer.add_page(page)
    with output_path.open("wb") as fh:
        writer.write(fh)
    return output_path
