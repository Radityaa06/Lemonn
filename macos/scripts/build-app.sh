#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BINARY_NAME="Lemonn"
APP_NAME="Lemonn"
DIST_DIR="$ROOT_DIR/dist"
APP_BUNDLE="$DIST_DIR/$APP_NAME.app"
CONTENTS="$APP_BUNDLE/Contents"
MACOS_DIR="$CONTENTS/MacOS"
RESOURCES_DIR="$CONTENTS/Resources"

echo "Building universal release binary (arm64 + x86_64)..."
cd "$ROOT_DIR"
swift build -c release --arch arm64 --arch x86_64

BIN_PATH="$(swift build -c release --arch arm64 --arch x86_64 --show-bin-path)/$BINARY_NAME"
if [[ ! -f "$BIN_PATH" ]]; then
  echo "Error: compiled binary not found at $BIN_PATH" >&2
  exit 1
fi

ARCH_INFO="$(lipo -info "$BIN_PATH")"
echo "Binary architectures: $ARCH_INFO"
if [[ "$ARCH_INFO" != *"arm64"* || "$ARCH_INFO" != *"x86_64"* ]]; then
  echo "Error: expected universal binary (arm64 + x86_64), got: $ARCH_INFO" >&2
  exit 1
fi

rm -rf "$APP_BUNDLE"
mkdir -p "$MACOS_DIR" "$RESOURCES_DIR"
cp "$BIN_PATH" "$MACOS_DIR/$APP_NAME"
chmod +x "$MACOS_DIR/$APP_NAME"
strip -x "$MACOS_DIR/$APP_NAME" || true

# Generate crisp Lemonn yellow rounded icon -> AppIcon.icns
ICONSET_DIR="$DIST_DIR/AppIcon.iconset"
rm -rf "$ICONSET_DIR"
mkdir -p "$ICONSET_DIR"

swift - "$ICONSET_DIR" << 'SWIFT'
import AppKit
import Foundation

let outDir = URL(fileURLWithPath: CommandLine.arguments[1])

func renderIcon(size: Int) -> Data? {
    let s = CGFloat(size)
    let rep = NSBitmapImageRep(
        bitmapDataPlanes: nil,
        pixelsWide: size,
        pixelsHigh: size,
        bitsPerSample: 8,
        samplesPerPixel: 4,
        hasAlpha: true,
        isPlanar: false,
        colorSpaceName: .deviceRGB,
        bytesPerRow: 0,
        bitsPerPixel: 0
    )!
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)

    let rect = NSRect(x: s * 0.08, y: s * 0.08, width: s * 0.84, height: s * 0.84)
    let path = NSBezierPath(roundedRect: rect, xRadius: s * 0.24, yRadius: s * 0.24)
    let gradient = NSGradient(
        starting: NSColor(calibratedRed: 1.0, green: 0.90, blue: 0.20, alpha: 1.0),
        ending: NSColor(calibratedRed: 0.95, green: 0.72, blue: 0.02, alpha: 1.0)
    )!
    gradient.draw(in: path, angle: -90)

    // Sleek dark-slate circle hub with segmented conversion arcs
    let center = NSPoint(x: s * 0.5, y: s * 0.48)
    let outerR = s * 0.26
    let darkHub = NSBezierPath(ovalIn: NSRect(x: center.x - s * 0.11, y: center.y - s * 0.11, width: s * 0.22, height: s * 0.22))
    NSColor(calibratedRed: 0.12, green: 0.12, blue: 0.14, alpha: 0.95).setFill()
    darkHub.fill()

    let segments: [(CGFloat, CGFloat)] = [(20, 100), (140, 220), (260, 340)]
    for (start, end) in segments {
        let arc = NSBezierPath()
        arc.appendArc(withCenter: center, radius: outerR, startAngle: start, endAngle: end, clockwise: false)
        arc.lineWidth = max(2.0, s * 0.075)
        arc.lineCapStyle = .round
        NSColor(calibratedRed: 0.12, green: 0.12, blue: 0.14, alpha: 0.95).setStroke()
        arc.stroke()
    }

    // Crisp green citrus leaf at top right
    let leaf = NSBezierPath(ovalIn: NSRect(x: s * 0.50, y: s * 0.73, width: s * 0.17, height: s * 0.09))
    NSColor(calibratedRed: 0.18, green: 0.74, blue: 0.36, alpha: 1.0).setFill()
    leaf.fill()

    NSGraphicsContext.restoreGraphicsState()
    return rep.representation(using: .png, properties: [:])
}

let mappings: [(String, Int)] = [
    ("icon_16x16.png", 16),
    ("icon_16x16@2x.png", 32),
    ("icon_32x32.png", 32),
    ("icon_32x32@2x.png", 64),
    ("icon_128x128.png", 128),
    ("icon_128x128@2x.png", 256),
    ("icon_256x256.png", 256),
    ("icon_256x256@2x.png", 512),
    ("icon_512x512.png", 512),
    ("icon_512x512@2x.png", 1024)
]

for (name, px) in mappings {
    if let data = renderIcon(size: px) {
        try? data.write(to: outDir.appendingPathComponent(name))
    }
}
SWIFT

iconutil -c icns "$ICONSET_DIR" -o "$RESOURCES_DIR/AppIcon.icns"
rm -rf "$ICONSET_DIR"

cat > "$CONTENTS/Info.plist" << 'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleDisplayName</key>
    <string>Lemonn</string>
    <key>CFBundleExecutable</key>
    <string>Lemonn</string>
    <key>CFBundleIconFile</key>
    <string>AppIcon</string>
    <key>CFBundleIdentifier</key>
    <string>org.opensource.Lemonn</string>
    <key>CFBundleInfoDictionaryVersion</key>
    <string>6.0</string>
    <key>CFBundleName</key>
    <string>Lemonn</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>2.2.0</string>
    <key>CFBundleVersion</key>
    <string>4</string>
    <key>NSHumanReadableCopyright</key>
    <string>Copyright © 2026 Jyothi Raditya C. All rights reserved.</string>
    <key>LSMinimumSystemVersion</key>
    <string>14.0</string>
    <key>LSArchitecturePriority</key>
    <array>
        <string>arm64</string>
        <string>x86_64</string>
    </array>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>CFBundleDocumentTypes</key>
    <array>
        <dict>
            <key>CFBundleTypeName</key>
            <string>All Files</string>
            <key>CFBundleTypeRole</key>
            <string>Viewer</string>
            <key>LSItemContentTypes</key>
            <array>
                <string>public.data</string>
            </array>
        </dict>
    </array>
</dict>
</plist>
PLIST

codesign --force --deep --options runtime --sign - "$APP_BUNDLE"
codesign --verify --deep --strict "$APP_BUNDLE"

echo "Built universal $APP_BUNDLE"
