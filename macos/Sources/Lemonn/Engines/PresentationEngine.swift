// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import CoreGraphics
import Foundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers

enum SlidesActionMode: String, CaseIterable, Identifiable, Codable {
    case convert = "Convert Format"
    case slidesToPNG = "Slides to PNG ZIP"
    case extractMedia = "Extract Embedded Media"
    case compressDeck = "Compress PPTX Deck"
    case speakerNotes = "Extract Speaker Notes"
    case stripMetadata = "Strip Deck Metadata"

    var id: String { rawValue }

    var defaultSuffix: String {
        switch self {
        case .convert: return "_converted"
        case .slidesToPNG: return "_slides"
        case .extractMedia: return "_media"
        case .compressDeck: return "_compressed"
        case .speakerNotes: return "_notes"
        case .stripMetadata: return "_clean"
        }
    }

    var fileExtension: String {
        switch self {
        case .convert: return "pdf"
        case .slidesToPNG: return "zip"
        case .extractMedia: return "zip"
        case .compressDeck: return "pptx"
        case .speakerNotes: return "md"
        case .stripMetadata: return "pptx"
        }
    }
}

/// Built-in pure-Swift presentation powerhouse suite for `.pptx` & `.ppt`:
/// - Slides -> HD PNG images (ZIP)
/// - Extract embedded media -> ZIP
/// - Smart compress oversized embedded images inside `.pptx` (lossless-safe same-extension replacement)
/// - Extract speaker notes -> Markdown
/// - Strip author/company/comments metadata -> clean `.pptx`
struct PresentationEngine {
    static let presentationExtensions: Set<String> = ["ppt", "pptx", "odp", "key"]

    static func isPresentation(_ url: URL) -> Bool {
        presentationExtensions.contains(url.pathExtension.lowercased())
    }

    static func process(
        inputURL: URL,
        outputDirectory: URL,
        options: ConversionOptions
    ) async throws -> URL {
        let baseName = inputURL.deletingPathExtension().lastPathComponent
        let action = options.slidesAction
        let suffix = options.filenameSuffix == "_converted" ? action.defaultSuffix : options.filenameSuffix
        let outURL = ExternalTools.makeUniqueOutputURL(
            baseName: baseName,
            suffix: suffix,
            fileExtension: action.fileExtension,
            directory: outputDirectory,
            overwrite: options.overwriteExisting
        )

        switch action {
        case .convert:
            let convOut = ExternalTools.makeUniqueOutputURL(
                baseName: baseName,
                suffix: options.filenameSuffix,
                fileExtension: options.documentFormat.fileExtension,
                directory: outputDirectory,
                overwrite: options.overwriteExisting
            )
            return try await DocumentEngine.convert(
                inputURL: inputURL,
                outputURL: convOut,
                targetFormat: options.documentFormat
            )

        case .slidesToPNG:
            return try await exportSlidesToPNGZip(inputURL: inputURL, outputURL: outURL, maxWidth: 1920)

        case .extractMedia:
            return try await extractEmbeddedMediaZip(inputURL: inputURL, outputURL: outURL)

        case .compressDeck:
            return try await compressPptxDeck(inputURL: inputURL, outputURL: outURL, maxImageSide: 1600, jpegQuality: 0.68)

        case .speakerNotes:
            return try await extractSpeakerNotes(inputURL: inputURL, outputURL: outURL)

        case .stripMetadata:
            return try await stripDeckMetadata(inputURL: inputURL, outputURL: outURL)
        }
    }

    // MARK: - 1. Slides -> HD PNG ZIP (renders via LibreOffice PDF when installed, else built-in pure-Swift deck)

