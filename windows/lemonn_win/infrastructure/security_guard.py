# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Runtime integrity, trusted-URL, and anti-tamper guards for Lemonn Windows."""

from __future__ import annotations

import ctypes
import hashlib
import os
from pathlib import Path
from urllib.parse import urlparse


APP_AUTHOR = "Jyothi Raditya C"
APP_COPYRIGHT = "Copyright (c) 2026 Jyothi Raditya C. All rights reserved."
ALLOWED_UPDATE_HOSTS = frozenset({
    "github.com",
    "api.github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
})


def is_trusted_update_url(url: str) -> bool:
    """Allows HTTPS downloads only from official GitHub release domains."""
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    return parsed.scheme.lower() == "https" and host in ALLOWED_UPDATE_HOSTS


def verify_file_sha256(path: Path, expected_hex: str) -> bool:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest().lower() == expected_hex.strip().lower()


def is_debugger_present() -> bool:
    if os.name != "nt":
        return False
    try:
        return bool(ctypes.windll.kernel32.IsDebuggerPresent())
    except Exception:
        return False
