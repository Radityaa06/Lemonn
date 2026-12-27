# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Native Windows 10/11 OS integrations (graceful fallbacks on macOS/Linux for testing)."""

from __future__ import annotations

import os
from pathlib import Path
import shutil
import subprocess
import sys
from typing import Callable, Optional


IS_WINDOWS = os.name == "nt"


# ---- Windows Startup Registry (HKCU\...\Run) ----

_RUN_KEY = r"Software\Microsoft\Windows\CurrentVersion\Run"
_APP_VALUE = "Lemonn"


def set_launch_at_startup(enabled: bool) -> bool:
    if not IS_WINDOWS:
        return False
    try:
        import winreg  # type: ignore

        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, _RUN_KEY, 0, winreg.KEY_SET_VALUE) as key:
            if enabled:
                exe = sys.executable
                if getattr(sys, "frozen", False):
                    cmd = f'"{exe}"'
                else:
                    cmd = f'"{exe}" -m lemonn_win.main'
                winreg.SetValueEx(key, _APP_VALUE, 0, winreg.REG_SZ, cmd)
            else:
                try:
                    winreg.DeleteValue(key, _APP_VALUE)
                except FileNotFoundError:
                    pass
        return is_launch_at_startup_enabled()
    except OSError:
        return False


def is_launch_at_startup_enabled() -> bool:
    if not IS_WINDOWS:
        return False
    try:
        import winreg  # type: ignore

        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, _RUN_KEY, 0, winreg.KEY_READ) as key:
            val, _ = winreg.QueryValueEx(key, _APP_VALUE)
            return bool(val)
    except OSError:
        return False


# ---- Windows Recycle Bin ----

def move_to_recycle_bin(path: Path) -> None:
    try:
        from send2trash import send2trash  # type: ignore

        send2trash(str(path))
        return
    except ImportError:
        pass

    if IS_WINDOWS:
        import ctypes
        from ctypes import wintypes

        class SHFILEOPSTRUCTW(ctypes.Structure):
            _fields_ = [
                ("hwnd", wintypes.HWND),
                ("wFunc", wintypes.UINT),
                ("pFrom", wintypes.LPCWSTR),
                ("pTo", wintypes.LPCWSTR),
                ("fFlags", ctypes.c_ushort),
                ("fAnyOperationsAborted", wintypes.BOOL),
                ("hNameMappings", wintypes.LPVOID),
                ("lpszProgressTitle", wintypes.LPCWSTR),
            ]

        FO_DELETE = 3
        FOF_ALLOWUNDO = 0x0040
        FOF_NOCONFIRMATION = 0x0010
        FOF_SILENT = 0x0004
        op = SHFILEOPSTRUCTW()
        op.wFunc = FO_DELETE
        op.pFrom = str(path) + "\0\0"
        op.fFlags = FOF_ALLOWUNDO | FOF_NOCONFIRMATION | FOF_SILENT
        res = ctypes.windll.shell32.SHFileOperationW(ctypes.byref(op))
        if res != 0:
            raise OSError(f"SHFileOperationW Recycle Bin failed with code {res}")
    else:
        raise RuntimeError("Recycle Bin requires Windows or 'send2trash'.")


# ---- File Explorer / Terminal / Default Open ----

def reveal_in_explorer(paths: list[Path]) -> None:
    if not paths:
        return
    target = paths[0]
    if IS_WINDOWS:
        subprocess.Popen(["explorer", f"/select,{target}"])
    elif sys.platform == "darwin":
        subprocess.Popen(["open", "-R", str(target)])
    else:
        subprocess.Popen(["xdg-open", str(target.parent)])


def open_default(path: Path) -> None:
    if IS_WINDOWS:
        os.startfile(str(path))  # type: ignore[attr-defined]
    elif sys.platform == "darwin":
        subprocess.Popen(["open", str(path)])
    else:
        subprocess.Popen(["xdg-open", str(path)])


