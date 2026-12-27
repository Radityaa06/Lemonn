// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import Foundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers

struct PDFEngine {
    static func processSinglePDF(
        inputURL: URL,
        outputDirectory: URL,
        options: ConversionOptions
    ) async throws -> [URL] {
        guard let doc = PDFDocument(url: inputURL) else {
            throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
        }
        let baseName = inputURL.deletingPathExtension().lastPathComponent

        switch options.pdfAction {
        case .toImages:
            return try exportPagesAsImages(
                doc: doc,
                baseName: baseName,
                outputDirectory: outputDirectory,
                options: options
            )

        case .toTXT:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "", fileExtension: "txt",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            let text = extractFullText(from: doc)
            try text.write(to: outURL, atomically: true, encoding: .utf8)
            return [outURL]

        case .toMarkdown:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "", fileExtension: "md",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            var sections: [String] = []
            for i in 0..<doc.pageCount {
                let pageText = (doc.page(at: i)?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                sections.append("## Page \(i + 1)\n\n\(pageText.isEmpty ? "_(no extractable text)_" : pageText)")
            }
            try sections.joined(separator: "\n\n---\n\n").write(to: outURL, atomically: true, encoding: .utf8)
            return [outURL]

        case .toHTML:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "", fileExtension: "html",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            try buildHTMLFromPDF(doc: doc, title: baseName).write(to: outURL, atomically: true, encoding: .utf8)
            return [outURL]

        case .toRTF:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "", fileExtension: "rtf",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            let tmpHTML = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension("html")
            defer { try? FileManager.default.removeItem(at: tmpHTML) }
            try buildHTMLFromPDF(doc: doc, title: baseName).write(to: tmpHTML, atomically: true, encoding: .utf8)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/textutil",
                arguments: ["-convert", "rtf", tmpHTML.path, "-output", outURL.path]
            )
            return [outURL]

        case .toDOCX:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "", fileExtension: "docx",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            let tmpHTML = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension("html")
            defer { try? FileManager.default.removeItem(at: tmpHTML) }
            try buildHTMLFromPDF(doc: doc, title: baseName).write(to: tmpHTML, atomically: true, encoding: .utf8)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/textutil",
                arguments: ["-convert", "docx", tmpHTML.path, "-output", outURL.path]
            )
            return [outURL]

        case .grayscale:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "_gray", fileExtension: "pdf",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            try compressPDF(doc: doc, to: outURL, dpi: options.pdfRenderDPI, quality: 0.85, grayscale: true)
            return [outURL]

        case .reversePages:
            let reversed = PDFDocument()
            for idx in stride(from: doc.pageCount - 1, through: 0, by: -1) {
                if let page = doc.page(at: idx) {
                    reversed.insert(page, at: reversed.pageCount)
                }
            }
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName, suffix: "_reversed", fileExtension: "pdf",
                directory: outputDirectory, overwrite: options.overwriteExisting
            )
            guard reversed.write(to: outURL) else {
                throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
            }
            return [outURL]

