# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""External optional CLI tool discovery and safe subprocess runner (Windows-aware)."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
import os
import shutil
import subprocess
from typing import Optional

from lemonn_win.models import ConversionOptions, OutputDestination


class ConverterError(RuntimeError):
    """User-facing conversion failure."""


@dataclass(frozen=True)
class OptionalToolStatus:
    id: str
    name: str
    executable_path: Optional[str]
    winget_id: str
    unlocks: str

    @property
    def is_installed(self) -> bool:
        return bool(self.executable_path)


def _candidate_dirs() -> list[Path]:
    dirs: list[Path] = []
    if os.name == "nt":
        for env in ("ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA", "APPDATA", "USERPROFILE"):
            val = os.environ.get(env)
            if not val:
                continue
            base = Path(val)
            dirs.extend([
                base / "ffmpeg" / "bin",
                base / "Tesseract-OCR",
                base / "LibreOffice" / "program",
                base / "Pandoc",
                base / "ExifTool",
                base / "Microsoft" / "WinGet" / "Links",
                base / "scoop" / "shims",
            ])
        dirs.append(Path(r"C:\ProgramData\chocolatey\bin"))
    else:
        dirs.extend([
            Path("/opt/homebrew/bin"),
            Path("/usr/local/bin"),
            Path("/usr/bin"),
            Path("/bin"),
        ])
    return dirs


class ExternalTools:
    """Cached executable finder so UI renders never block on filesystem scans."""

    def __init__(self) -> None:
        self._cache: dict[str, Optional[str]] = {}
        self.refresh()

    def refresh(self) -> None:
        names = {
            "ffmpeg": ["ffmpeg"],
            "cwebp": ["cwebp"],
            "dwebp": ["dwebp"],
            "exiftool": ["exiftool"],
            "pandoc": ["pandoc"],
            "soffice": ["soffice"],
            "tesseract": ["tesseract"],
        }
        new_cache: dict[str, Optional[str]] = {}
        for key, aliases in names.items():
            found: Optional[str] = None
            for alias in aliases:
                path = shutil.which(alias)
                if path:
                    found = path
                    break
            if not found and key == "ffmpeg":
                # Auto-detect bundled imageio-ffmpeg binary (zero user setup on Windows!)
                try:
                    import imageio_ffmpeg  # type: ignore

                    bundled = imageio_ffmpeg.get_ffmpeg_exe()
                    if bundled and Path(bundled).is_file():
                        found = str(bundled)
                except Exception:
                    pass
            if not found:
                exts = [".exe", ".bat", ".cmd"] if os.name == "nt" else [""]
                for directory in _candidate_dirs():
                    for alias in aliases:
                        for ext in exts:
                            candidate = directory / f"{alias}{ext}"
                            if candidate.is_file():
                                found = str(candidate)
                                break
                        if found:
                            break
                    if found:
                        break
            new_cache[key] = found
        self._cache = new_cache

    def path(self, key: str) -> Optional[str]:
        return self._cache.get(key)

    def statuses(self) -> list[OptionalToolStatus]:
        return [
            OptionalToolStatus("ffmpeg", "FFmpeg", self.path("ffmpeg"), "Gyan.FFmpeg", "MP4/720p/1080p/GIF/WebM/MKV & Audio"),
            OptionalToolStatus("tesseract", "Tesseract OCR", self.path("tesseract"), "UB-Mannheim.TesseractOCR", "OCR fallback alongside Windows Media OCR"),
            OptionalToolStatus("exiftool", "ExifTool", self.path("exiftool"), "OliverBetz.ExifTool", "Deep EXIF/XMP/IPTC inspection & stripping"),
            OptionalToolStatus("pandoc", "Pandoc", self.path("pandoc"), "JohnMacFarlane.Pandoc", "Advanced Markdown, EPUB, LaTeX & DOCX"),
            OptionalToolStatus("soffice", "LibreOffice", self.path("soffice"), "TheDocumentFoundation.LibreOffice", "PPTX, XLSX, ODP & ODS to PDF"),
            OptionalToolStatus("cwebp", "WebP Tools", self.path("cwebp"), "Google.Libwebp", "Fast CLI WebP encoding/decoding"),
        ]

    @staticmethod
    def run_process(args: list[str], cwd: Optional[Path] = None, timeout: int = 300) -> tuple[str, str]:
        kwargs: dict = {
            "capture_output": True,
            "text": True,
            "encoding": "utf-8",
            "errors": "replace",
            "timeout": timeout,
        }
        if cwd:
            kwargs["cwd"] = str(cwd)
        if os.name == "nt":
            kwargs["creationflags"] = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
        proc = subprocess.run(args, **kwargs)
        if proc.returncode != 0:
            msg = (proc.stderr or proc.stdout or "Unknown error").strip()
            raise ConverterError(f"{Path(args[0]).name} failed: {msg}")
        return proc.stdout, proc.stderr


tools = ExternalTools()


def resolve_output_dir(input_path: Path, options: ConversionOptions) -> Path:
    dest = options.output_destination
    if dest == OutputDestination.DOWNLOADS.value:
        dl = Path.home() / "Downloads"
        if dl.is_dir():
            return dl
    elif dest == OutputDestination.DESKTOP.value:
        dt = Path.home() / "Desktop"
        if dt.is_dir():
            return dt
    elif dest == OutputDestination.CUSTOM.value and options.custom_output_folder.strip():
        custom = Path(options.custom_output_folder.strip())
        if custom.is_dir():
            return custom
    return input_path.parent


def make_unique_output_path(
    base_name: str,
    suffix: str,
    extension: str,
    directory: Path,
    overwrite: bool = False,
) -> Path:
    clean_base = base_name or "output"
    ext = extension.lstrip(".")
    candidate = directory / f"{clean_base}{suffix}.{ext}"
    if overwrite or not candidate.exists():
        return candidate
    counter = 2
    while True:
        candidate = directory / f"{clean_base}{suffix}_{counter}.{ext}"
        if not candidate.exists():
            return candidate
        counter += 1