    static func exportSlidesToPNGZip(
        inputURL: URL,
        outputURL: URL,
        maxWidth: CGFloat = 1920
    ) async throws -> URL {
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_slides_png_\(UUID().uuidString)", isDirectory: true)
        let imgDir = workDir.appendingPathComponent("slides", isDirectory: true)
        try FileManager.default.createDirectory(at: imgDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        let tempPDF = workDir.appendingPathComponent("deck.pdf")
        _ = try await DocumentEngine.convert(inputURL: inputURL, outputURL: tempPDF, targetFormat: .pdf)

        guard let pdfDoc = PDFDocument(url: tempPDF), pdfDoc.pageCount > 0 else {
            throw ConverterError.failedToLoadInput("Could not render presentation pages to PNG.")
        }

        let base = inputURL.deletingPathExtension().lastPathComponent
        for i in 0..<pdfDoc.pageCount {
            guard let page = pdfDoc.page(at: i) else { continue }
            let pageBounds = page.bounds(for: .mediaBox)
            let scale = min(3.0, max(1.0, maxWidth / max(1, pageBounds.width)))
            let width = max(1, Int((pageBounds.width * scale).rounded()))
            let height = max(1, Int((pageBounds.height * scale).rounded()))

            let colorSpace = CGColorSpaceCreateDeviceRGB()
            guard let ctx = CGContext(
                data: nil,
                width: width,
                height: height,
                bitsPerComponent: 8,
                bytesPerRow: 0,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { continue }

            ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
            ctx.scaleBy(x: scale, y: scale)
            page.draw(with: .mediaBox, to: ctx)

            guard let cgImg = ctx.makeImage() else { continue }
            let fileName = String(format: "%@_slide_%02d.png", base, i + 1)
            let pngURL = imgDir.appendingPathComponent(fileName)
            guard let dest = CGImageDestinationCreateWithURL(pngURL as CFURL, UTType.png.identifier as CFString, 1, nil) else { continue }
            CGImageDestinationAddImage(dest, cgImg, nil)
            CGImageDestinationFinalize(dest)
        }

        try await zipDirectoryContents(sourceDir: imgDir, outputZipURL: outputURL)
        return outputURL
    }

    // MARK: - 2. Extract Embedded Media -> ZIP

    static func extractEmbeddedMediaZip(inputURL: URL, outputURL: URL) async throws -> URL {
        let ext = inputURL.pathExtension.lowercased()
        guard ext == "pptx" else {
            throw ConverterError.unsupportedFormat("Extracting embedded media requires .pptx (found .\(ext)).")
        }
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_ppt_media_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        try await unzip(inputURL: inputURL, to: workDir)
        let mediaDir = workDir.appendingPathComponent("ppt/media", isDirectory: true)
        let fm = FileManager.default
        guard fm.fileExists(atPath: mediaDir.path) else {
            throw ConverterError.failedToLoadInput("No embedded media files found inside this presentation.")
        }
        let items = try fm.contentsOfDirectory(at: mediaDir, includingPropertiesForKeys: nil)
            .filter { !$0.lastPathComponent.hasPrefix(".") }
        guard !items.isEmpty else {
            throw ConverterError.failedToLoadInput("This presentation contains no embedded photos, audio, or graphics.")
        }

        try await zipDirectoryContents(sourceDir: mediaDir, outputZipURL: outputURL)
        return outputURL
    }

    // MARK: - 3. Smart Compress PPTX Deck (downscales/recompresses oversized ppt/media images safely)

    static func compressPptxDeck(
        inputURL: URL,
        outputURL: URL,
        maxImageSide: CGFloat = 1600,
        jpegQuality: CGFloat = 0.68
    ) async throws -> URL {
        let ext = inputURL.pathExtension.lowercased()
        guard ext == "pptx" else {
            throw ConverterError.unsupportedFormat("Deck compression supports .pptx archives (found .\(ext)).")
        }
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_ppt_comp_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        try await unzip(inputURL: inputURL, to: workDir)
        let mediaDir = workDir.appendingPathComponent("ppt/media", isDirectory: true)
        let fm = FileManager.default

        if fm.fileExists(atPath: mediaDir.path) {
            let mediaFiles = try fm.contentsOfDirectory(at: mediaDir, includingPropertiesForKeys: [.fileSizeKey])
            for imgURL in mediaFiles {
                let fExt = imgURL.pathExtension.lowercased()
                guard ["jpg", "jpeg", "png", "tif", "tiff", "bmp"].contains(fExt) else { continue }
                let origSize = (try? imgURL.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                guard origSize > 16_384 else { continue } // leave tiny icons untouched

                guard let src = CGImageSourceCreateWithURL(imgURL as CFURL, nil),
                      let cgImg = CGImageSourceCreateImageAtIndex(src, 0, nil) else { continue }

                let largest = CGFloat(max(cgImg.width, cgImg.height))
                let outImage: CGImage
                if largest > maxImageSide {
                    let scale = maxImageSide / largest
                    let nw = max(1, Int((CGFloat(cgImg.width) * scale).rounded()))
                    let nh = max(1, Int((CGFloat(cgImg.height) * scale).rounded()))
                    if let ctx = CGContext(
                        data: nil, width: nw, height: nh,
                        bitsPerComponent: 8, bytesPerRow: 0,
                        space: CGColorSpaceCreateDeviceRGB(),
                        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
                    ) {
                        ctx.interpolationQuality = .high
                        ctx.draw(cgImg, in: CGRect(x: 0, y: 0, width: nw, height: nh))
                        outImage = ctx.makeImage() ?? cgImg
                    } else {
                        outImage = cgImg
                    }
                } else {
                    outImage = cgImg
                }

                // Always keep exact same extension so PPTX XML relationships remain 100% valid
                let targetType: String
                let props: CFDictionary
                switch fExt {
                case "jpg", "jpeg":
                    targetType = UTType.jpeg.identifier
                    props = [kCGImageDestinationLossyCompressionQuality: jpegQuality] as CFDictionary
                case "png":
                    targetType = UTType.png.identifier
                    props = [:] as CFDictionary
                case "tif", "tiff":
                    targetType = UTType.tiff.identifier
                    props = [:] as CFDictionary
                default:
                    targetType = UTType.bmp.identifier
                    props = [:] as CFDictionary
                }

                let dataBuf = NSMutableData()
                guard let dest = CGImageDestinationCreateWithData(dataBuf, targetType as CFString, 1, nil) else { continue }
                CGImageDestinationAddImage(dest, outImage, props)
                if CGImageDestinationFinalize(dest), dataBuf.length > 0, dataBuf.length < origSize {
                    try? (dataBuf as Data).write(to: imgURL)
                }
            }
        }

        try await zipDirectoryContents(sourceDir: workDir, outputZipURL: outputURL)
        return outputURL
    }

    // MARK: - 4. Extract Speaker Notes -> Markdown

    static func extractSpeakerNotes(inputURL: URL, outputURL: URL) async throws -> URL {
        let ext = inputURL.pathExtension.lowercased()
        guard ext == "pptx" else {
            throw ConverterError.unsupportedFormat("Speaker notes extraction requires .pptx (found .\(ext)).")
        }
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_ppt_notes_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        try await unzip(inputURL: inputURL, to: workDir)
        let title = inputURL.deletingPathExtension().lastPathComponent
        let notesDir = workDir.appendingPathComponent("ppt/notesSlides", isDirectory: true)
        let fm = FileManager.default

        var sections: [String] = ["# Speaker Notes: \(title)", ""]
        var foundNotes = 0

        if fm.fileExists(atPath: notesDir.path) {
            let noteFiles = try fm.contentsOfDirectory(at: notesDir, includingPropertiesForKeys: nil)
                .filter { $0.pathExtension.lowercased() == "xml" && $0.lastPathComponent.lowercased().hasPrefix("notesslide") }
                .sorted { a, b in
                    let na = Int(a.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? 0
                    let nb = Int(b.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? 0
                    return na < nb
                }

            for fileURL in noteFiles {
                let num = Int(fileURL.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? 1
                let data = try Data(contentsOf: fileURL)
                let lines = SlideXMLParagraphParser(data: data).parse().filter { line in
                    let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
                    return !t.isEmpty && Int(t) == nil
                }
                if !lines.isEmpty {
                    foundNotes += 1
                    sections.append("## Slide \(num)")
                    for line in lines {
                        sections.append(line)
                    }
                    sections.append("")
                }
            }
        }

        if foundNotes == 0 {
            sections.append("_No speaker notes were found in this presentation._")
        }

        try sections.joined(separator: "\n").write(to: outputURL, atomically: true, encoding: .utf8)
        return outputURL
    }

    // MARK: - 5. Strip Deck Metadata (author, company, timestamps, comments) -> clean .pptx

    static func stripDeckMetadata(inputURL: URL, outputURL: URL) async throws -> URL {
        let ext = inputURL.pathExtension.lowercased()
        guard ext == "pptx" else {
            throw ConverterError.unsupportedFormat("Metadata cleaning supports .pptx archives (found .\(ext)).")
        }
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_ppt_meta_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        try await unzip(inputURL: inputURL, to: workDir)
        let fm = FileManager.default

        // Scrub sensitive fields inside docProps/core.xml
        let coreURL = workDir.appendingPathComponent("docProps/core.xml")
        if var coreXML = try? String(contentsOf: coreURL, encoding: .utf8) {
            for tag in ["dc:creator", "cp:lastModifiedBy", "cp:keywords", "dc:description", "cp:category", "dc:subject", "dc:title"] {
                coreXML = blankXMLTag(coreXML, tag: tag)
            }
            try coreXML.write(to: coreURL, atomically: true, encoding: .utf8)
        }

        // Scrub company / manager inside docProps/app.xml
        let appURL = workDir.appendingPathComponent("docProps/app.xml")
        if var appXML = try? String(contentsOf: appURL, encoding: .utf8) {
            for tag in ["Company", "Manager"] {
                appXML = blankXMLTag(appXML, tag: tag)
            }
            try appXML.write(to: appURL, atomically: true, encoding: .utf8)
        }

        // Remove slide comment XMLs safely (leave relationships cleanly non-crashing)
        let commentsDir = workDir.appendingPathComponent("ppt/comments", isDirectory: true)
        if fm.fileExists(atPath: commentsDir.path),
           let commentFiles = try? fm.contentsOfDirectory(at: commentsDir, includingPropertiesForKeys: nil) {
            for cFile in commentFiles where cFile.pathExtension.lowercased() == "xml" {
                let emptyComments = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:cmLst xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"/>
                """
                try? emptyComments.write(to: cFile, atomically: true, encoding: .utf8)
            }
        }

        try await zipDirectoryContents(sourceDir: workDir, outputZipURL: outputURL)
        return outputURL
    }

    // MARK: - Helpers

    private static func blankXMLTag(_ xml: String, tag: String) -> String {
        let pattern = "<\(NSRegularExpression.escapedPattern(for: tag))([^>]*)>.*?</\(NSRegularExpression.escapedPattern(for: tag))>"
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.dotMatchesLineSeparators]) else {
            return xml
        }
        return regex.stringByReplacingMatches(
            in: xml,
            range: NSRange(xml.startIndex..., in: xml),
            withTemplate: "<\(tag)$1></\(tag)>"
        )
    }

    private static func unzip(inputURL: URL, to dir: URL) async throws {
        _ = try await ExternalTools.shared.runProcess(
            executable: "/usr/bin/unzip",
            arguments: ["-q", "-o", inputURL.path, "-d", dir.path]
        )
    }

    private static func zipDirectoryContents(sourceDir: URL, outputZipURL: URL) async throws {
        try? FileManager.default.removeItem(at: outputZipURL)
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/usr/bin/zip")
        proc.currentDirectoryURL = sourceDir
        proc.arguments = ["-rq", outputZipURL.path, "."]
        let stderrPipe = Pipe()
        proc.standardError = stderrPipe
        try proc.run()
        proc.waitUntilExit()
        guard proc.terminationStatus == 0 else {
            let errData = stderrPipe.fileHandleForReading.readDataToEndOfFile()
            let errText = String(data: errData, encoding: .utf8) ?? "zip failed"
            throw ConverterError.processFailed(command: "/usr/bin/zip", stderr: errText)
        }
    }
}