        case .merge:
            // Handled at batch level by ConversionCoordinator; fallback copies cleaned single PDF
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_merged",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            guard doc.write(to: outURL) else {
                throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
            }
            return [outURL]

        case .splitAll:
            var outputs: [URL] = []
            for idx in 0..<doc.pageCount {
                guard let page = doc.page(at: idx) else { continue }
                let singleDoc = PDFDocument()
                singleDoc.insert(page, at: 0)
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: "\(baseName)_page_\(idx + 1)",
                    suffix: "",
                    fileExtension: "pdf",
                    directory: outputDirectory,
                    overwrite: options.overwriteExisting
                )
                guard singleDoc.write(to: outURL) else {
                    throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
                }
                outputs.append(outURL)
            }
            return outputs

        case .extractRange:
            let indices = try parsePageRange(options.pdfPageRange, maxPages: doc.pageCount)
            let newDoc = PDFDocument()
            for (insertIdx, pageIndex) in indices.enumerated() {
                if let page = doc.page(at: pageIndex) {
                    newDoc.insert(page, at: insertIdx)
                }
            }
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_pages",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            guard newDoc.write(to: outURL) else {
                throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
            }
            return [outURL]

        case .compress:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_compressed",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            try smartCompressPDF(inputURL: inputURL, doc: doc, to: outURL, dpi: options.pdfRenderDPI, quality: options.pdfCompressionQuality)
            return [outURL]

        case .rotate:
            for idx in 0..<doc.pageCount {
                if let page = doc.page(at: idx) {
                    page.rotation = ((page.rotation + options.pdfRotationDegrees) % 360 + 360) % 360
                }
            }
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_rotated",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            guard doc.write(to: outURL) else {
                throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
            }
            return [outURL]

        case .watermark:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_watermarked",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            try addTextWatermark(doc: doc, text: options.pdfWatermarkText, to: outURL)
            return [outURL]

        case .stripMetadata:
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: "_clean",
                fileExtension: "pdf",
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            doc.documentAttributes = [:]
            guard doc.write(to: outURL) else {
                throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
            }
            return [outURL]
        }
    }

    static func mergePDFs(inputURLs: [URL], outputURL: URL) throws -> URL {
        let merged = PDFDocument()
        for url in inputURLs {
            guard let doc = PDFDocument(url: url) else {
                throw ConverterError.failedToLoadInput(url.lastPathComponent)
            }
            for i in 0..<doc.pageCount {
                if let page = doc.page(at: i) {
                    merged.insert(page, at: merged.pageCount)
                }
            }
        }
        guard merged.pageCount > 0 else {
            throw ConverterError.failedToWriteOutput("Merged PDF has no pages.")
        }
        guard merged.write(to: outputURL) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        return outputURL
    }

    private static func extractFullText(from doc: PDFDocument) -> String {
        var pages: [String] = []
        for i in 0..<doc.pageCount {
            if let s = doc.page(at: i)?.string, !s.isEmpty {
                pages.append(s)
            }
        }
        return pages.joined(separator: "\n\n")
    }

    private static func buildHTMLFromPDF(doc: PDFDocument, title: String) -> String {
        func esc(_ s: String) -> String {
            s.replacingOccurrences(of: "&", with: "&amp;")
                .replacingOccurrences(of: "<", with: "&lt;")
                .replacingOccurrences(of: ">", with: "&gt;")
        }
        var body: [String] = []
        for i in 0..<doc.pageCount {
            let txt = (doc.page(at: i)?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            body.append("<section><h2>Page \(i + 1)</h2><pre style=\"white-space:pre-wrap;font-family:-apple-system,sans-serif;\">\(esc(txt))</pre></section>")
        }
        return "<!doctype html><html><head><meta charset=\"utf-8\"><title>\(esc(title))</title><style>body{font-family:-apple-system,sans-serif;line-height:1.5;margin:32px;color:#1d1d1f;}h2{border-bottom:1px solid #e5e5ea;padding-bottom:4px;}section{margin-bottom:24px;}</style></head><body>\(body.joined(separator: "\n"))</body></html>"
    }

    private static func exportPagesAsImages(
        doc: PDFDocument,
        baseName: String,
        outputDirectory: URL,
        options: ConversionOptions
    ) throws -> [URL] {
        var outputs: [URL] = []
        let targetFormat = options.pdfImageFormat == .pdf ? .png : options.pdfImageFormat
        let utType = targetFormat.utType ?? .png
        let scale = max(72.0, options.pdfRenderDPI) / 72.0

        for i in 0..<doc.pageCount {
            try autoreleasepool {
                guard let page = doc.page(at: i) else { return }
                let rawBounds = page.bounds(for: .mediaBox)
                let rot = ((page.rotation % 360) + 360) % 360
                let bounds = (rot == 90 || rot == 270)
                    ? CGRect(x: 0, y: 0, width: rawBounds.height, height: rawBounds.width)
                    : CGRect(x: 0, y: 0, width: rawBounds.width, height: rawBounds.height)
                let pixelW = max(1, Int(bounds.width * scale))
                let pixelH = max(1, Int(bounds.height * scale))

                guard let colorSpace = CGColorSpace(name: CGColorSpace.sRGB),
                      let ctx = CGContext(
                          data: nil,
                          width: pixelW,
                          height: pixelH,
                          bitsPerComponent: 8,
                          bytesPerRow: 0,
                          space: colorSpace,
                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
                      ) else {
                    return
                }

                ctx.setFillColor(NSColor.white.cgColor)
                ctx.fill(CGRect(x: 0, y: 0, width: pixelW, height: pixelH))
                ctx.scaleBy(x: scale, y: scale)
                page.draw(with: .mediaBox, to: ctx)

                guard let cgImg = ctx.makeImage() else { return }
                let finalImg: CGImage
                if targetFormat == .jpeg || targetFormat == .bmp {
                    finalImg = cgImg // Already rendered over opaque white background
                } else {
                    finalImg = cgImg
                }
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: "\(baseName)_p\(i + 1)",
                    suffix: "",
                    fileExtension: targetFormat.fileExtension,
                    directory: outputDirectory,
                    overwrite: options.overwriteExisting
                )

                guard let dest = CGImageDestinationCreateWithURL(outURL as CFURL, utType.identifier as CFString, 1, nil) else {
                    throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
                }
                let props: [CFString: Any] = [
                    kCGImageDestinationLossyCompressionQuality: options.imageQuality
                ]
                CGImageDestinationAddImage(dest, finalImg, props as CFDictionary)
                guard CGImageDestinationFinalize(dest) else {
                    throw ConverterError.failedToWriteOutput(outURL.lastPathComponent)
                }
                outputs.append(outURL)
            }
        }
        return outputs
    }

    /// Multi-strategy smallest-wins PDF compressor: tries vector-preserving compression first,
    /// then downsampled JPEG-in-PDF (handles scanned/image PDFs), and never inflates past original size.
    private static func smartCompressPDF(
        inputURL: URL,
        doc: PDFDocument,
        to outputURL: URL,
        dpi: Double,
        quality: Double
    ) throws {
        let fm = FileManager.default
        let origSize = ((try? fm.attributesOfItem(atPath: inputURL.path))?[.size] as? Int64) ?? Int64.max
        let tmpDir = fm.temporaryDirectory.appendingPathComponent("LemonnPDFCompress-\(UUID().uuidString)", isDirectory: true)
        try fm.createDirectory(at: tmpDir, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: tmpDir) }

        var candidates: [(url: URL, size: Int64)] = []

        // 1. Optional Ghostscript ebook preset (preserves crisp vector text + shrinks embedded images)
        let gsPaths = ["/opt/homebrew/bin/gs", "/usr/local/bin/gs", "/usr/bin/gs"]
        if let gs = gsPaths.first(where: { fm.isExecutableFile(atPath: $0) }) {
            let gsOut = tmpDir.appendingPathComponent("gs.pdf")
            let proc = Process()
            proc.executableURL = URL(fileURLWithPath: gs)
            proc.arguments = [
                "-sDEVICE=pdfwrite", "-dCompatibilityLevel=1.4",
                "-dPDFSETTINGS=/ebook", "-dNOPAUSE", "-dQUIET", "-dBATCH",
                "-sOutputFile=\(gsOut.path)", inputURL.path
            ]
            if (try? proc.run()) != nil {
                proc.waitUntilExit()
                if proc.terminationStatus == 0,
                   let sz = (try? fm.attributesOfItem(atPath: gsOut.path))?[.size] as? Int64,
                   sz > 0, PDFDocument(url: gsOut)?.pageCount == doc.pageCount {
                    candidates.append((gsOut, sz))
                }
            }
        }

        // 2. Native JPEG-in-PDF downsampled re-encode (adaptive DPI + quality)
        let effDPI = max(72.0, min(144.0, dpi > 144.0 ? 120.0 : dpi))
        let effQuality = max(0.25, min(0.75, quality))
        let rasterOut = tmpDir.appendingPathComponent("raster.pdf")
        if (try? compressPDF(doc: doc, to: rasterOut, dpi: effDPI, quality: effQuality, grayscale: false)) != nil,
           let sz = (try? fm.attributesOfItem(atPath: rasterOut.path))?[.size] as? Int64,
           sz > 0 {
            candidates.append((rasterOut, sz))
        }

        // 3. Aggressive second pass if first pass didn't shrink enough
        let bestSoFar = candidates.map(\.size).min() ?? Int64.max
        if bestSoFar >= Int64(Double(origSize) * 0.90) {
            let smallOut = tmpDir.appendingPathComponent("raster_small.pdf")
            if (try? compressPDF(doc: doc, to: smallOut, dpi: 96.0, quality: 0.42, grayscale: false)) != nil,
               let sz = (try? fm.attributesOfItem(atPath: smallOut.path))?[.size] as? Int64,
               sz > 0 {
                candidates.append((smallOut, sz))
            }
        }

        // Pick smallest valid candidate that actually beats original size; otherwise preserve original cleanly.
        if fm.fileExists(atPath: outputURL.path) {
            try? fm.removeItem(at: outputURL)
        }
        if let winner = candidates.min(by: { $0.size < $1.size }), winner.size < origSize {
            try fm.copyItem(at: winner.url, to: outputURL)
        } else {
            try fm.copyItem(at: inputURL, to: outputURL)
        }
    }

    private static func compressPDF(doc: PDFDocument, to outputURL: URL, dpi: Double, quality: Double, grayscale: Bool = false) throws {
        let scale = max(72.0, min(200.0, dpi)) / 72.0
        guard let consumer = CGDataConsumer(url: outputURL as CFURL) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        var mediaBox = CGRect(x: 0, y: 0, width: 612, height: 792)
        guard let pdfCtx = CGContext(consumer: consumer, mediaBox: &mediaBox, nil) else {
            throw ConverterError.failedToWriteOutput("Failed to create PDF context.")
        }

        for i in 0..<doc.pageCount {
            autoreleasepool {
                guard let page = doc.page(at: i) else { return }
                let rawBounds = page.bounds(for: .mediaBox)
                let rot = ((page.rotation % 360) + 360) % 360
                var pageBounds = (rot == 90 || rot == 270)
                    ? CGRect(x: 0, y: 0, width: rawBounds.height, height: rawBounds.width)
                    : CGRect(x: 0, y: 0, width: rawBounds.width, height: rawBounds.height)
                let pxW = max(1, Int(pageBounds.width * scale))
                let pxH = max(1, Int(pageBounds.height * scale))

                let colorSpace: CGColorSpace? = grayscale
                    ? CGColorSpace(name: CGColorSpace.linearGray)
                    : CGColorSpace(name: CGColorSpace.sRGB)
                let bitmapInfo: UInt32 = grayscale
                    ? CGImageAlphaInfo.none.rawValue
                    : CGImageAlphaInfo.noneSkipLast.rawValue

                guard let colorSpace,
                      let bitmapCtx = CGContext(
                          data: nil,
                          width: pxW,
                          height: pxH,
                          bitsPerComponent: 8,
                          bytesPerRow: 0,
                          space: colorSpace,
                          bitmapInfo: bitmapInfo
                      ) else { return }

                bitmapCtx.setFillColor(grayscale ? CGColor(gray: 1.0, alpha: 1.0) : NSColor.white.cgColor)
                bitmapCtx.fill(CGRect(x: 0, y: 0, width: pxW, height: pxH))
                bitmapCtx.scaleBy(x: scale, y: scale)
                // PDFPage.draw(with:to:) applies page.rotation automatically; only pageBounds needed swapping.
                page.draw(with: .mediaBox, to: bitmapCtx)

                guard let raster = bitmapCtx.makeImage() else { return }
                let jpegData = NSMutableData()
                if let imgDest = CGImageDestinationCreateWithData(jpegData, UTType.jpeg.identifier as CFString, 1, nil) {
                    CGImageDestinationAddImage(
                        imgDest,
                        raster,
                        [kCGImageDestinationLossyCompressionQuality: max(0.15, min(0.92, quality))] as CFDictionary
                    )
                    CGImageDestinationFinalize(imgDest)
                }

                if let dataProvider = CGDataProvider(data: jpegData),
                   let compressedCG = CGImage(
                       jpegDataProviderSource: dataProvider,
                       decode: nil,
                       shouldInterpolate: true,
                       intent: .defaultIntent
                   ) {
                    let pageInfo: [CFString: Any] = [
                        kCGPDFContextMediaBox: Data(bytes: &pageBounds, count: MemoryLayout<CGRect>.size)
                    ]
                    pdfCtx.beginPDFPage(pageInfo as CFDictionary)
                    pdfCtx.draw(compressedCG, in: pageBounds)
                    pdfCtx.endPDFPage()
                }
            }
        }
        pdfCtx.closePDF()
    }

    private static func addTextWatermark(doc: PDFDocument, text: String, to outputURL: URL) throws {
        guard let consumer = CGDataConsumer(url: outputURL as CFURL) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        var defaultBox = CGRect(x: 0, y: 0, width: 612, height: 792)
        guard let pdfCtx = CGContext(consumer: consumer, mediaBox: &defaultBox, nil) else {
            throw ConverterError.failedToWriteOutput("Could not create watermark PDF context.")
        }

        let cleanText = text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "CONFIDENTIAL" : text
        for i in 0..<doc.pageCount {
            guard let page = doc.page(at: i) else { continue }
            var box = page.bounds(for: .mediaBox)
            let info: [CFString: Any] = [
                kCGPDFContextMediaBox: Data(bytes: &box, count: MemoryLayout<CGRect>.size)
            ]
            pdfCtx.beginPDFPage(info as CFDictionary)
            page.draw(with: .mediaBox, to: pdfCtx)

            pdfCtx.saveGState()
            let nsCtx = NSGraphicsContext(cgContext: pdfCtx, flipped: false)
            NSGraphicsContext.saveGraphicsState()
            NSGraphicsContext.current = nsCtx

            let fontSize = max(24.0, min(box.width, box.height) * 0.08)
            let attrs: [NSAttributedString.Key: Any] = [
                .font: NSFont.systemFont(ofSize: fontSize, weight: .bold),
                .foregroundColor: NSColor.systemOrange.withAlphaComponent(0.28)
            ]
            let attrStr = NSAttributedString(string: cleanText, attributes: attrs)
            let strSize = attrStr.size()

            pdfCtx.translateBy(x: box.midX, y: box.midY)
            pdfCtx.rotate(by: .pi / 6.0)
            attrStr.draw(at: NSPoint(x: -strSize.width / 2, y: -strSize.height / 2))

            NSGraphicsContext.restoreGraphicsState()
            pdfCtx.restoreGState()
            pdfCtx.endPDFPage()
        }
        pdfCtx.closePDF()
    }

    static func parsePageRange(_ rangeString: String, maxPages: Int) throws -> [Int] {
        guard maxPages > 0 else {
            throw ConverterError.invalidParameter("PDF has 0 pages.")
        }
        let parts = rangeString.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
        var result: [Int] = []
        for part in parts where !part.isEmpty {
            if part.contains("-") {
                let bounds = part.split(separator: "-").map { $0.trimmingCharacters(in: .whitespaces) }
                guard bounds.count == 2,
                      let start = Int(bounds[0]),
                      let end = Int(bounds[1]),
                      start >= 1, end >= start, end <= maxPages else {
                    throw ConverterError.invalidParameter("Invalid page range '\(part)' (valid: 1-\(maxPages))")
                }
                for p in start...end {
                    result.append(p - 1)
                }
            } else {
                guard let single = Int(part), single >= 1, single <= maxPages else {
                    throw ConverterError.invalidParameter("Invalid page '\(part)' (valid: 1-\(maxPages))")
                }
                result.append(single - 1)
            }
        }
        if result.isEmpty {
            throw ConverterError.invalidParameter("Page range cannot be empty.")
        }
        return result
    }
}
