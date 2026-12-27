// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import CoreImage
import CoreImage.CIFilterBuiltins
import Foundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers

struct ImageEngine {
    private static let ciContext = CIContext(options: [.useSoftwareRenderer: false])

    static func convertImage(
        inputURL: URL,
        outputURL: URL,
        options: ConversionOptions
    ) async throws -> URL {
        let inputExt = inputURL.pathExtension.lowercased()

        // If input is WebP and ImageIO cannot decode it directly, try dwebp / ffmpeg
        var sourceURL = inputURL
        var tempDecodedURL: URL?
        defer {
            if let tempDecodedURL {
                try? FileManager.default.removeItem(at: tempDecodedURL)
            }
        }

        var loadedCIImage = loadCIImage(from: sourceURL)
        if loadedCIImage == nil && inputExt == "webp" {
            let tmpPNG = FileManager.default.temporaryDirectory
                .appendingPathComponent(UUID().uuidString)
                .appendingPathExtension("png")
            if let dwebp = ExternalTools.shared.dwebpPath {
                _ = try await ExternalTools.shared.runProcess(
                    executable: dwebp,
                    arguments: [inputURL.path, "-o", tmpPNG.path]
                )
                tempDecodedURL = tmpPNG
                sourceURL = tmpPNG
                loadedCIImage = loadCIImage(from: sourceURL)
            } else if let ffmpeg = ExternalTools.shared.ffmpegPath {
                _ = try await ExternalTools.shared.runProcess(
                    executable: ffmpeg,
                    arguments: ["-y", "-i", inputURL.path, tmpPNG.path]
                )
                tempDecodedURL = tmpPNG
                sourceURL = tmpPNG
                loadedCIImage = loadCIImage(from: sourceURL)
            }
        }

        guard var ciImage = loadedCIImage else {
            throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
        }

        // Apply rotation if requested
        switch ((options.imageRotateDegrees % 360) + 360) % 360 {
        case 90: ciImage = ciImage.oriented(.right)
        case 180: ciImage = ciImage.oriented(.down)
        case 270: ciImage = ciImage.oriented(.left)
        default: break
        }

        // Apply adjustments if non-default
        if abs(options.imageBrightness) > 0.001 ||
           abs(options.imageContrast - 1.0) > 0.001 ||
           abs(options.imageSaturation - 1.0) > 0.001 {
            let filter = CIFilter.colorControls()
            filter.inputImage = ciImage
            filter.brightness = Float(options.imageBrightness)
            filter.contrast = Float(options.imageContrast)
            filter.saturation = Float(options.imageSaturation)
            if let out = filter.outputImage {
                ciImage = out
            }
        }

        // Apply grayscale if requested
        if options.imageGrayscale {
            let mono = CIFilter.photoEffectMono()
            mono.inputImage = ciImage
            if let out = mono.outputImage {
                ciImage = out
            }
        }

        // Normalize origin to (0, 0) after rotation/filters
        if ciImage.extent.origin != .zero {
            ciImage = ciImage.transformed(by: CGAffineTransform(translationX: -ciImage.extent.origin.x, y: -ciImage.extent.origin.y))
        }

        // Resize if requested (ICNS requires exact square power-of-two icon dimensions)
        if options.imageFormat == .icns {
            ciImage = resizeToSquareIcon(ciImage: ciImage, size: 512)
        } else {
            ciImage = applyResize(ciImage: ciImage, options: options)
        }

        guard let cgImage = ciContext.createCGImage(ciImage, from: ciImage.extent) else {
            throw ConverterError.failedToLoadInput("Could not render image buffer.")
        }

        let finalCGImage: CGImage
        if options.imageWatermarkEnabled && !options.imageWatermarkText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            finalCGImage = renderTextWatermark(
                on: cgImage,
                text: options.imageWatermarkText,
                opacity: options.imageWatermarkOpacity
            ) ?? cgImage
        } else {
            finalCGImage = cgImage
        }

        let outputCGImage: CGImage
        if options.imageFormat == .jpeg || options.imageFormat == .bmp {
            outputCGImage = flattenAlphaOnWhite(cgImage: finalCGImage) ?? finalCGImage
        } else {
            outputCGImage = finalCGImage
        }

