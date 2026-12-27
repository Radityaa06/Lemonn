# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Archive compression/extraction (ZIP, TAR, TAR.GZ, TAR.BZ2, TAR.XZ) with Zip-Slip protection."""

from __future__ import annotations

from pathlib import Path
import tarfile
import zipfile

from lemonn_win.engines.external_tools import ConverterError


def _is_safe_member_name(name: str) -> bool:
    if not name:
        return True
    normalized = name.replace("\\", "/")
    if normalized.startswith("/"):
        return False
    # Reject Windows drive letter paths like C:/foo
    if len(normalized) >= 2 and normalized[1] == ":" and normalized[0].isalpha():
        return False
    parts = normalized.split("/")
    if ".." in parts:
        return False
    return True


def verify_archive_safety(archive_path: Path) -> None:
    lower = archive_path.name.lower()
    if lower.endswith(".zip"):
        with zipfile.ZipFile(archive_path, "r") as zf:
            for member in zf.namelist():
                if not _is_safe_member_name(member):
                    raise ConverterError(f"Blocked unsafe archive entry (path traversal): {member}")
    elif lower.endswith((".tar", ".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz")):
        with tarfile.open(archive_path, "r:*") as tf:
            for member in tf.getmembers():
                if not _is_safe_member_name(member.name):
                    raise ConverterError(f"Blocked unsafe archive entry (path traversal): {member.name}")


def compress(inputs: list[Path], output_path: Path, fmt: str) -> Path:
    if not inputs:
        raise ConverterError("No input files selected for archive.")
    lower = fmt.lower().lstrip(".")
    if lower == "zip":
        with zipfile.ZipFile(output_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            for src in inputs:
                if src.is_dir():
                    for child in src.rglob("*"):
                        if child.is_file():
                            arcname = str(Path(src.name) / child.relative_to(src))
                            zf.write(child, arcname=arcname)
                elif src.is_file():
                    zf.write(src, arcname=src.name)
        return output_path

    mode_map = {
        "tar": "w",
        "tar.gz": "w:gz",
        "tgz": "w:gz",
        "tar.bz2": "w:bz2",
        "tbz2": "w:bz2",
        "tar.xz": "w:xz",
        "txz": "w:xz",
    }
    if lower not in mode_map:
        raise ConverterError(f"Unsupported archive format: {fmt}")

    with tarfile.open(output_path, mode_map[lower]) as tf:
        for src in inputs:
            tf.add(src, arcname=src.name)
    return output_path


def extract(archive_path: Path, dest_dir: Path) -> Path:
    verify_archive_safety(archive_path)
    dest_dir.mkdir(parents=True, exist_ok=True)
    lower = archive_path.name.lower()
    if lower.endswith(".zip"):
        with zipfile.ZipFile(archive_path, "r") as zf:
            zf.extractall(dest_dir)
        return dest_dir
    if lower.endswith((".tar", ".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz")):
        with tarfile.open(archive_path, "r:*") as tf:
            try:
                tf.extractall(dest_dir, filter="data")
            except TypeError:
                tf.extractall(dest_dir)
        return dest_dir
    raise ConverterError(f"Unsupported archive type: {archive_path.name}")
