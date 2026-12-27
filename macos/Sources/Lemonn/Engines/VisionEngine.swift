// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import CoreImage
import Foundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers
import Vision

struct VisionEngine {
    private static let ciContext = CIContext(options: [.useSoftwareRenderer: false])

    /// Removes background from a photo on-device using macOS 14+ Vision VNGenerateForegroundInstanceMaskRequest.
    static func removeBackground(inputURL: URL, outputURL: URL) async throws -> URL {
        try await Task.detached(priority: .userInitiated) {
            guard let source = CGImageSourceCreateWithURL(inputURL as CFURL, nil),
                  let cgImage = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
                throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
            }

            let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]
            let rawOrientation = (props?[kCGImagePropertyOrientation] as? UInt32).flatMap(CGImagePropertyOrientation.init(rawValue:)) ?? .up

            let request = VNGenerateForegroundInstanceMaskRequest()
            let handler = VNImageRequestHandler(cgImage: cgImage, orientation: rawOrientation, options: [:])
            try handler.perform([request])

            guard let result = request.results?.first, !result.allInstances.isEmpty else {
                throw ConverterError.failedToLoadInput("No foreground subject detected in \(inputURL.lastPathComponent).")
            }

            let maskedBuffer = try result.generateMaskedImage(
                ofInstances: result.allInstances,
                from: handler,
                croppedToInstancesExtent: false
            )
            let maskedCI = CIImage(cvPixelBuffer: maskedBuffer)
            guard let outCG = ciContext.createCGImage(maskedCI, from: maskedCI.extent) else {
                throw ConverterError.failedToWriteOutput("Could not render cutout image.")
            }