def open_terminal(path: Path) -> None:
    folder = path if path.is_dir() else path.parent
    if IS_WINDOWS:
        wt = shutil.which("wt.exe")
        if wt:
            subprocess.Popen([wt, "-d", str(folder)])
        else:
            subprocess.Popen(["powershell.exe", "-NoExit", "-Command", f"Set-Location -LiteralPath '{folder}'"])
    elif sys.platform == "darwin":
        subprocess.Popen(["open", "-a", "Terminal", str(folder)])
    else:
        term = shutil.which("x-terminal-emulator") or shutil.which("gnome-terminal")
        if term:
            subprocess.Popen([term], cwd=str(folder))


# ---- Built-in Windows 10/11 WinRT OCR (zero external installs) ----

def run_windows_media_ocr(image_path: Path) -> str:
    if not IS_WINDOWS:
        return ""
    win_path = str(image_path.resolve()).replace("'", "''")
    ps_script = f"""
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType=WindowsRuntime]
$null = [Windows.Graphics.Imaging.BitmapDecoder, Windows.Foundation, ContentType=WindowsRuntime]
$null = [Windows.Storage.StorageFile, Windows.Foundation, ContentType=WindowsRuntime]
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {{
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
}})[0]
function Await($op, $t) {{
    $m = $asTaskGeneric.MakeGenericMethod($t)
    $task = $m.Invoke($null, @($op))
    $task.Wait(-1) | Out-Null
    $task.Result
}}
$file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync('{win_path}')) ([Windows.Storage.StorageFile])
$stream = Await ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
try {{
    $decoder = Await ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
    $bitmap = Await ($decoder.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
    try {{
        $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages()
        if ($null -eq $engine) {{
            $langs = [Windows.Media.Ocr.OcrEngine]::AvailableRecognizerLanguages
            if ($langs.Count -gt 0) {{
                $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage($langs[0])
            }}
        }}
        if ($null -eq $engine) {{ Write-Output ''; exit 0 }}
        $result = Await ($engine.RecognizeAsync($bitmap)) ([Windows.Media.Ocr.OcrResult])
        Write-Output $result.Text
    }} finally {{
        if ($null -ne $bitmap) {{ $bitmap.Dispose() }}
    }}
}} finally {{
    if ($null -ne $stream) {{ $stream.Dispose() }}
}}
"""
    try:
        proc = subprocess.run(
            ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", ps_script],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=30,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000),
        )
        return proc.stdout.strip() if proc.returncode == 0 else ""
    except Exception:
        return ""


# ---- Win32 Modifier / Drag State Polling ----

def get_modifier_state() -> dict[str, bool]:
    if not IS_WINDOWS:
        return {"shift": False, "ctrl": False, "alt": False, "win": False, "lbutton": False}
    import ctypes

    user32 = ctypes.windll.user32
    def down(vk: int) -> bool:
        return bool(user32.GetAsyncKeyState(vk) & 0x8000)

    return {
        "shift": down(0x10),    # VK_SHIFT
        "ctrl": down(0x11),     # VK_CONTROL
        "alt": down(0x12),      # VK_MENU
        "win": down(0x5B) or down(0x5C),  # VK_LWIN / VK_RWIN
        "lbutton": down(0x01),  # VK_LBUTTON
    }


def register_global_hotkey_win32(hwnd: int, hotkey_id: int, modifiers: int, vk: int) -> bool:
    if not IS_WINDOWS or modifiers == 0 or vk == 0:
        return False
    import ctypes

    return bool(ctypes.windll.user32.RegisterHotKey(int(hwnd), int(hotkey_id), int(modifiers), int(vk)))


def unregister_global_hotkey_win32(hwnd: int, hotkey_id: int) -> None:
    if not IS_WINDOWS:
        return
    import ctypes

    ctypes.windll.user32.UnregisterHotKey(int(hwnd), int(hotkey_id))


def read_win_clipboard_callback(widget) -> Callable[[str], None]:
    def _copy(text: str) -> None:
        from PySide6.QtGui import QGuiApplication  # type: ignore

        QGuiApplication.clipboard().setText(text)

    return _copy
