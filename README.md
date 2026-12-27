<p align="center">
  <img src="assets/lemonn-logo.png" width="112" height="112" alt="Lemonn logo" />
</p>

<h1 align="center">Lemonn</h1>

<p align="center">
  Free, offline-first radial file converter for <strong>macOS</strong> and <strong>Windows 10 &amp; 11</strong>.<br />
  Summon the Circle over any app, drop a file onto a slice, and convert, edit, or share locally — zero uploads, zero subscriptions.<br />
  <sub>Developed by <strong>Jyothi Raditya C</strong> · © 2026 All rights reserved.</sub>
</p>

<p align="center"><strong>Website:</strong> <a href="https://lemonn-p56s.onrender.com">https://lemonn-p56s.onrender.com</a></p>

## Direct Downloads (Latest Release)

| Platform | Architecture | Direct Download |
|---|---|---|
| **macOS 14+** (Apple Silicon & Intel) | Universal (`arm64` + `x86_64`) | [**Lemonn-macOS-universal.zip**](https://github.com/Radityaa06/Lemonn/releases/latest/download/Lemonn-macOS-universal.zip) |
| **Windows 10 / 11** (Standard PC) | `x64` (64-bit) | *Out soon — currently under development* |
| **Windows 11 ARM** (Snapdragon / Surface) | `ARM64` | *Out soon — currently under development* |

Browse all versions on the [**Releases page**](https://github.com/Radityaa06/Lemonn/releases).

> **First launch on macOS (no Gatekeeper popup):**  
> Lemonn is currently ad-hoc signed (not yet notarized with an Apple Developer ID). On first launch, either:
> 1. Click **Done** → open **System Settings → Privacy & Security** → scroll down and click **Open Anyway** (once per install), **or**
> 2. Install & open cleanly in one Terminal command:
> ```bash
> curl -L https://github.com/Radityaa06/Lemonn/releases/latest/download/Lemonn-macOS-universal.zip -o /tmp/Lemonn.zip && ditto -x -k /tmp/Lemonn.zip /Applications && xattr -dr com.apple.quarantine /Applications/Lemonn.app && rm /tmp/Lemonn.zip && open /Applications/Lemonn.app
> ```
> **Windows status**: Windows 10/11 (`x64` and `ARM64`) builds are temporarily paused while under development and will be out soon.

## Platforms

| Platform | Folder | Stack | Architectures |
|---|---|---|---|
| **macOS 14+** | [`macos/`](macos/) | Native Swift / SwiftUI / AppKit | Universal (`arm64` + `x86_64`) |
| **Windows 10 & 11** | [`windows/`](windows/) | Python 3.10+ / PySide6 (Qt 6) / Win32 | `x64` & `ARM64` *(Qt 6 does not publish 32-bit `x86` wheels)* |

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
- **Verified Outputs & Safe Replace Original** — Validates size, image dimensions, PDF page count, media duration, and blocks Zip-Slip archive traversal before completing.
- **Persistent Settings & History** — Stored locally (`UserDefaults` / `~/Library/Application Support/Lemonn/` on macOS, `%APPDATA%\Lemonn\` on Windows).

## Build From Source

### macOS (Universal `arm64` + `x86_64`)
```bash
cd macos
swift test -Xswiftc -plugin-path -Xswiftc /Library/Developer/CommandLineTools/usr/lib/swift/host/plugins/testing
./scripts/build-app.sh
cp -R dist/Lemonn.app /Applications/Lemonn.app
```

### Windows 10 & 11 (`x64` / `ARM64`)
```powershell
cd windows
.\scripts\build-windows.ps1 -Arch x64 -InstallDeps
```

## License & Copyright
Copyright © 2026 **Jyothi Raditya C**. All rights reserved.  
Unauthorized copying, modification, redistribution, or reverse engineering is prohibited — see [`LICENSE`](LICENSE).
