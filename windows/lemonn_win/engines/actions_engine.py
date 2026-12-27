# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""File actions: SHA-256, Base64, duplicate, collision-safe move, Explorer reveal, Terminal, Recycle Bin."""

from __future__ import annotations

import base64
import hashlib
import shutil
from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError


MAX_BASE64_BYTES = 10 * 1024 * 1024
HASH_CHUNK_BYTES = 1024 * 1024


def compute_sha256_hex(path: Path) -> str:
    """Streams file in 1 MB chunks to keep RAM flat on multi-GB files."""
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(HASH_CHUNK_BYTES)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def encode_base64(path: Path) -> str:
    size = path.stat().st_size
    if size > MAX_BASE64_BYTES:
        raise ConverterError("File too large for clipboard Base64 (>10 MB).")
    return base64.b64encode(path.read_bytes()).decode("ascii")


def duplicate_files(paths: list[Path]) -> list[Path]:
    created: list[Path] = []
    for src in paths:
        stem = src.stem
        suffix = src.suffix
        candidate = src.parent / f"{stem} - Copy{suffix}"
        idx = 2
        while candidate.exists():
            candidate = src.parent / f"{stem} - Copy ({idx}){suffix}"
            idx += 1
        if src.is_dir():
            shutil.copytree(src, candidate)
        else:
            shutil.copy2(src, candidate)
        created.append(candidate)
    return created


def move_files_safe(paths: list[Path], dest_dir: Path) -> tuple[list[Path], list[str]]:
    """Collision-safe, self-descendant-safe move mirroring macOS FileActionsEngine."""
    resolved_dest = dest_dir.resolve()
    if not resolved_dest.is_dir():
        return [], [f"Destination folder does not exist: {dest_dir}"]

    moved: list[Path] = []
    failures: list[str] = []

    for src in paths:
        resolved_src = src.resolve()
        # Prevent moving a directory into itself or any of its descendants
        try:
            resolved_dest.relative_to(resolved_src)
            failures.append(f"Cannot move '{src.name}' into itself.")
            continue
        except ValueError:
            pass

        candidate = resolved_dest / src.name
        counter = 1
        while candidate.exists():
            candidate = resolved_dest / f"{src.stem} ({counter}){src.suffix}"
            counter += 1
        try:
            shutil.move(str(src), str(candidate))
            moved.append(candidate)
        except OSError as exc:
            failures.append(f"{src.name}: {exc}")
    return moved, failures
