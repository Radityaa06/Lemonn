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


def _require_pymupdf():
    try:
        import pymupdf  # type: ignore
        return pymupdf
    except ImportError:
        try:
            import fitz  # type: ignore
            return fitz
        except ImportError as exc:
            raise ConverterError("PDF image rendering requires PyMuPDF. Run: pip install -r requirements.txt") from exc


def convert_pdf(input_path: Path, output_path: Path, fmt: str) -> list[Path]:
    target = fmt.lower().lstrip(".")
    if target == "txt":
        PdfReader, _ = _require_pypdf()
        reader = PdfReader(str(input_path))
        text = "\n\n---\n\n".join((p.extract_text() or "").strip() for p in reader.pages)
        output_path.write_text(text, encoding="utf-8")
        return [output_path]

    if target in ("png", "jpg", "jpeg", "tiff", "bmp"):
        fitz = _require_pymupdf()
        doc = fitz.open(str(input_path))
        if doc.page_count == 0:
            doc.close()
            raise ConverterError("PDF has 0 pages.")
        outputs: list[Path] = []
        try:
            from PIL import Image  # type: ignore
            import io
            for idx, page in enumerate(doc):
                pix = page.get_pixmap(dpi=150, alpha=False)
                out = output_path if doc.page_count == 1 else output_path.with_name(f"{output_path.stem}_p{idx + 1}{output_path.suffix}")
                if target in ("jpg", "jpeg", "bmp", "tiff"):
                    img = Image.open(io.BytesIO(pix.tobytes("png"))).convert("RGB")
                    save_fmt = "JPEG" if target in ("jpg", "jpeg") else target.upper()
                    img.save(out, format=save_fmt)
                else:
                    pix.save(str(out))
                outputs.append(out)
        finally:
            doc.close()
        return outputs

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
    """Multi-strategy smallest-wins PDF compression (lossless PyMuPDF + JPEG raster pass + fixed pypdf)."""
    import shutil
    import tempfile

    orig_size = input_path.stat().st_size
    candidates: list[Path] = []

    with tempfile.TemporaryDirectory(prefix="lemonn_pdf_cmp_") as td:
        tmp_dir = Path(td)

        # 1. Preferred: PyMuPDF lossless structural/stream/image deflate (keeps selectable text!)
        try:
            fitz = _require_pymupdf()

            fitz_out = tmp_dir / "fitz_lossless.pdf"
            doc = fitz.open(str(input_path))
            doc.save(
                str(fitz_out),
                garbage=4,
                deflate=True,
                clean=True,
                deflate_images=True,
                deflate_fonts=True,
            )
            doc.close()
            if fitz_out.exists() and fitz_out.stat().st_size > 0:
                candidates.append(fitz_out)
        except Exception:
            pass

        # 2. If lossless pass didn't shrink significantly, re-encode pages as compact JPEG-in-PDF
        best_so_far = min((c.stat().st_size for c in candidates), default=orig_size)
        if best_so_far >= int(orig_size * 0.90):
            try:
                fitz = _require_pymupdf()
                from PIL import Image  # type: ignore
                import io

                src_doc = fitz.open(str(input_path))
                raster_doc = fitz.open()
                for page in src_doc:
                    rect = page.rect
                    pix = page.get_pixmap(dpi=110, alpha=False)
                    im = Image.open(io.BytesIO(pix.tobytes("png"))).convert("RGB")
                    buf = io.BytesIO()
                    im.save(buf, format="JPEG", quality=60, optimize=True)
                    new_page = raster_doc.new_page(width=rect.width, height=rect.height)
                    new_page.insert_image(rect, stream=buf.getvalue())
                src_doc.close()
                raster_out = tmp_dir / "fitz_raster.pdf"
                raster_doc.save(str(raster_out), garbage=4, deflate=True)
                raster_doc.close()
                if raster_out.exists() and raster_out.stat().st_size > 0:
                    candidates.append(raster_out)
            except Exception:
                pass

        # 3. Fixed pypdf fallback (add_page MUST precede compress_content_streams!)
        try:
            PdfReader, PdfWriter = _require_pypdf()
            reader = PdfReader(str(input_path))
            writer = PdfWriter()
            for page in reader.pages:
                writer.add_page(page)
            for out_page in writer.pages:
                out_page.compress_content_streams()
            writer.compress_identical_objects(remove_identicals=True, remove_orphans=True)
            pypdf_out = tmp_dir / "pypdf.pdf"
            with pypdf_out.open("wb") as fh:
                writer.write(fh)
            if pypdf_out.exists() and pypdf_out.stat().st_size > 0:
                candidates.append(pypdf_out)
        except Exception:
            pass

        # Pick smallest valid candidate that actually beats the original file size; never inflate.
        smaller = [c for c in candidates if c.stat().st_size < orig_size]
        if smaller:
            winner = min(smaller, key=lambda p: p.stat().st_size)
            shutil.copy2(winner, output_path)
        else:
            shutil.copy2(input_path, output_path)

    return output_path
