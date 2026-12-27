# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Metadata inspection and stripping (ExifTool when available, Pillow/stat fallback)."""

from __future__ import annotations

from datetime import datetime
from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError, tools


def inspect_metadata(path: Path) -> list[tuple[str, str]]:
    exiftool = tools.path("exiftool")
    if exiftool:
        out, _ = tools.run_process([exiftool, str(path)])
        entries: list[tuple[str, str]] = []
        for line in out.splitlines():
            if ":" in line:
                k, v = line.split(":", 1)
                entries.append((k.strip(), v.strip()))
        return entries

    stat = path.stat()
    return [
        ("File Name", path.name),
        ("Folder", str(path.parent)),
        ("Size", f"{stat.st_size:,} bytes"),
        ("Modified", datetime.fromtimestamp(stat.st_mtime).strftime("%Y-%m-%d %H:%M:%S")),
    ]


def strip_metadata(input_path: Path, output_path: Path) -> Path:
    exiftool = tools.path("exiftool")
    if exiftool:
        if input_path != output_path:
            output_path.write_bytes(input_path.read_bytes())
        tools.run_process([exiftool, "-all=", "-overwrite_original", str(output_path)])
        return output_path

    # Pillow clean re-save fallback for images
    try:
        from PIL import Image  # type: ignore
        with Image.open(input_path) as im:
            clean = Image.new(im.mode, im.size)
            clean.putdata(list(im.getdata()))
            clean.save(output_path)
        return output_path
    except Exception as exc:
        raise ConverterError(
            f"Metadata stripping for {input_path.suffix} needs ExifTool (winget install OliverBetz.ExifTool)."
        ) from exc
