<p align="center">
  <img src="assets/lemonn-logo.png" width="112" height="112" alt="Lemonn logo" />
</p>

<h1 align="center">Lemonn</h1>

<p align="center">
  Free, offline-first radial file converter for <strong>macOS</strong>, <strong>Android</strong>, and <strong>Windows 10 &amp; 11</strong>.<br />
  Summon the Circle over any app, drop or share a file onto a slice, and convert, edit, or share locally — zero uploads, zero subscriptions.<br />
  <sub>Developed by <strong>Jyothi Raditya C</strong> · © 2026 All rights reserved.</sub>
</p>

<p align="center"><strong>Website:</strong> <a href="https://lemonn-p56s.onrender.com">https://lemonn-p56s.onrender.com</a></p>

## Direct Downloads (Latest Release)

| Platform | Architecture | Direct Download |
|---|---|---|
| **macOS 14+** (Apple Silicon & Intel) | Universal (`arm64` + `x86_64`) | [**Lemonn-macOS-universal.zip**](https://github.com/Radityaa06/Lemonn/releases/latest/download/Lemonn-macOS-universal.zip) |
| **Android 8.0+** (API 26+) | Universal APK (signed, R8) | [**Lemonn-android-release.apk**](https://github.com/Radityaa06/Lemonn/releases/latest/download/Lemonn-android-release.apk) |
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
> **First install on Android (`Lemonn-android-release.apk`):**  
> Download the APK above on your phone, allow installing from your browser/file manager when prompted, and tap **Install**. All file conversions, QR scanning, OCR, PDF, and media tools run 100% on-device; network access is used solely for optional GitHub Releases update checks & downloads.  
> SHA-256: `06eb09aa49252811cf73a8c7e8a0c0f7a1dc7df22183ea6bc492ce67a2223822`  
> *(Android may show a standard Google Play Protect / "Unknown app" prompt because this APK is distributed on GitHub Releases rather than Google Play yet. Play Store release planned next.)*  
>  
> **Windows status**: Windows 10/11 (`x64` and `ARM64`) builds are temporarily paused while under development and will be out soon.

## Platforms

| Platform | Folder | Stack | Architectures |
|---|---|---|---|
| **macOS 14+** | [`macos/`](macos/) | Native Swift / SwiftUI / AppKit | Universal (`arm64` + `x86_64`) |
| **Android 8.0+** | [`android/`](android/) | Native Kotlin / Jetpack Compose / Material 3 | Universal (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) |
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
- **Persistent Settings & History** — Stored locally (`UserDefaults` / `~/Library/Application Support/Lemonn/` on macOS, `%APPDATA%\Lemonn\` on Windows, `SharedPreferences` on Android).
- **Android Highlights**:
  - **CGI opening animation & guided tour**: sunlit 3D lemon drop, slice, juice splash, and morph into the beveled 6-slice Circle on cold launch, with a one-time **Get started** screen and 7-step interactive tour across **Circle**, **History**, **Settings**, and **Format guide** (replayable anytime in Settings).
  - **Share-sheet & Rename flow**: accept files from any app via `ACTION_SEND` / `ACTION_SEND_MULTIPLE`, rename outputs right after conversion, and get local completion notifications (with a Home bell button + **Clear all**).
  - **Bundled on-device ML & Media3**: offline QR decoding, OCR text recognition, PDF page export & B&W PDF, image compress `≤200KB`, grayscale, rotate, EXIF strip, ZIP, SHA-256, Base64, MP4/720p/1080p/Mute/Snap/M4A.
  - **Searchable Format & Tool Guide**: plain-English notes for every Convert, Tools, and Actions option in Settings.
  - **GitHub Releases in-app updater**: checks and downloads signed APK updates in the background with HTTPS host checks, SHA-256 verification, and package-name validation.

## Build From Source

### macOS (Universal `arm64` + `x86_64`)
```bash
cd macos
swift test -Xswiftc -plugin-path -Xswiftc /Library/Developer/CommandLineTools/usr/lib/swift/host/plugins/testing
./scripts/build-app.sh
cp -R dist/Lemonn.app /Applications/Lemonn.app
```

### Android 8.0+ (Signed R8 Release APK)
```bash
cd android
./gradlew testDebugUnitTest assembleRelease
```
To sign releases, set `LEMONN_KEYSTORE_PATH`, `LEMONN_KEYSTORE_PASSWORD`, `LEMONN_KEY_ALIAS`, and `LEMONN_KEY_PASSWORD` (or a gitignored `android/keystore.properties`).

### Windows 10 & 11 (`x64` / `ARM64`)
```powershell
cd windows
.\scripts\build-windows.ps1 -Arch x64 -InstallDeps
```

## License & Copyright
Copyright © 2026 **Jyothi Raditya C**. All rights reserved.  
Unauthorized copying, modification, redistribution, or reverse engineering is prohibited — see [`LICENSE`](LICENSE).
