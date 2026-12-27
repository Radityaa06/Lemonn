# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Output validation guard — checks existence, non-empty size, images, PDFs, and archive safety."""

from __future__ import annotations

from pathlib import Path

from lemonn_win.engines.archive_engine import verify_archive_safety
from lemonn_win.engines.external_tools import ConverterError
from lemonn_win.models import FileCategory


def verify_output(path: Path) -> None:
    if not path.exists():
        raise ConverterError(f"Output file missing: {path.name}")
    if path.is_dir():
        return
    if path.stat().st_size <= 0:
        raise ConverterError(f"Output file is 0 bytes: {path.name}")

    cat = FileCategory.detect(path)
    if cat == FileCategory.IMAGE:
        try:
            from PIL import Image  # type: ignore

            with Image.open(path) as im:
                w, h = im.size
                if w <= 0 or h <= 0:
                    raise ConverterError(f"Invalid image dimensions: {path.name}")
        except ImportError:
            pass
    elif cat == FileCategory.PDF:
        try:
            from pypdf import PdfReader  # type: ignore

            reader = PdfReader(str(path))
            if len(reader.pages) == 0:
                raise ConverterError(f"Generated PDF has 0 pages: {path.name}")
        except ImportError:
            header = path.read_bytes()[:5]
            if header != b"%PDF-":
                raise ConverterError(f"Generated PDF header is invalid: {path.name}")
    elif cat == FileCategory.ARCHIVE:
        verify_archive_safety(path)
