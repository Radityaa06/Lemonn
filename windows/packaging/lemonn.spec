# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# -*- mode: python ; coding: utf-8 -*-
from pathlib import Path
from PyInstaller.utils.hooks import collect_all

ROOT = Path(SPECPATH).resolve().parent
ICON = ROOT / "assets" / "AppIcon.ico"
VERSION_FILE = ROOT / "packaging" / "version_info.txt"

extra_datas = [(str(ICON), "assets")] if ICON.exists() else []
extra_binaries = []
extra_hidden = [
    "PySide6.QtCore",
    "PySide6.QtGui",
    "PySide6.QtWidgets",
    "PIL",
    "PIL.Image",
    "PIL.ImageDraw",
    "PIL.ImageOps",
    "PIL.ImageFont",
    "pypdf",
    "pymupdf",
    "fitz",
    "send2trash",
    "docx",
]

# Safely collect dynamic native binaries/data for optional packages present on this build arch
for pkg in ("pymupdf", "pypdf", "docx", "imageio_ffmpeg", "pillow_heif", "cv2"):
    try:
        datas, binaries, hidden = collect_all(pkg)
        extra_datas += datas
        extra_binaries += binaries
        extra_hidden += hidden
    except Exception:
        pass

a = Analysis(
    [str(ROOT / "lemonn_win" / "main.py")],
    pathex=[str(ROOT)],
    binaries=extra_binaries,
    datas=extra_datas,
    hiddenimports=list(dict.fromkeys(extra_hidden)),
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=["tkinter", "unittest", "pytest"],
    noarchive=False,
    optimize=0,  # Keep docstrings/metadata intact so pypdf/pymupdf/PIL/docx never crash when frozen!
)

pyz = PYZ(a.pure, a.zipped_data)

exe = EXE(
    pyz,
    a.scripts,
    a.binaries,
    a.datas,
    [],
    name="Lemonn",
    debug=False,
    bootloader_ignore_signals=False,
    strip=False,
    upx=False,  # UPX can break Qt6/PyMuPDF/FFmpeg DLLs and trigger antivirus false positives
    console=False,
    disable_windowed_traceback=False,
    argv_emulation=False,
    icon=str(ICON) if ICON.exists() else None,
    version=str(VERSION_FILE) if VERSION_FILE.exists() else None,
)
