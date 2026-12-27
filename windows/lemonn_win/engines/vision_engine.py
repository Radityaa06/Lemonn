# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""On-device vision tools: Background removal (rembg), OCR (Tesseract / Windows Media OCR), QR reader."""

from __future__ import annotations

import os
from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError, tools
from lemonn_win.infrastructure.platform_win import run_windows_media_ocr


def remove_background(input_path: Path, output_path: Path) -> Path:
    try:
        from rembg import remove  # type: ignore
    except ImportError as exc:
        raise ConverterError(
            "Background removal needs the optional offline 'rembg' package. "
            "Install with: pip install rembg onnxruntime"
        ) from exc
    data = input_path.read_bytes()
    cutout = remove(data)
    output_path.write_bytes(cutout)
    return output_path


def extract_text(input_path: Path) -> str:
    # 1. Tesseract OCR if installed
    tess = tools.path("tesseract")
    if tess and input_path.suffix.lower() != ".pdf":
        stdout, _ = tools.run_process([tess, str(input_path), "stdout"])
        return stdout.strip()

    # 2. Built-in Windows 10/11 WinRT Windows.Media.Ocr (zero installs!)
    if os.name == "nt" and input_path.suffix.lower() != ".pdf":
        text = run_windows_media_ocr(input_path)
        if text:
            return text

    # 3. Embedded PDF text extraction fallback
    if input_path.suffix.lower() == ".pdf":
        from pypdf import PdfReader  # type: ignore
        reader = PdfReader(str(input_path))
        return "\n\n---\n\n".join((p.extract_text() or "").strip() for p in reader.pages)

    raise ConverterError(
        "OCR requires Tesseract on non-Windows systems (Windows 10/11 uses built-in Windows Media OCR automatically)."
    )


def decode_qr_codes(input_path: Path) -> list[str]:
    try:
        import cv2  # type: ignore
    except ImportError as exc:
        raise ConverterError(
            "QR reading requires opencv-python-headless. Install with: pip install opencv-python-headless"
        ) from exc
    img = cv2.imread(str(input_path))
    if img is None:
        raise ConverterError(f"Could not read image: {input_path.name}")
    detector = cv2.QRCodeDetector()
    ok, decoded, _, _ = detector.detectAndDecodeMulti(img)
    if ok and decoded:
        return [s for s in decoded if s]
    single, _, _ = detector.detectAndDecode(img)
    return [single] if single else []