        // Read original metadata only if we are preserving metadata; strip orientation & stale dimensions
        // because loadCIImage already baked EXIF orientation and resize/rotation may have changed size.
        let preservedProperties: CFDictionary? = options.imageStripMetadata
            ? nil
            : readSanitizedProperties(from: sourceURL)

        switch options.imageFormat {
        case .pdf:
            try writeSingleImagePDF(cgImage: outputCGImage, to: outputURL, stripMetadata: options.imageStripMetadata)
            return outputURL

        case .webp:
            return try await encodeWebP(
                cgImage: outputCGImage,
                outputURL: outputURL,
                quality: options.imageQuality
            )

        case .avif:
            // Prefer native macOS ImageIO AVIF encoding (public.avif) when available, fallback to FFmpeg
            if let avifType = ImageOutputFormat.avif.utType,
               (try? writeCGImage(outputCGImage, utType: avifType, quality: options.imageQuality, properties: preservedProperties, to: outputURL)) != nil {
                return outputURL
            }
            return try await encodeAVIF(
                cgImage: outputCGImage,
                outputURL: outputURL,
                quality: options.imageQuality
            )

        case .png, .jpeg, .heic, .tiff, .bmp, .gif, .jp2, .icns:
            guard let utType = options.imageFormat.utType else {
                throw ConverterError.unsupportedFormat(options.imageFormat.rawValue)
            }

            if options.useTargetSizeKB && options.imageFormat.supportsLossyQuality {
                try writeWithTargetSize(
                    cgImage: outputCGImage,
                    utType: utType,
                    targetBytes: options.targetSizeKB * 1024,
                    properties: preservedProperties,
                    to: outputURL
                )
            } else {
                try writeCGImage(
                    outputCGImage,
                    utType: utType,
                    quality: options.imageQuality,
                    properties: preservedProperties,
                    to: outputURL
                )
            }
            return outputURL
        }
    }

    static func combineImagesToPDF(imageURLs: [URL], outputURL: URL, options: ConversionOptions) throws -> URL {
        let pdfDocument = PDFDocument()
        for url in imageURLs {
            try autoreleasepool {
                guard var ciImage = loadCIImage(from: url) else {
                    throw ConverterError.failedToLoadInput(url.lastPathComponent)
                }
                ciImage = applyResize(ciImage: ciImage, options: options)
                guard let cgImage = ciContext.createCGImage(ciImage, from: ciImage.extent) else { return }
                let flattened = flattenAlphaOnWhite(cgImage: cgImage) ?? cgImage
                let nsImage = NSImage(cgImage: flattened, size: NSSize(width: flattened.width, height: flattened.height))
                if let page = PDFPage(image: nsImage) {
                    pdfDocument.insert(page, at: pdfDocument.pageCount)
                }
            }
        }
        guard pdfDocument.pageCount > 0 else {
            throw ConverterError.failedToWriteOutput("No pages generated.")
        }
        if options.imageStripMetadata {
            pdfDocument.documentAttributes = [:]
        }
        guard pdfDocument.write(to: outputURL) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        return outputURL
    }

    private static func loadCIImage(from url: URL) -> CIImage? {
        let ext = url.pathExtension.lowercased()
        if FileCategory.rawExtensions.contains(ext) {
            if let rawFilter = CIFilter(imageURL: url, options: nil),
               let output = rawFilter.outputImage {
                return output
            }
        }
        if let source = CGImageSourceCreateWithURL(url as CFURL, nil),
           let cgImg = CGImageSourceCreateImageAtIndex(source, 0, nil) {
            let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]
            var ci = CIImage(cgImage: cgImg)
            if let orientationVal = props?[kCGImagePropertyOrientation] as? Int32 {
                ci = ci.oriented(forExifOrientation: orientationVal)
            }
            return ci
        }
        return CIImage(contentsOf: url)
    }

    private static func readSanitizedProperties(from url: URL) -> CFDictionary? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              var props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any] else {
            return nil
        }
        props.removeValue(forKey: kCGImagePropertyPixelWidth)
        props.removeValue(forKey: kCGImagePropertyPixelHeight)
        props[kCGImagePropertyOrientation] = 1
        if var tiff = props[kCGImagePropertyTIFFDictionary] as? [CFString: Any] {
            tiff[kCGImagePropertyTIFFOrientation] = 1
            props[kCGImagePropertyTIFFDictionary] = tiff
        }
        return props as CFDictionary
    }

    private static func resizeToSquareIcon(ciImage: CIImage, size: Int) -> CIImage {
        let s = CGFloat(size)
        let ext = ciImage.extent
        guard ext.width > 0, ext.height > 0 else { return ciImage }
        let ratio = min(s / ext.width, s / ext.height)
        let scaled = ciImage.transformed(by: CGAffineTransform(scaleX: ratio, y: ratio))
        let dx = (s - scaled.extent.width) / 2.0 - scaled.extent.origin.x
        let dy = (s - scaled.extent.height) / 2.0 - scaled.extent.origin.y
        let positioned = scaled.transformed(by: CGAffineTransform(translationX: dx, y: dy))
        let clear = CIImage(color: .clear).cropped(to: CGRect(x: 0, y: 0, width: s, height: s))
        return positioned.composited(over: clear).cropped(to: CGRect(x: 0, y: 0, width: s, height: s))
    }

    private static func applyResize(ciImage: CIImage, options: ConversionOptions) -> CIImage {
        let extent = ciImage.extent
        guard extent.width > 0, extent.height > 0 else { return ciImage }

        var targetSize: CGSize?
        switch options.imageResizeMode {
        case .original:
            return ciImage
        case .percentage:
            let scale = max(0.05, min(4.0, options.scalePercentage / 100.0))
            targetSize = CGSize(width: extent.width * scale, height: extent.height * scale)
        case .maxDimension:
            let maxW = CGFloat(max(16, options.maxWidth))
            let maxH = CGFloat(max(16, options.maxHeight))
            let ratio = min(maxW / extent.width, maxH / extent.height, 1.0)
            targetSize = CGSize(width: extent.width * ratio, height: extent.height * ratio)
        case .preset1080p:
            let ratio = min(1920.0 / extent.width, 1920.0 / extent.height, 1.0)
            targetSize = CGSize(width: extent.width * ratio, height: extent.height * ratio)
        case .preset4K:
            let ratio = min(3840.0 / extent.width, 3840.0 / extent.height, 1.0)
            targetSize = CGSize(width: extent.width * ratio, height: extent.height * ratio)
        case .presetSocialSquare:
            // Aspect-fill center crop to crisp 1080x1080 without stretching faces/subjects
            let side: CGFloat = 1080
            let fillScale = max(side / extent.width, side / extent.height)
            let scaled = ciImage.transformed(by: CGAffineTransform(scaleX: fillScale, y: fillScale))
            let cropX = scaled.extent.origin.x + (scaled.extent.width - side) / 2.0
            let cropY = scaled.extent.origin.y + (scaled.extent.height - side) / 2.0
            return scaled
                .cropped(to: CGRect(x: cropX, y: cropY, width: side, height: side))
                .transformed(by: CGAffineTransform(translationX: -cropX, y: -cropY))
        }

        guard let size = targetSize else { return ciImage }
        let scaleX = size.width / extent.width
        let scaleY = size.height / extent.height

        let filter = CIFilter.lanczosScaleTransform()
        filter.inputImage = ciImage
        filter.scale = Float(min(scaleX, scaleY))
        filter.aspectRatio = Float(scaleX / max(scaleY, 0.0001))
        return filter.outputImage ?? ciImage
    }

    private static func renderTextWatermark(on cgImage: CGImage, text: String, opacity: Double) -> CGImage? {
        let width = cgImage.width
        let height = cgImage.height
        guard let colorSpace = cgImage.colorSpace ?? CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(
                  data: nil,
                  width: width,
                  height: height,
                  bitsPerComponent: 8,
                  bytesPerRow: 0,
                  space: colorSpace,
                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
              ) else {
            return nil
        }

        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))

        let nsGraphicsCtx = NSGraphicsContext(cgContext: ctx, flipped: false)
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = nsGraphicsCtx

        let fontSize = max(18.0, CGFloat(min(width, height)) * 0.05)
        let font = NSFont.systemFont(ofSize: fontSize, weight: .bold)
        let shadow = NSShadow()
        shadow.shadowColor = NSColor.black.withAlphaComponent(opacity * 0.8)
        shadow.shadowBlurRadius = 4
        shadow.shadowOffset = NSSize(width: 1, height: -1)

        let attrs: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: NSColor.white.withAlphaComponent(opacity),
            .shadow: shadow
        ]
        let attrStr = NSAttributedString(string: text, attributes: attrs)
        let strSize = attrStr.size()
        let padding = max(16.0, fontSize * 0.7)
        let point = NSPoint(
            x: CGFloat(width) - strSize.width - padding,
            y: padding
        )
        attrStr.draw(at: point)

        NSGraphicsContext.restoreGraphicsState()
        return ctx.makeImage()
    }

    private static func flattenAlphaOnWhite(cgImage: CGImage) -> CGImage? {
        guard cgImage.alphaInfo != .none && cgImage.alphaInfo != .noneSkipFirst && cgImage.alphaInfo != .noneSkipLast else {
            return cgImage
        }
        let width = cgImage.width
        let height = cgImage.height
        guard let colorSpace = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(
                  data: nil,
                  width: width,
                  height: height,
                  bitsPerComponent: 8,
                  bytesPerRow: 0,
                  space: colorSpace,
                  bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
              ) else {
            return nil
        }
        ctx.setFillColor(NSColor.white.cgColor)
        ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))
        return ctx.makeImage()
    }

    private static func writeCGImage(
        _ cgImage: CGImage,
        utType: UTType,
        quality: Double,
        properties: CFDictionary?,
        to outputURL: URL
    ) throws {
        guard let dest = CGImageDestinationCreateWithURL(outputURL as CFURL, utType.identifier as CFString, 1, nil) else {
            throw ConverterError.failedToWriteOutput("Cannot initialize image encoder for \(utType.identifier)")
        }

        var optionsDict: [CFString: Any] = [:]
        if let properties = properties as? [CFString: Any] {
            for (k, v) in properties {
                optionsDict[k] = v
            }
        }
        optionsDict[kCGImageDestinationLossyCompressionQuality] = max(0.05, min(1.0, quality))

        CGImageDestinationAddImage(dest, cgImage, optionsDict as CFDictionary)
        guard CGImageDestinationFinalize(dest) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
    }

    private static func writeWithTargetSize(
        cgImage: CGImage,
        utType: UTType,
        targetBytes: Int,
        properties: CFDictionary?,
        to outputURL: URL
    ) throws {
        func encode(_ img: CGImage, quality: Double) -> Data? {
            autoreleasepool {
                let mutableData = NSMutableData()
                guard let dest = CGImageDestinationCreateWithData(mutableData, utType.identifier as CFString, 1, nil) else {
                    return nil
                }
                var optionsDict: [CFString: Any] = [:]
                if let properties = properties as? [CFString: Any] {
                    for (k, v) in properties { optionsDict[k] = v }
                }
                optionsDict[kCGImageDestinationLossyCompressionQuality] = quality
                CGImageDestinationAddImage(dest, img, optionsDict as CFDictionary)
                guard CGImageDestinationFinalize(dest) else { return nil }
                return mutableData as Data
            }
        }

        var working = cgImage
        var bestData: Data?

        // Progressively binary-search quality; if still larger than targetBytes, downscale cleanly.
        for _ in 0..<8 {
            var low = 0.15
            var high = 0.95
            var passBest: Data?

            for _ in 0..<7 {
                let mid = (low + high) / 2.0
                guard let data = encode(working, quality: mid) else { break }
                if data.count <= targetBytes {
                    passBest = data
                    low = mid
                } else {
                    if passBest == nil || data.count < passBest!.count {
                        passBest = data
                    }
                    high = mid
                }
            }

            if let passBest {
                if passBest.count <= targetBytes {
                    try passBest.write(to: outputURL, options: .atomic)
                    return
                }
                if bestData == nil || passBest.count < bestData!.count {
                    bestData = passBest
                }
            }

            let w = working.width
            let h = working.height
            guard max(w, h) > 320 else { break }
            let nextW = max(1, Int(Double(w) * 0.82))
            let nextH = max(1, Int(Double(h) * 0.82))
            let ci = CIImage(cgImage: working)
            let filter = CIFilter.lanczosScaleTransform()
            filter.inputImage = ci
            filter.scale = Float(Double(nextW) / Double(w))
            filter.aspectRatio = 1.0
            if let scaledCI = filter.outputImage,
               let scaledCG = ciContext.createCGImage(scaledCI, from: CGRect(x: 0, y: 0, width: nextW, height: nextH)) {
                working = flattenAlphaOnWhite(cgImage: scaledCG) ?? scaledCG
            } else {
                break
            }
        }

        if let floorData = encode(working, quality: 0.08),
           bestData == nil || floorData.count < bestData!.count {
            bestData = floorData
        }

        guard let finalData = bestData else {
            try writeCGImage(cgImage, utType: utType, quality: 0.5, properties: properties, to: outputURL)
            return
        }
        try finalData.write(to: outputURL, options: .atomic)
    }

    private static func writeSingleImagePDF(cgImage: CGImage, to outputURL: URL, stripMetadata: Bool) throws {
        let doc = PDFDocument()
        let nsImage = NSImage(cgImage: cgImage, size: NSSize(width: cgImage.width, height: cgImage.height))
        guard let page = PDFPage(image: nsImage) else {
            throw ConverterError.failedToWriteOutput("Failed to create PDF page.")
        }
        doc.insert(page, at: 0)
        if stripMetadata {
            doc.documentAttributes = [:]
        }
        guard doc.write(to: outputURL) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
    }

    private static func encodeWebP(cgImage: CGImage, outputURL: URL, quality: Double) async throws -> URL {
        let tempPNG = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString)
            .appendingPathExtension("png")
        defer { try? FileManager.default.removeItem(at: tempPNG) }
        try writeCGImage(cgImage, utType: .png, quality: 1.0, properties: nil, to: tempPNG)

        let qInt = Int(max(5, min(100, quality * 100)))
        if let cwebp = ExternalTools.shared.cwebpPath {
            _ = try await ExternalTools.shared.runProcess(
                executable: cwebp,
                arguments: ["-q", "\(qInt)", tempPNG.path, "-o", outputURL.path]
            )
            return outputURL
        } else if let ffmpeg = ExternalTools.shared.ffmpegPath {
            _ = try await ExternalTools.shared.runProcess(
                executable: ffmpeg,
                arguments: ["-y", "-i", tempPNG.path, "-c:v", "libwebp", "-quality", "\(qInt)", outputURL.path]
            )
            return outputURL
        }
        throw ConverterError.missingOptionalTool(
            tool: "cwebp / ffmpeg",
            brewFormula: "webp",
            purpose: "WebP encoding"
        )
    }

    private static func encodeAVIF(cgImage: CGImage, outputURL: URL, quality: Double) async throws -> URL {
        let tempPNG = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString)
            .appendingPathExtension("png")
        defer { try? FileManager.default.removeItem(at: tempPNG) }
        try writeCGImage(cgImage, utType: .png, quality: 1.0, properties: nil, to: tempPNG)

        guard let ffmpeg = ExternalTools.shared.ffmpegPath else {
            throw ConverterError.missingOptionalTool(
                tool: "ffmpeg",
                brewFormula: "ffmpeg",
                purpose: "AVIF encoding"
            )
        }
        let crf = Int(max(12, min(55, (1.0 - quality) * 50 + 10)))
        _ = try await ExternalTools.shared.runProcess(
            executable: ffmpeg,
            arguments: ["-y", "-i", tempPNG.path, "-c:v", "libaom-av1", "-still-picture", "1", "-crf", "\(crf)", outputURL.path]
        )
        return outputURL
    }
}