            guard let dest = CGImageDestinationCreateWithURL(outputURL as CFURL, UTType.png.identifier as CFString, 1, nil) else {
                throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
            }
            CGImageDestinationAddImage(dest, outCG, nil)
            guard CGImageDestinationFinalize(dest) else {
                throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
            }
            return outputURL
        }.value
    }

    /// On-device OCR extracting text from Images or scanned/multi-page PDFs.
    static func extractText(inputURL: URL) async throws -> String {
        try await Task.detached(priority: .userInitiated) {
            let category = FileCategory.detect(for: inputURL)
            if category == .pdf {
                guard let doc = PDFDocument(url: inputURL) else {
                    throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
                }
                var pageTexts: [String] = []
                for idx in 0..<doc.pageCount {
                    try autoreleasepool {
                        guard let page = doc.page(at: idx) else { return }
                        let embedded = (page.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        if !embedded.isEmpty {
                            pageTexts.append(embedded)
                            return
                        }
                        // Fallback to Vision OCR on rendered page image for scanned PDFs
                        let bounds = page.bounds(for: .mediaBox)
                        let scale: CGFloat = 2.0
                        let w = max(1, Int(bounds.width * scale))
                        let h = max(1, Int(bounds.height * scale))
                        guard let cs = CGColorSpace(name: CGColorSpace.sRGB),
                              let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: cs, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else {
                            return
                        }
                        ctx.setFillColor(NSColor.white.cgColor)
                        ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
                        ctx.scaleBy(x: scale, y: scale)
                        page.draw(with: .mediaBox, to: ctx)
                        if let cgPage = ctx.makeImage() {
                            let recognized = try recognizeText(in: cgPage, orientation: .up)
                            if !recognized.isEmpty {
                                pageTexts.append(recognized)
                            }
                        }
                    }
                }
                return pageTexts.joined(separator: "\n\n---\n\n")
            }

            guard let source = CGImageSourceCreateWithURL(inputURL as CFURL, nil),
                  let cgImage = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
                throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
            }
            let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]
            let orientation = (props?[kCGImagePropertyOrientation] as? UInt32).flatMap(CGImagePropertyOrientation.init(rawValue:)) ?? .up
            return try recognizeText(in: cgImage, orientation: orientation)
        }.value
    }

    private static func recognizeText(in cgImage: CGImage, orientation: CGImagePropertyOrientation) throws -> String {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        let handler = VNImageRequestHandler(cgImage: cgImage, orientation: orientation, options: [:])
        try handler.perform([request])
        let lines = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
        return lines.joined(separator: "\n")
    }

    /// Decodes QR codes / barcodes from an image using CoreImage CIDetector.
    static func decodeQRCodes(from inputURL: URL) throws -> [String] {
        guard let ciImage = CIImage(contentsOf: inputURL) else {
            throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
        }
        guard let detector = CIDetector(
            ofType: CIDetectorTypeQRCode,
            context: ciContext,
            options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]
        ) else {
            return []
        }
        let features = detector.features(in: ciImage)
        return features.compactMap { ($0 as? CIQRCodeFeature)?.messageString }
    }

    /// Stitches 2+ images into a clean square-cell grid PNG collage.
    static func createCollage(imageURLs: [URL], outputURL: URL) throws -> URL {
        let count = imageURLs.count
        guard count > 0 else {
            throw ConverterError.invalidParameter("No images selected for collage.")
        }
        let cols = Int(ceil(sqrt(Double(count))))
        let rows = Int(ceil(Double(count) / Double(cols)))
        let cellSize: CGFloat = 600
        let gap: CGFloat = 16
        let canvasW = Int(CGFloat(cols) * cellSize + CGFloat(cols + 1) * gap)
        let canvasH = Int(CGFloat(rows) * cellSize + CGFloat(rows + 1) * gap)

        guard let cs = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(
                  data: nil,
                  width: canvasW,
                  height: canvasH,
                  bitsPerComponent: 8,
                  bytesPerRow: 0,
                  space: cs,
                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
              ) else {
            throw ConverterError.failedToWriteOutput("Failed to create collage canvas.")
        }

        ctx.setFillColor(NSColor.white.cgColor)
        ctx.fill(CGRect(x: 0, y: 0, width: canvasW, height: canvasH))

        for (index, url) in imageURLs.enumerated() {
            autoreleasepool {
                guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                      let rawCG = CGImageSourceCreateImageAtIndex(source, 0, nil) else { return }
                let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]
                var ci = CIImage(cgImage: rawCG)
                if let orientVal = props?[kCGImagePropertyOrientation] as? Int32, orientVal != 1 {
                    ci = ci.oriented(forExifOrientation: orientVal)
                    if ci.extent.origin != .zero {
                        ci = ci.transformed(by: CGAffineTransform(translationX: -ci.extent.origin.x, y: -ci.extent.origin.y))
                    }
                }
                guard let cgImg = ciContext.createCGImage(ci, from: ci.extent) else { return }
                let col = index % cols
                let row = (rows - 1) - (index / cols) // Top-to-bottom ordering
                let x = gap + CGFloat(col) * (cellSize + gap)
                let y = gap + CGFloat(row) * (cellSize + gap)
                let cellRect = CGRect(x: x, y: y, width: cellSize, height: cellSize)

                // Aspect-fill crop inside each cell
                let imgW = CGFloat(cgImg.width)
                let imgH = CGFloat(cgImg.height)
                let fillScale = max(cellSize / max(imgW, 1), cellSize / max(imgH, 1))
                let drawW = imgW * fillScale
                let drawH = imgH * fillScale
                let drawRect = CGRect(
                    x: x + (cellSize - drawW) / 2,
                    y: y + (cellSize - drawH) / 2,
                    width: drawW,
                    height: drawH
                )
                ctx.saveGState()
                ctx.clip(to: cellRect)
                ctx.draw(cgImg, in: drawRect)
                ctx.restoreGState()
            }
        }

        guard let outCG = ctx.makeImage(),
              let dest = CGImageDestinationCreateWithURL(outputURL as CFURL, UTType.png.identifier as CFString, 1, nil) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        CGImageDestinationAddImage(dest, outCG, nil)
        guard CGImageDestinationFinalize(dest) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        return outputURL
    }
}
