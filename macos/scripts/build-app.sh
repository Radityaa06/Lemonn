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

# Generate sleek obsidian & lemon-gold radial Lemonn icon -> AppIcon.icns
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
    let nsCtx = NSGraphicsContext(bitmapImageRep: rep)!
    nsCtx.shouldAntialias = true
    NSGraphicsContext.current = nsCtx
    let cg = nsCtx.cgContext

    // macOS HIG squircle canvas (subtle outer drop shadow margin)
    let inset = s * 0.08
    let rect = NSRect(x: inset, y: inset, width: s - inset * 2, height: s - inset * 2)
    let corner = s * 0.22
    let squircle = NSBezierPath(roundedRect: rect, xRadius: corner, yRadius: corner)

    // Subtle soft shadow behind squircle
    cg.saveGState()
    cg.setShadow(offset: CGSize(width: 0, height: -s * 0.015), blur: s * 0.04, color: NSColor.black.withAlphaComponent(0.32).cgColor)
    NSColor(calibratedRed: 0.085, green: 0.085, blue: 0.098, alpha: 1.0).setFill()
    squircle.fill()
    cg.restoreGState()

    // Deep obsidian graphite vertical gradient fill
    cg.saveGState()
    squircle.addClip()
    let bgGrad = NSGradient(
        starting: NSColor(calibratedRed: 0.145, green: 0.145, blue: 0.165, alpha: 1.0),
        ending: NSColor(calibratedRed: 0.068, green: 0.068, blue: 0.080, alpha: 1.0)
    )!
    bgGrad.draw(in: rect, angle: -90)

    // Subtle warm lemon radial glow behind center mark
    let center = NSPoint(x: s * 0.5, y: s * 0.5)
    let glow = NSGradient(
        starting: NSColor(calibratedRed: 0.98, green: 0.82, blue: 0.17, alpha: 0.20),
        ending: NSColor(calibratedRed: 0.98, green: 0.82, blue: 0.17, alpha: 0.0)
    )!
    glow.draw(fromCenter: center, radius: 0, toCenter: center, radius: s * 0.38, options: [])
    cg.restoreGState()

    // Hairline glass rim highlight
    NSColor.white.withAlphaComponent(0.14).setStroke()
    squircle.lineWidth = max(1.0, s * 0.010)
    squircle.stroke()

    // Precision outer radial dial ring (subtle lemon-gold)
    let outerRingR = s * 0.285
    let outerRing = NSBezierPath(
        ovalIn: NSRect(x: center.x - outerRingR, y: center.y - outerRingR, width: outerRingR * 2, height: outerRingR * 2)
    )
    NSColor(calibratedRed: 0.98, green: 0.82, blue: 0.17, alpha: 0.28).setStroke()
    outerRing.lineWidth = max(1.0, s * 0.016)
    outerRing.stroke()

    // 4-circle Lemonn cross emblem (matches in-app circle.grid.cross.fill identity)
    let dotOffset = s * 0.125
    let dotR = s * 0.078
    let dotPositions: [NSPoint] = [
        NSPoint(x: center.x, y: center.y + dotOffset),
        NSPoint(x: center.x + dotOffset, y: center.y),
        NSPoint(x: center.x, y: center.y - dotOffset),
        NSPoint(x: center.x - dotOffset, y: center.y),
    ]
    let lemonGrad = NSGradient(
        starting: NSColor(calibratedRed: 1.0, green: 0.89, blue: 0.29, alpha: 1.0),
        ending: NSColor(calibratedRed: 0.94, green: 0.72, blue: 0.04, alpha: 1.0)
    )!
    for pt in dotPositions {
        let dotRect = NSRect(x: pt.x - dotR, y: pt.y - dotR, width: dotR * 2, height: dotR * 2)
        let dotPath = NSBezierPath(ovalIn: dotRect)
        lemonGrad.draw(in: dotPath, angle: -90)
    }

    // Crisp subtle center ring accent
    let coreR = s * 0.032
    let corePath = NSBezierPath(ovalIn: NSRect(x: center.x - coreR, y: center.y - coreR, width: coreR * 2, height: coreR * 2))
    NSColor.white.withAlphaComponent(0.18).setFill()
    corePath.fill()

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
    <string>2.0.0</string>
    <key>CFBundleVersion</key>
    <string>2</string>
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

codesign --force --deep --sign - "$APP_BUNDLE"
codesign --verify --deep --strict "$APP_BUNDLE"

echo "Built universal $APP_BUNDLE"
