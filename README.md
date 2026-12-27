# Lemonn

**Lemonn** is a 100% free, open-source (MIT), offline-first radial file converter for **macOS** and **Windows 10 & 11**. Summon the Circle over any app, drop a file onto a slice, and convert, edit, inspect, or share it locally — zero uploads, zero subscriptions, zero bloated main window.

## Platforms

| Platform | Folder | Stack | Architectures |
|---|---|---|---|
| **macOS 14+** | [`macos/`](macos/) | Native Swift / SwiftUI / AppKit | Universal (`arm64` + `x86_64`) |
| **Windows 10 & 11** | [`windows/`](windows/) | Python 3.10+ / PySide6 (Qt 6) / Win32 | Universal (`x64`, `ARM64`, `x86`) |

## Keyboard Controls

| Action | macOS | Windows 10 / 11 |
|---|---|---|
| Open Circle anywhere | **`⌃ Space`** | **`Ctrl + Space`** |
| Drag from Finder / Explorer | **`⇧ + Drag`** | **`Shift + Drag`** |
| Switch to **Convert** | **`⇧ + ⌘`** | **`Shift + Ctrl`** |
| Switch to **Tools** | **`⇧ + ⌥`** | **`Shift + Alt`** |
| Switch to **Actions** | **`⇧ + ⌃`** | **`Shift + Win`** |
| Quick jump / cycle | `1` / `2` / `3` / `Tab` | `1` / `2` / `3` / `Tab` |
| Flip pages (> 8 slices) | `M` or `Space` | `M` or `Space` |
| Go back / close | `Backspace` / `Esc` | `Backspace` / `Esc` |
| Navigate & run | `Arrow Keys` + `Return` | `Arrow Keys` + `Enter` |

All shortcuts can be customized in **Settings**.

## Features
- **3-Section Radial Circle with Two-Level Folders**:
  - **Convert**: Images (`PNG, JPG, HEIC, AVIF, WebP, BMP, TIFF, GIF, JP2, ICO/ICNS, PDF`), PDF (`PNG, JPG, HEIC, TIFF, BMP, TXT, MD, HTML, RTF, DOCX`), Docs (`PDF, HTML, TXT, MD, RTF, DOCX`), Video (`MP4, 1080p, 720p, GIF, MOV, WebM, MKV, MP3`), Audio (`MP3, WAV, M4A, FLAC, OGG, Opus`), Archives (`ZIP, TAR, TAR.GZ, TAR.BZ2, TAR.XZ, Extract`).
  - **Tools**: Instant **Background Removal**, **On-Device OCR** (Apple Vision on macOS, Windows Media OCR / Tesseract on Windows), **QR Code Reader**, **Image Collage**, Resize HD, `1080 Sq` crop, Grayscale, Rotate, PDF Merge/Split/Reverse/Rotate/Compress, Video Mute & Extract Audio, Metadata Inspector & Strip.
  - **Actions**: Copy Files/Path/Name/Folder, streaming **SHA-256** checksum, **Base64** copy (10 MB guard), Move (collision-safe + self-descendant guard), Duplicate, Reveal in Finder/Explorer, Open Terminal, Move to Trash/Recycle Bin.
- **First-Run Introduction & Instructions** — Live interactive miniature Circle demo on Page 1 and mechanical keycap preview on Page 2.
- **Verified Outputs & Safe Replace Original** — Checks file size, image dimensions, PDF page count, media duration, and blocks Zip-Slip archive path traversal before completing.
- **Persistent Settings & History** — Saved locally (`UserDefaults` / `~/Library/Application Support/Lemonn/` on macOS, `%APPDATA%\Lemonn\` on Windows).

## Build & Run

### macOS (Universal `arm64` + `x86_64`)
```bash
cd macos
swift test -Xswiftc -plugin-path -Xswiftc /Library/Developer/CommandLineTools/usr/lib/swift/host/plugins/testing
./scripts/build-app.sh
cp -R dist/Lemonn.app /Applications/Lemonn.app
```
See [`macos/README.md`](macos/README.md) for optional Homebrew tools (`ffmpeg`, `webp`, `exiftool`, `pandoc`, `libreoffice`).

### Windows 10 & 11 (`x64`, `ARM64`, `x86`)
```powershell
cd windows
.\scripts\build-windows.ps1 -Arch x64 -InstallDeps
```
See [`windows/README.md`](windows/README.md) for optional `winget` power-ups and Inno Setup installer details.

## Automated Builds (GitHub Actions)
- [`.github/workflows/build-macos.yml`](.github/workflows/build-macos.yml) — Runs Swift tests and produces `Lemonn-macOS-universal.zip` (`arm64` + `x86_64`).
- [`.github/workflows/build-windows.yml`](.github/workflows/build-windows.yml) — Runs Python tests and produces portable `.exe` and Inno Setup installers for `x64`, `ARM64`, and `x86`.

## License
MIT — see [`LICENSE`](LICENSE).
