# Lemonn for Windows 10 & 11

A 100% free, open-source (MIT), offline-first radial file converter for **Windows 10 & 11** (`x64`, `ARM64`, and `x86`), mirroring the macOS **Lemonn** Circle workflow with native Windows keyboard shortcuts.

> Companion macOS Universal app (`arm64` + `x86_64`) lives in [`../macos/`](../macos/).

## Windows Controls (vs. macOS)

| Action | Windows 10 / 11 | macOS |
|---|---|---|
| Open Circle anywhere | **`Ctrl + Space`** | `⌃ Space` |
| Drag from File Explorer | **`Shift + Drag`** | `⇧ + Drag` |
| Switch to **Convert** | **`Shift + Ctrl`** | `⇧ + ⌘` |
| Switch to **Tools** | **`Shift + Alt`** | `⇧ + ⌥` |
| Switch to **Actions** | **`Shift + Win`** | `⇧ + ⌃` |
| Quick section jump | `1` / `2` / `3` / `Tab` | `1` / `2` / `3` / `Tab` |
| Next page (when > 8 slices) | `M` or `Space` | `M` or `Space` |
| Go back / close | `Backspace` / `Esc` | `Backspace` / `Esc` |
| Navigate & run | `Arrow Keys` + `Enter` | `Arrow Keys` + `Return` |

All shortcuts are customizable in **System Tray → Settings...** (`Ctrl+Alt+Space`, `Alt+Space`, `Ctrl+Shift+L`, `Ctrl+Alt+L`, or `Disabled`).

## Features
- **First-run Introduction & Instructions** — Live interactive miniature Circle + depressing Windows mechanical keycaps (`Ctrl + Space`, `Shift + Drag`, `Shift + Ctrl / Alt / Win`, `Space / Esc`). Replay anytime from **Tray → Welcome Guide...** or **Settings...**.
- **3-Section Circle with Two-Level Folders**:
  - **Convert**: Images (`PNG, JPG, WebP, AVIF, BMP, TIFF, GIF, ICO, PDF`), PDF (`PNG, JPG, TIFF, BMP, TXT`), Docs (`PDF, HTML, TXT, MD, RTF, DOCX`), Video (`MP4, 1080p, 720p, GIF, MOV, WebM, MKV, MP3`), Audio (`MP3, WAV, M4A, FLAC, OGG, Opus`), Archives (`ZIP, TAR, TAR.GZ, TAR.BZ2, TAR.XZ, Extract`).
  - **Tools**: Image (`Remove BG`, `OCR Text`, `Read QR`, `Collage`, `1080 Sq`, `Resize HD`, `Grayscale`, `Rotate 90`), PDF (`Merge`, `Split`, `OCR`, `Rotate 90`, `Reverse`, `Compress`), Video (`Mute`, `Extract Audio`, `To GIF`, `720p`, `1080p`), Privacy (`Strip Meta`, `Metadata`).
  - **Actions**: Copy (`Files, Path, Name, Folder, SHA-256, Base64`), Organize (`Move To..., Duplicate, Explorer, Recycle Bin`), System (`Open, Terminal, Properties`).
- **Windows-Native Integrations**:
  - Zero-admin Win32 `RegisterHotKey` global shortcut & `GetAsyncKeyState` `Shift + Drag` detection
  - Built-in **Windows 10/11 Media OCR** (`Windows.Media.Ocr`) fallback — works with zero extra installs
  - Recycle Bin safety via `send2trash` / `SHFileOperationW` (`FOF_ALLOWUNDO`)
  - `HKCU\...\Run` startup toggle + File Explorer **Send to → Lemonn** support
  - Persistent `%APPDATA%\Lemonn\settings.json` & `history.json`
  - Optional power-ups detected via `PATH`, `WinGet`, Scoop, Chocolatey, and `Program Files` (`winget` copy button inside Settings)

## Run From Source (Windows 10 / 11)
```powershell
python -m pip install -r requirements.txt
python scripts/generate_icon.py
python -m lemonn_win.main
```

## Build Universal Windows Executables (`x64`, `ARM64`, `x86`)
On Windows PowerShell:
```powershell
.\scripts\build-windows.ps1 -Arch x64 -InstallDeps
```
For **all three Windows architectures automatically**, push to GitHub — `.github/workflows/build-windows.yml` builds portable `.exe` and Inno Setup installers (`LemonnSetup-x64.exe`, `LemonnSetup-arm64.exe`, `LemonnSetup-x86.exe`).

## Run Tests
```bash
python3 -m unittest discover -s tests -v
```
