# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Zero-cost GitHub Releases auto-updater for Windows 10 & 11 (x64 & ARM64)."""

from __future__ import annotations

from dataclasses import dataclass
import json
import os
from pathlib import Path
import platform
import re
import subprocess
import sys
import tempfile
from typing import Optional
import urllib.request

from lemonn_win import __version__
from lemonn_win.infrastructure.security_guard import is_trusted_update_url

REPO_SLUG = "Radityaa06/Lemonn"
LATEST_API_URL = f"https://api.github.com/repos/{REPO_SLUG}/releases/latest"


@dataclass(frozen=True)
class AvailableRelease:
    tag_name: str
    version: str
    notes: str
    html_url: str
    download_url: Optional[str]
    asset_name: Optional[str]


def is_version_newer(candidate: str, current: str) -> bool:
    """Compares semantic versions like 'v2.1.0' > '2.0.0'."""
    def parse(raw: str) -> list[int]:
        clean = re.sub(r"^[vV]", "", raw.strip()).split("-")[0]
        parts = []
        for token in clean.split("."):
            try:
                parts.append(int(token))
            except ValueError:
                parts.append(0)
        return parts or [0]

    a = parse(candidate)
    b = parse(current)
    n = max(len(a), len(b))
    for i in range(n):
        av = a[i] if i < len(a) else 0
        bv = b[i] if i < len(b) else 0
        if av != bv:
            return av > bv
    return False


def _detect_windows_arch() -> str:
    machine = (platform.machine() or "").lower()
    if "arm64" in machine or "aarch64" in machine:
        return "arm64"
    return "x64"


def check_for_updates(current_version: str = __version__, timeout: float = 12.0) -> Optional[AvailableRelease]:
    """Queries GitHub latest release API. Returns AvailableRelease if newer, else None."""
    req = urllib.request.Request(
        LATEST_API_URL,
        headers={
            "User-Agent": f"Lemonn/{current_version}",
            "Accept": "application/vnd.github+json",
        },
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        if resp.status != 200:
            return None
        data = json.loads(resp.read().decode("utf-8"))

    tag = str(data.get("tag_name", "")).strip()
    remote_ver = re.sub(r"^[vV]", "", tag)
    if not tag or not is_version_newer(remote_ver, current_version):
        return None

    arch = _detect_windows_arch()
    assets = data.get("assets", []) or []
    preferred_names = [
        f"LemonnSetup-{arch}.exe",
        f"Lemonn-{arch}.exe",
    ]
    chosen = None
    for pname in preferred_names:
        for asset in assets:
            if asset.get("name") == pname:
                chosen = asset
                break
        if chosen:
            break

    return AvailableRelease(
        tag_name=tag,
        version=remote_ver,
        notes=str(data.get("body", "") or ""),
        html_url=str(data.get("html_url", f"https://github.com/{REPO_SLUG}/releases/latest")),
        download_url=chosen.get("browser_download_url") if chosen else None,
        asset_name=chosen.get("name") if chosen else None,
    )


def install_local_package(local_path: Path, silent: bool = True) -> None:
    """Installs a downloaded/USB LemonnSetup-<arch>.exe or portable EXE in place without internet."""
    if not local_path.is_file():
        raise RuntimeError(f"Update file not found: {local_path}")
    if os.name != "nt":
        return

    if local_path.name.lower().startswith("lemonnsetup-"):
        args = [str(local_path)]
        if silent:
            args += ["/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/CLOSEAPPLICATIONS", "/RESTARTAPPLICATIONS"]
        subprocess.Popen(args, close_fds=True)
        os._exit(0)

    current_exe = Path(sys.executable) if getattr(sys, "frozen", False) else local_path
    update_dir = Path(tempfile.gettempdir()) / "LemonnUpdate"
    update_dir.mkdir(parents=True, exist_ok=True)
    bat = update_dir / "apply_update.bat"
    pid = os.getpid()
    bat.write_text(
        f'@echo off\n'
        f':wait\n'
        f'tasklist /FI "PID eq {pid}" 2>NUL | find /I "{pid}" >NUL\n'
        f'if not errorlevel 1 (\n'
        f'  timeout /t 1 /nobreak >NUL\n'
        f'  goto wait\n'
        f')\n'
        f'copy /Y "{local_path}" "{current_exe}" >NUL\n'
        f'start "" "{current_exe}"\n'
        f'del "%~f0"\n',
        encoding="utf-8",
    )
    subprocess.Popen(
        ["cmd.exe", "/c", str(bat)],
        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000),
        close_fds=True,
    )
    os._exit(0)


def download_and_launch_update(release: AvailableRelease, silent: bool = True) -> None:
    """Downloads the Windows installer/portable EXE from a trusted HTTPS GitHub host and installs cleanly."""
    if not release.download_url or not release.asset_name:
        raise RuntimeError("No matching Windows binary found for this release.")
    if not is_trusted_update_url(release.download_url):
        raise RuntimeError("Blocked untrusted update download URL.")
    update_dir = Path(tempfile.gettempdir()) / "LemonnUpdate"
    update_dir.mkdir(parents=True, exist_ok=True)
    dest = update_dir / release.asset_name

    req = urllib.request.Request(release.download_url, headers={"User-Agent": f"Lemonn/{__version__}"})
    with urllib.request.urlopen(req, timeout=180.0) as resp, dest.open("wb") as fh:
        if not is_trusted_update_url(resp.geturl()):
            raise RuntimeError("Blocked untrusted update redirect.")
        while True:
            chunk = resp.read(65536)
            if not chunk:
                break
            fh.write(chunk)

    install_local_package(dest, silent=silent)
