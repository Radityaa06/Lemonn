# Lemonn

A **100% free, open-source (MIT), offline-first macOS file converter & media/PDF/privacy utility** inspired by the radial drag-and-drop converter workflow.

No subscriptions, no paywalls, no telemetry, no cloud uploads — everything runs locally on your Mac using native macOS frameworks (`ImageIO`, `CoreImage`, `PDFKit`, `AVFoundation`, `WebKit`, `AppKit`, `textutil`, `zip`/`tar`), with optional automatic integration for free Homebrew CLI tools (`ffmpeg`, `webp`, `exiftool`, `pandoc`, `libreoffice`) when installed.

## Features (Built-in, Zero Dependencies)

- **Images & Camera RAW**:
  - Convert between `PNG`, `JPEG`, `HEIC`, `TIFF`, `BMP`, `GIF`, `PDF` (and decode `DNG`, `CR2`, `CR3`, `NEF`, `ARW`, `RAF`, `ORF`, `RW2` RAW photos via `CoreImage`).
  - Resize by max dimension, percentage, or social presets.
  - Compress by quality slider or **target max file size (KB)**.
  - Add customizable text watermarks and brightness/contrast/saturation adjustments.
  - Combine multiple images into a single multi-page PDF.
- **PDF & Documents**:
  - **PDF → Images** (`PNG`, `JPEG`, `TIFF` per page), **Merge PDFs**, **Split PDFs** (all pages or page ranges like `1-3, 5`), **Compress PDF**, **Rotate PDF** (`90°`/`180°`/`270°`), **Watermark PDF**, and **Strip PDF Metadata**.
  - **Document & Slides Suite**: `TXT`, `RTF`, `HTML`, `DOC`, `DOCX`, `ODT`, `Markdown`, `PPT`, `PPTX`, and `PDF` (built-in pure-Swift slide parser + `textutil` + headless `WKWebView` PDF rendering; zero LibreOffice required) plus **Slides → HD PNG ZIP**, **Compress PPTX Deck**, **Extract Embedded Media**, **Speaker Notes → MD**, and **Strip Deck Metadata**.
- **Video & Audio**:
  - Convert video to `MP4 (H.264 / HEVC)`, `MOV`, `M4V`, or extract audio (`M4A`, `WAV`, `AIFF`).
  - Trim start/end timestamps, adjust playback speed (`0.25x`–`4.0x`), and capture video frame snapshots (`PNG`/`JPEG`).
  - Convert audio between `M4A`, `WAV`, `AIFF`, `CAF` with trim & metadata stripping.
- **Archives**:
  - Compress files/folders into `ZIP`, `TAR`, `TAR.GZ`, `TAR.BZ2`, `TAR.XZ`, and extract archives locally.
- **Metadata Inspector & Privacy Cleaner**:
  - View EXIF, GPS, camera, PDF, and media metadata tags and strip sensitive metadata in one click.
- **Floating Drop Shelf & Menu Bar Mode**:
  - Keep an always-on-top mini drop shelf or menu bar quick-dropper for instant drag-and-drop conversions.

## Optional Free Homebrew Power-Ups

Lemonn works out of the box without installing anything. If you want extra codecs and formats (`WebP`, `AVIF`, `WebM`, `MKV`, `MP3`, `FLAC`, `Opus`, `Animated GIF`, `EPUB`/`PPTX`/`XLSX` → `PDF`), install any of these free open-source tools via Homebrew:

```bash
brew install ffmpeg webp exiftool pandoc
```

Lemonn detects them automatically!

## Build & Run Locally

```bash
# Run directly with SwiftPM
swift run Lemonn

# Or build a standalone macOS .app bundle
./scripts/build-app.sh
open dist/Lemonn.app
```
