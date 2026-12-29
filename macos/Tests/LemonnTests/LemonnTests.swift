// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import AVFoundation
import CoreVideo
import Foundation
import PDFKit
import Testing
@testable import Lemonn

struct LemonnTests {
    private func makeTempDir() throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("LemonnTests_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func createSamplePNG(at url: URL, width: Int, height: Int) throws {
        guard let rep = NSBitmapImageRep(
            bitmapDataPlanes: nil,
            pixelsWide: width,
            pixelsHigh: height,
            bitsPerSample: 8,
            samplesPerPixel: 4,
            hasAlpha: true,
            isPlanar: false,
            colorSpaceName: .deviceRGB,
            bytesPerRow: 0,
            bitsPerPixel: 0
        ) else {
            throw NSError(domain: "Test", code: 1)
        }
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
        NSColor.systemOrange.setFill()
        NSBezierPath(rect: NSRect(x: 0, y: 0, width: width, height: height)).fill()
        NSGraphicsContext.restoreGraphicsState()

        guard let data = rep.representation(using: .png, properties: [:]) else {
            throw NSError(domain: "Test", code: 2)
        }
        try data.write(to: url)
    }

    @Test func fileCategoryDetection() {
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/photo.heic")) == .image)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/raw.cr3")) == .image)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/doc.pdf")) == .pdf)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/notes.md")) == .document)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/clip.mp4")) == .video)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/song.m4a")) == .audio)
        #expect(FileCategory.detect(for: URL(fileURLWithPath: "/tmp/bundle.tar.gz")) == .archive)
    }

    @Test func imageConvertResizeAndStripMetadata() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let inputPNG = tempDir.appendingPathComponent("sample.png")
        try createSamplePNG(at: inputPNG, width: 400, height: 300)

        let outputJPG = tempDir.appendingPathComponent("sample_out.jpg")
        var opts = ConversionOptions()
        opts.imageFormat = .jpeg
        opts.imageResizeMode = .maxDimension
        opts.maxWidth = 200
        opts.maxHeight = 200
        opts.imageQuality = 0.8
        opts.imageStripMetadata = true

        let result = try await ImageEngine.convertImage(inputURL: inputPNG, outputURL: outputJPG, options: opts)
        #expect(FileManager.default.fileExists(atPath: result.path))

        let img = NSImage(contentsOf: result)
        #expect(img != nil)
        let rep = img?.representations.first
        #expect(rep?.pixelsWide == 200)
        #expect(rep?.pixelsHigh == 150)
    }

    @Test func pdfMergeSplitAndPageRange() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let img1 = tempDir.appendingPathComponent("p1.png")
        let img2 = tempDir.appendingPathComponent("p2.png")
        try createSamplePNG(at: img1, width: 200, height: 200)
        try createSamplePNG(at: img2, width: 200, height: 200)

        let combinedPDF = tempDir.appendingPathComponent("combined.pdf")
        var opts = ConversionOptions()
        opts.imageFormat = .pdf
        _ = try ImageEngine.combineImagesToPDF(imageURLs: [img1, img2], outputURL: combinedPDF, options: opts)

        let doc = PDFDocument(url: combinedPDF)
        #expect(doc?.pageCount == 2)

        opts.pdfAction = .splitAll
        let splitURLs = try await PDFEngine.processSinglePDF(inputURL: combinedPDF, outputDirectory: tempDir, options: opts)
        #expect(splitURLs.count == 2)

        let mergedURL = tempDir.appendingPathComponent("remerged.pdf")
        _ = try PDFEngine.mergePDFs(inputURLs: splitURLs, outputURL: mergedURL)
        #expect(PDFDocument(url: mergedURL)?.pageCount == 2)

        let parsed = try PDFEngine.parsePageRange("1-2", maxPages: 2)
        #expect(parsed == [0, 1])
    }

    @Test func documentMarkdownToHTMLAndPDF() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let mdURL = tempDir.appendingPathComponent("readme.md")
        try "# Hello Lemonn\n\nThis is **free** and `local`.".write(to: mdURL, atomically: true, encoding: .utf8)

        let htmlURL = tempDir.appendingPathComponent("readme.html")
        _ = try await DocumentEngine.convert(inputURL: mdURL, outputURL: htmlURL, targetFormat: .html)
        let html = try String(contentsOf: htmlURL, encoding: .utf8)
        #expect(html.contains("<h1>Hello Lemonn</h1>"))
        #expect(html.contains("<strong>free</strong>"))

        let pdfURL = tempDir.appendingPathComponent("readme.pdf")
        _ = try await DocumentEngine.convert(inputURL: mdURL, outputURL: pdfURL, targetFormat: .pdf)
        #expect(FileManager.default.fileExists(atPath: pdfURL.path))
        #expect(PDFDocument(url: pdfURL)?.pageCount == 1)
    }

    @Test func archiveZipCompressAndExtract() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let fileA = tempDir.appendingPathComponent("hello.txt")
        try "Open source forever".write(to: fileA, atomically: true, encoding: .utf8)

        let zipURL = tempDir.appendingPathComponent("test.zip")
        _ = try await ArchiveEngine.compress(inputURLs: [fileA], outputURL: zipURL, format: .zip)
        #expect(FileManager.default.fileExists(atPath: zipURL.path))

        let extractRoot = tempDir.appendingPathComponent("extracted", isDirectory: true)
        try FileManager.default.createDirectory(at: extractRoot, withIntermediateDirectories: true)
        let folder = try await ArchiveEngine.extract(inputURL: zipURL, destinationDirectory: extractRoot)
        let restored = try String(contentsOf: folder.appendingPathComponent("hello.txt"), encoding: .utf8)
        #expect(restored == "Open source forever")
    }

    @Test func quickDropTargetsAndQuickConvert() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let img = tempDir.appendingPathComponent("dragged.png")
        try createSamplePNG(at: img, width: 120, height: 120)

        let targets = QuickDropTarget.targets(for: [img])
        #expect(targets.contains(where: { $0.id == "img_jpg" }))
        #expect(targets.contains(where: { $0.id == "img_pdf" }))

        let jpgTarget = try #require(targets.first(where: { $0.id == "img_jpg" }))
        var baseOpts = ConversionOptions()
        baseOpts.outputDestination = .sameFolder
        let result = await ConversionCoordinator.quickConvert(urls: [img], target: jpgTarget, baseOptions: baseOpts)

        #expect(result.errors.isEmpty)
        #expect(result.outputs.count == 1)
        #expect(result.outputs[0].pathExtension.lowercased() == "jpg")
        #expect(FileManager.default.fileExists(atPath: result.outputs[0].path))
    }

    @Test func radialGeometryHitTesting() {
        let half = RadialGeometry.wheelCanvasSize / 2
        let center = CGPoint(x: half, y: half)
        // Inside inner dead zone (< innerRadius)
        #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + 20), center: center, count: 6) == nil)
        // Outside outer boundary
        #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + RadialGeometry.outerRadius + RadialGeometry.hitMarginOuter + 20), center: center, count: 6) == nil)
        // 12 o'clock top (mid-radius above center) -> index 0
        let midR = (RadialGeometry.innerRadius + RadialGeometry.outerRadius) / 2
        #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half - midR), center: center, count: 6) == 0)
        // 6 o'clock bottom (mid-radius below center) -> index 3 (for 6 segments)
        #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + midR), center: center, count: 6) == 3)
    }

    @Test func radialGeometryScalingAndClamping() {
        #expect(RadialGeometry.clampedScale(0.2) == RadialGeometry.minWheelScale)
        #expect(RadialGeometry.clampedScale(3.0) == RadialGeometry.maxWheelScale)
        #expect(RadialGeometry.clampedScale(.nan) == RadialGeometry.defaultWheelScale)

        for scale in [RadialGeometry.minWheelScale, RadialGeometry.defaultWheelScale, RadialGeometry.maxWheelScale] {
            let size = RadialGeometry.canvasSize(forScale: scale)
            let half = size / 2
            let center = CGPoint(x: half, y: half)
            let innerR = RadialGeometry.innerRadius(forScale: scale)
            let outerR = RadialGeometry.outerRadius(forScale: scale)
            let margin = RadialGeometry.hitMarginOuter(forScale: scale)
            let midR = (innerR + outerR) / 2

            #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + innerR * 0.5), center: center, count: 6, scale: scale) == nil)
            #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + outerR + margin + 10), center: center, count: 6, scale: scale) == nil)
            #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half - midR), center: center, count: 6, scale: scale) == 0)
            #expect(RadialGeometry.segmentIndex(for: CGPoint(x: half, y: half + midR), center: center, count: 6, scale: scale) == 3)
        }
        #expect(RadialGeometry.canvasSize(forScale: 0.70) < RadialGeometry.canvasSize(forScale: 1.0))
        #expect(RadialGeometry.canvasSize(forScale: 1.30) > RadialGeometry.canvasSize(forScale: 1.0))
    }

    @Test func builtInPresentationConversionHandlesPptxAndLegacyPpt() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        #expect(FileCategory.detect(for: tempDir.appendingPathComponent("deck.ppt")) == .document)
        #expect(FileCategory.detect(for: tempDir.appendingPathComponent("deck.pptx")) == .document)

        // Build a minimal real .pptx ZIP package with 2 slides
        let pkgDir = tempDir.appendingPathComponent("pptx_src", isDirectory: true)
        let slidesDir = pkgDir.appendingPathComponent("ppt/slides", isDirectory: true)
        try FileManager.default.createDirectory(at: slidesDir, withIntermediateDirectories: true)
        let slide1 = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Hello Lemonn</a:t></a:r></a:p><a:p><a:r><a:t>Slide one bullet</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
        </p:sld>
        """
        try slide1.write(to: slidesDir.appendingPathComponent("slide1.xml"), atomically: true, encoding: .utf8)
        let pptxURL = tempDir.appendingPathComponent("sample.pptx")
        let zipProc = Process()
        zipProc.executableURL = URL(fileURLWithPath: "/usr/bin/zip")
        zipProc.currentDirectoryURL = pkgDir
        zipProc.arguments = ["-rq", pptxURL.path, "."]
        try zipProc.run()
        zipProc.waitUntilExit()
        #expect(zipProc.terminationStatus == 0)

        let outTxt = tempDir.appendingPathComponent("sample.txt")
        _ = try await DocumentEngine.convertPresentationBuiltIn(inputURL: pptxURL, outputURL: outTxt, inputExt: "pptx", targetFormat: .txt)
        let txtContent = try String(contentsOf: outTxt, encoding: .utf8)
        #expect(txtContent.contains("Hello Lemonn"))
        #expect(txtContent.contains("Slide one bullet"))

        let outHtml = tempDir.appendingPathComponent("sample.html")
        _ = try await DocumentEngine.convertPresentationBuiltIn(inputURL: pptxURL, outputURL: outHtml, inputExt: "pptx", targetFormat: .html)
        let htmlContent = try String(contentsOf: outHtml, encoding: .utf8)
        #expect(htmlContent.contains("Slide 1 of 1"))
        #expect(htmlContent.contains("Hello Lemonn"))

        // Legacy .ppt binary with UTF-16LE text run
        let legacyURL = tempDir.appendingPathComponent("legacy.ppt")
        var raw = Data([0xD0, 0xCF, 0x11, 0xE0, 0x00, 0x00])
        raw.append("Quarterly Presentation Title".data(using: .utf16LittleEndian)!)
        raw.append(Data([0x00, 0x00, 0x00, 0x00]))
        try raw.write(to: legacyURL)
        let legacyOut = tempDir.appendingPathComponent("legacy.txt")
        _ = try await DocumentEngine.convertPresentationBuiltIn(inputURL: legacyURL, outputURL: legacyOut, inputExt: "ppt", targetFormat: .txt)
        let legacyTxt = try String(contentsOf: legacyOut, encoding: .utf8)
        #expect(legacyTxt.contains("Quarterly Presentation Title"))
    }

    @Test func presentationPowerhouseEnginesWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // Build a rich .pptx package with slide, notes, core/app metadata, and embedded image
        let pkgDir = tempDir.appendingPathComponent("rich_pptx", isDirectory: true)
        let slidesDir = pkgDir.appendingPathComponent("ppt/slides", isDirectory: true)
        let notesDir = pkgDir.appendingPathComponent("ppt/notesSlides", isDirectory: true)
        let mediaDir = pkgDir.appendingPathComponent("ppt/media", isDirectory: true)
        let propsDir = pkgDir.appendingPathComponent("docProps", isDirectory: true)
        try FileManager.default.createDirectory(at: slidesDir, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: notesDir, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: mediaDir, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: propsDir, withIntermediateDirectories: true)

        try """
        <?xml version="1.0" encoding="UTF-8"?>
        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Product Launch Deck</a:t></a:r></a:p><a:p><a:r><a:t>Zero cloud uploads</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
        </p:sld>
        """.write(to: slidesDir.appendingPathComponent("slide1.xml"), atomically: true, encoding: .utf8)

        try """
        <?xml version="1.0" encoding="UTF-8"?>
        <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Remember to demo drag-and-drop</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
        </p:notes>
        """.write(to: notesDir.appendingPathComponent("notesSlide1.xml"), atomically: true, encoding: .utf8)

        try """
        <?xml version="1.0" encoding="UTF-8"?>
        <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:creator>Secret Author</dc:creator>
          <cp:lastModifiedBy>Secret Editor</cp:lastModifiedBy>
        </cp:coreProperties>
        """.write(to: propsDir.appendingPathComponent("core.xml"), atomically: true, encoding: .utf8)

        try """
        <?xml version="1.0" encoding="UTF-8"?>
        <Properties><Company>SecretCorp</Company></Properties>
        """.write(to: propsDir.appendingPathComponent("app.xml"), atomically: true, encoding: .utf8)

        // Create a real embedded JPEG inside ppt/media/
        let imgURL = mediaDir.appendingPathComponent("photo1.jpg")
        let imgData = try makeSyntheticJPEG(width: 240, height: 180)
        try imgData.write(to: imgURL)

        let pptxURL = tempDir.appendingPathComponent("launch.pptx")
        let zipProc = Process()
        zipProc.executableURL = URL(fileURLWithPath: "/usr/bin/zip")
        zipProc.currentDirectoryURL = pkgDir
        zipProc.arguments = ["-rq", pptxURL.path, "."]
        try zipProc.run()
        zipProc.waitUntilExit()
        #expect(zipProc.terminationStatus == 0)

        // Verify wheel exposes dedicated PPT recipes in Convert and Tools
        let convertTargets = QuickDropTarget.targets(for: [pptxURL])
        #expect(convertTargets.contains { $0.id == "ppt_png" })
        #expect(convertTargets.contains { $0.id == "ppt_notes" })
        #expect(convertTargets.contains { $0.id == "ppt_media" })
        let toolRecipes = CapabilityResolver.resolveAllWheelItems(for: [pptxURL], mode: .tools)
        #expect(toolRecipes.contains { $0.id == "tool_ppt_compress" })
        #expect(toolRecipes.contains { $0.id == "tool_ppt_meta" })

        // 1. Speaker notes extraction
        let notesOut = tempDir.appendingPathComponent("launch_notes.md")
        _ = try await PresentationEngine.extractSpeakerNotes(inputURL: pptxURL, outputURL: notesOut)
        let notesText = try String(contentsOf: notesOut, encoding: .utf8)
        #expect(notesText.contains("Remember to demo drag-and-drop"))

        // 2. Embedded media extraction
        let mediaZip = tempDir.appendingPathComponent("launch_media.zip")
        _ = try await PresentationEngine.extractEmbeddedMediaZip(inputURL: pptxURL, outputURL: mediaZip)
        #expect(FileManager.default.fileExists(atPath: mediaZip.path))

        // 3. Compress deck produces valid PPTX
        let compOut = tempDir.appendingPathComponent("launch_compressed.pptx")
        _ = try await PresentationEngine.compressPptxDeck(inputURL: pptxURL, outputURL: compOut)
        #expect(FileManager.default.fileExists(atPath: compOut.path))

        // 4. Strip metadata removes author & company
        let cleanOut = tempDir.appendingPathComponent("launch_clean.pptx")
        _ = try await PresentationEngine.stripDeckMetadata(inputURL: pptxURL, outputURL: cleanOut)
        let verifyDir = tempDir.appendingPathComponent("clean_verify", isDirectory: true)
        try FileManager.default.createDirectory(at: verifyDir, withIntermediateDirectories: true)
        _ = try await ExternalTools.shared.runProcess(executable: "/usr/bin/unzip", arguments: ["-q", "-o", cleanOut.path, "-d", verifyDir.path])
        let cleanCore = try String(contentsOf: verifyDir.appendingPathComponent("docProps/core.xml"), encoding: .utf8)
        let cleanApp = try String(contentsOf: verifyDir.appendingPathComponent("docProps/app.xml"), encoding: .utf8)
        #expect(!cleanCore.contains("Secret Author"))
        #expect(!cleanApp.contains("SecretCorp"))

        // 5. Slides -> PNG ZIP produces valid zip archive
        let pngZip = tempDir.appendingPathComponent("launch_slides.zip")
        _ = try await PresentationEngine.exportSlidesToPNGZip(inputURL: pptxURL, outputURL: pngZip, maxWidth: 960)
        #expect(FileManager.default.fileExists(atPath: pngZip.path))
    }

    private func makeSyntheticJPEG(width: Int, height: Int) throws -> Data {
        let cs = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: cs, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else {
            throw ConverterError.failedToWriteOutput("ctx failed")
        }
        ctx.setFillColor(CGColor(red: 0.98, green: 0.85, blue: 0.1, alpha: 1))
        ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
        guard let img = ctx.makeImage() else { throw ConverterError.failedToWriteOutput("img failed") }
        let buf = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(buf, UTType.jpeg.identifier as CFString, 1, nil) else {
            throw ConverterError.failedToWriteOutput("dest failed")
        }
        CGImageDestinationAddImage(dest, img, [kCGImageDestinationLossyCompressionQuality: 0.95] as CFDictionary)
        CGImageDestinationFinalize(dest)
        return buf as Data
    }

    @Test func capabilityResolverModesAndOutputVerifier() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let img = tempDir.appendingPathComponent("pic.png")
        try createSamplePNG(at: img, width: 64, height: 64)

        let convertItems = CapabilityResolver.resolveWheelItems(for: [img], mode: .convert)
        let toolItems = CapabilityResolver.resolveWheelItems(for: [img], mode: .tools)
        let actionItems = CapabilityResolver.resolveWheelItems(for: [img], mode: .actions)

        #expect(!convertItems.isEmpty)
        #expect(toolItems.contains(where: { $0.id == "tool_compress_500" }))
        #expect(toolItems.contains(where: { $0.id == "nav_page_1" }))
        #expect(actionItems.contains(where: { $0.actionKind == .airdrop }))
        #expect(actionItems.contains(where: { $0.actionKind == .terminal }))

        // OutputVerifier passes on valid image and fails on empty file
        try await OutputVerifier.verify(url: img)
        let emptyFile = tempDir.appendingPathComponent("empty.png")
        try Data().write(to: emptyFile)
        await #expect(throws: VerificationError.self) {
            try await OutputVerifier.verify(url: emptyFile)
        }
    }

    @Test func safeFileMoveCollisionAndSelfDescendantGuard() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let srcFolder = tempDir.appendingPathComponent("Folder", isDirectory: true)
        let subFolder = srcFolder.appendingPathComponent("Sub", isDirectory: true)
        try FileManager.default.createDirectory(at: subFolder, withIntermediateDirectories: true)

        // Self-descendant guard
        let selfMove = await MainActor.run {
            FileActionsEngine.moveFiles([srcFolder], toDirectory: subFolder)
        }
        #expect(selfMove.moved.isEmpty)
        #expect(selfMove.failures.count == 1)

        // Collision-safe move
        let destDir = tempDir.appendingPathComponent("Dest", isDirectory: true)
        try FileManager.default.createDirectory(at: destDir, withIntermediateDirectories: true)
        let existing = destDir.appendingPathComponent("note.txt")
        let incoming = tempDir.appendingPathComponent("note.txt")
        try "existing".write(to: existing, atomically: true, encoding: .utf8)
        try "incoming".write(to: incoming, atomically: true, encoding: .utf8)

        let collisionMove = await MainActor.run {
            FileActionsEngine.moveFiles([incoming], toDirectory: destDir)
        }
        #expect(collisionMove.failures.isEmpty)
        #expect(collisionMove.moved.count == 1)
        #expect(collisionMove.moved[0].lastPathComponent == "note (1).txt")
    }

    @Test func transparentPNGToJPEGFlattensToWhiteAndTallHTMLRendersFullPDF() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // 1. Transparent PNG -> JPEG should flatten transparent pixels to white (not black)
        let transPNG = tempDir.appendingPathComponent("transparent.png")
        guard let rep = NSBitmapImageRep(
            bitmapDataPlanes: nil,
            pixelsWide: 32,
            pixelsHigh: 32,
            bitsPerSample: 8,
            samplesPerPixel: 4,
            hasAlpha: true,
            isPlanar: false,
            colorSpaceName: .deviceRGB,
            bytesPerRow: 0,
            bitsPerPixel: 0
        ), let pngData = rep.representation(using: .png, properties: [:]) else {
            throw NSError(domain: "Test", code: 3)
        }
        try pngData.write(to: transPNG)

        let outJPG = tempDir.appendingPathComponent("flattened.jpg")
        var opts = ConversionOptions()
        opts.imageFormat = .jpeg
        _ = try await ImageEngine.convertImage(inputURL: transPNG, outputURL: outJPG, options: opts)
        let loaded = try #require(NSImage(contentsOf: outJPG))
        let tiff = try #require(loaded.tiffRepresentation)
        let jpgRep = try #require(NSBitmapImageRep(data: tiff))
        let pixel = try #require(jpgRep.colorAt(x: 16, y: 16)?.usingColorSpace(.sRGB))
        #expect(pixel.redComponent > 0.95)
        #expect(pixel.greenComponent > 0.95)
        #expect(pixel.blueComponent > 0.95)

        // 2. Tall HTML -> PDF should render full height (> 792 pt) without clipping
        let htmlURL = tempDir.appendingPathComponent("tall.html")
        let tallBlocks = (1...80).map { "<p>Line \($0): Lemonn full height PDF test</p>" }.joined(separator: "\n")
        try "<!doctype html><html><body>\(tallBlocks)</body></html>".write(to: htmlURL, atomically: true, encoding: .utf8)
        let pdfURL = tempDir.appendingPathComponent("tall.pdf")
        _ = try await DocumentEngine.convert(inputURL: htmlURL, outputURL: pdfURL, targetFormat: .pdf)
        let pdfDoc = try #require(PDFDocument(url: pdfURL))
        let page = try #require(pdfDoc.page(at: 0))
        let bounds = page.bounds(for: .mediaBox)
        #expect(bounds.height > 800 || pdfDoc.pageCount > 1)
    }

    @Test func externalToolsCacheAndArchiveSafety() async throws {
        ExternalTools.shared.refreshCache()
        let statuses = ExternalTools.shared.allOptionalToolStatuses()
        #expect(statuses.count == 5)

        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let f1 = tempDir.appendingPathComponent("safe.txt")
        try "safe".write(to: f1, atomically: true, encoding: .utf8)
        let zipURL = tempDir.appendingPathComponent("safe.zip")
        _ = try await ArchiveEngine.compress(inputURLs: [f1], outputURL: zipURL, format: .zip)
        try await OutputVerifier.verifyArchiveSafety(archiveURL: zipURL)
    }

    @Test func modifierMappingAndAllWheelIconsValid() async {
        let state = await MainActor.run { AppState.shared }
        let (convMode, toolMode, actMode, bareCmd, bareOpt, bareCtrl) = await MainActor.run {
            (
                state.radialModeForModifiers([.shift, .command]),
                state.radialModeForModifiers([.shift, .option]),
                state.radialModeForModifiers([.shift, .control]),
                state.radialModeForModifiers(.command),
                state.radialModeForModifiers(.option),
                state.radialModeForModifiers(.control)
            )
        }
        #expect(convMode == .convert)
        #expect(toolMode == .tools)
        #expect(actMode == .actions)
        #expect(bareCmd == nil)
        #expect(bareOpt == nil)
        #expect(bareCtrl == nil)

        // Ensure every SF Symbol used in Convert/Tools/Actions wheels resolves on macOS
        let sampleURLs: [[URL]] = [
            [],
            [URL(fileURLWithPath: "/tmp/a.png")],
            [URL(fileURLWithPath: "/tmp/a.pdf")],
            [URL(fileURLWithPath: "/tmp/a.mp4")],
            [URL(fileURLWithPath: "/tmp/a.m4a")],
            [URL(fileURLWithPath: "/tmp/a.md")],
            [URL(fileURLWithPath: "/tmp/a.zip")]
        ]
        for urls in sampleURLs {
            for mode in RadialMode.allCases {
                let items = CapabilityResolver.resolveAllWheelItems(for: urls, mode: mode)
                for item in items {
                    #expect(NSImage(systemSymbolName: item.systemImage, accessibilityDescription: nil) != nil)
                }
                let page0 = CapabilityResolver.resolveWheelItems(for: urls, mode: mode, page: 0)
                for item in page0 {
                    #expect(NSImage(systemSymbolName: item.systemImage, accessibilityDescription: nil) != nil)
                }
            }
        }

        // Verify folder drill-down from main Convert Circle
        let rootConvert = CapabilityResolver.resolveWheelItems(for: [], mode: .convert)
        #expect(rootConvert.contains(where: { $0.id == "folder_image" }))
        #expect(rootConvert.contains(where: { $0.id == "folder_pdf" }))

        let imgFolderPage0 = CapabilityResolver.resolveWheelItems(for: [], mode: .convert, page: 0, folder: .image)
        #expect(imgFolderPage0.contains(where: { $0.id == "img_png" }))
        #expect(imgFolderPage0.contains(where: { $0.id == "nav_back_root" }))
        #expect(imgFolderPage0.contains(where: { $0.id == "nav_page_1" }))

        let pdfFolderPage0 = CapabilityResolver.resolveWheelItems(for: [], mode: .convert, page: 0, folder: .pdf)
        #expect(pdfFolderPage0.contains(where: { $0.id == "pdf_png" }))
        #expect(pdfFolderPage0.contains(where: { $0.id == "nav_back_root" }))

        // Verify Tools & Actions folder drill-down + validate all SF Symbols inside every folder
        let rootTools = CapabilityResolver.resolveWheelItems(for: [], mode: .tools)
        #expect(rootTools.contains(where: { $0.id == "folder_document" }))
        #expect(rootTools.contains(where: { $0.id == "folder_archive" }))

        let rootActions = CapabilityResolver.resolveWheelItems(for: [], mode: .actions)
        #expect(rootActions.contains(where: { $0.id == "folder_image" })) // Share
        #expect(rootActions.contains(where: { $0.id == "folder_pdf" }))   // Copy
        #expect(rootActions.contains(where: { $0.id == "folder_document" })) // Organize
        #expect(rootActions.contains(where: { $0.id == "folder_video" }))    // System

        let allFolders: [FileCategory] = [.image, .pdf, .document, .video, .audio, .archive]
        for mode in RadialMode.allCases {
            for item in CapabilityResolver.resolveWheelItems(for: [], mode: mode) {
                #expect(NSImage(systemSymbolName: item.systemImage, accessibilityDescription: nil) != nil)
            }
            for folder in allFolders {
                for item in CapabilityResolver.resolveWheelItems(for: [], mode: mode, page: 0, folder: folder) {
                    #expect(NSImage(systemSymbolName: item.systemImage, accessibilityDescription: nil) != nil)
                }
            }
        }
    }

    @Test func allNativeImageConversionsAndToolsWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let src = tempDir.appendingPathComponent("input.png")
        try createSamplePNG(at: src, width: 240, height: 180)

        let supportedDestTypes = (CGImageDestinationCopyTypeIdentifiers() as? [String]) ?? []
        let canEncodeAVIF = supportedDestTypes.contains("public.avif") || ExternalTools.shared.ffmpegPath != nil
        var formats: [ImageOutputFormat] = [.png, .jpeg, .heic, .tiff, .bmp, .gif, .jp2, .icns, .pdf]
        if canEncodeAVIF {
            formats.insert(.avif, at: 3)
        }
        for fmt in formats {
            var opts = ConversionOptions()
            opts.imageFormat = fmt
            opts.imageQuality = 0.8
            let out = tempDir.appendingPathComponent("out_\(fmt.rawValue).\(fmt.fileExtension)")
            let produced = try await ImageEngine.convertImage(inputURL: src, outputURL: out, options: opts)
            try await OutputVerifier.verify(url: produced)
        }

        // Test Grayscale + Rotate 90° + Watermark + Target KB compression
        var toolOpts = ConversionOptions()
        toolOpts.imageFormat = .jpeg
        toolOpts.imageGrayscale = true
        toolOpts.imageRotateDegrees = 90
        toolOpts.imageWatermarkEnabled = true
        toolOpts.imageWatermarkText = "Lemonn"
        toolOpts.useTargetSizeKB = true
        toolOpts.targetSizeKB = 200
        let toolOut = tempDir.appendingPathComponent("tool_out.jpg")
        _ = try await ImageEngine.convertImage(inputURL: src, outputURL: toolOut, options: toolOpts)
        try await OutputVerifier.verify(url: toolOut)

        let imgRep = try #require(NSImage(contentsOf: toolOut)?.representations.first)
        #expect(imgRep.pixelsWide == 180)
        #expect(imgRep.pixelsHigh == 240)
    }

    @Test func allPDFConversionsAndToolsWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // Build a real text-bearing 2-page PDF from HTML via DocumentEngine
        let htmlURL = tempDir.appendingPathComponent("sample.html")
        try "<!doctype html><html><body><h1>Lemonn PDF Test</h1><p>Hello from page one.</p><div style='page-break-before:always;'></div><h2>Page Two</h2><p>Second page text.</p></body></html>"
            .write(to: htmlURL, atomically: true, encoding: .utf8)
        let pdfURL = tempDir.appendingPathComponent("sample.pdf")
        _ = try await DocumentEngine.convert(inputURL: htmlURL, outputURL: pdfURL, targetFormat: .pdf)
        try await OutputVerifier.verify(url: pdfURL)

        // All PDF -> Image formats
        for imgFmt in [ImageOutputFormat.png, .jpeg, .heic, .tiff, .bmp] {
            var opts = ConversionOptions()
            opts.pdfAction = .toImages
            opts.pdfImageFormat = imgFmt
            opts.pdfRenderDPI = 72
            let outs = try await PDFEngine.processSinglePDF(inputURL: pdfURL, outputDirectory: tempDir, options: opts)
            #expect(!outs.isEmpty)
            for out in outs { try await OutputVerifier.verify(url: out) }
        }

        // All PDF -> Document/Text & PDF Tool actions
        let actions: [PDFActionMode] = [
            .toTXT, .toMarkdown, .toHTML, .toRTF, .toDOCX,
            .compress, .grayscale, .reversePages, .rotate, .watermark, .stripMetadata, .splitAll
        ]
        for action in actions {
            var opts = ConversionOptions()
            opts.pdfAction = action
            opts.pdfRenderDPI = 72
            opts.pdfRotationDegrees = 90
            opts.pdfWatermarkText = "DRAFT"
            let outDir = tempDir.appendingPathComponent(action.rawValue.replacingOccurrences(of: " ", with: "_"), isDirectory: true)
            try FileManager.default.createDirectory(at: outDir, withIntermediateDirectories: true)
            let outs = try await PDFEngine.processSinglePDF(inputURL: pdfURL, outputDirectory: outDir, options: opts)
            #expect(!outs.isEmpty)
            for out in outs { try await OutputVerifier.verify(url: out) }
        }
    }

    @Test func allDocumentConversionsWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let txtURL = tempDir.appendingPathComponent("note.txt")
        try "Hello Lemonn Document Engine\nLine two.".write(to: txtURL, atomically: true, encoding: .utf8)

        for fmt in [DocumentOutputFormat.pdf, .html, .rtf, .docx, .doc, .odt] {
            let out = tempDir.appendingPathComponent("from_txt.\(fmt.fileExtension)")
            _ = try await DocumentEngine.convert(inputURL: txtURL, outputURL: out, targetFormat: fmt)
            try await OutputVerifier.verify(url: out)
        }

        let mdURL = tempDir.appendingPathComponent("doc.md")
        try "# Title\n\nSome **bold** and *italic* text.".write(to: mdURL, atomically: true, encoding: .utf8)
        for fmt in [DocumentOutputFormat.pdf, .html, .rtf, .docx, .txt] {
            let out = tempDir.appendingPathComponent("from_md.\(fmt.fileExtension)")
            _ = try await DocumentEngine.convert(inputURL: mdURL, outputURL: out, targetFormat: fmt)
            try await OutputVerifier.verify(url: out)
        }
    }

    @Test func allArchiveFormatsAndCrossDirWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let dirA = tempDir.appendingPathComponent("dirA", isDirectory: true)
        let dirB = tempDir.appendingPathComponent("dirB", isDirectory: true)
        try FileManager.default.createDirectory(at: dirA, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: dirB, withIntermediateDirectories: true)

        let fA = dirA.appendingPathComponent("a.txt")
        let fB = dirB.appendingPathComponent("b.txt")
        try "alpha".write(to: fA, atomically: true, encoding: .utf8)
        try "beta".write(to: fB, atomically: true, encoding: .utf8)

        for fmt in ArchiveFormat.allCases {
            let arcURL = tempDir.appendingPathComponent("bundle.\(fmt.fileExtension)")
            _ = try await ArchiveEngine.compress(inputURLs: [fA, fB], outputURL: arcURL, format: fmt)
            try await OutputVerifier.verify(url: arcURL)
            try await OutputVerifier.verifyArchiveSafety(archiveURL: arcURL)

            let extDir = tempDir.appendingPathComponent("ext_\(fmt.rawValue)", isDirectory: true)
            try FileManager.default.createDirectory(at: extDir, withIntermediateDirectories: true)
            let extracted = try await ArchiveEngine.extract(inputURL: arcURL, destinationDirectory: extDir)
            #expect(try String(contentsOf: extracted.appendingPathComponent("a.txt"), encoding: .utf8) == "alpha")
            #expect(try String(contentsOf: extracted.appendingPathComponent("b.txt"), encoding: .utf8) == "beta")
        }
    }

    @Test func allAudioConversionsAndToolsWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let wavURL = tempDir.appendingPathComponent("tone.wav")
        try createSampleWAV(at: wavURL, durationSeconds: 0.8)

        // Convert to M4A, AIFF, CAF
        for fmt in [AudioOutputFormat.m4a, .aiff, .caf] {
            var opts = ConversionOptions()
            opts.audioFormat = fmt
            let out = tempDir.appendingPathComponent("out.\(fmt.fileExtension)")
            _ = try await MediaEngine.convertAudio(inputURL: wavURL, outputURL: out, options: opts)
            try await OutputVerifier.verify(url: out)
        }

        // Convert M4A -> WAV with Trim + Speed 2x
        let m4aURL = tempDir.appendingPathComponent("out.m4a")
        var trimOpts = ConversionOptions()
        trimOpts.audioFormat = .wav
        trimOpts.mediaTrimEnabled = true
        trimOpts.mediaTrimStartSeconds = 0.0
        trimOpts.mediaTrimEndSeconds = 15.0 // Clamps cleanly to 0.8s
        trimOpts.mediaSpeedMultiplier = 2.0
        let trimmedWAV = tempDir.appendingPathComponent("trimmed.wav")
        _ = try await MediaEngine.convertAudio(inputURL: m4aURL, outputURL: trimmedWAV, options: trimOpts)
        try await OutputVerifier.verify(url: trimmedWAV)

        // Strip metadata from WAV must keep WAV container (not M4A!)
        let cleanWAV = tempDir.appendingPathComponent("clean.wav")
        _ = try await MetadataEngine.stripPrivacyMetadata(inputURL: wavURL, outputURL: cleanWAV)
        let header = try Data(contentsOf: cleanWAV).prefix(4)
        #expect(String(data: header, encoding: .ascii) == "RIFF")
    }

    @Test func allVideoConversionsAndToolsWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let mp4URL = tempDir.appendingPathComponent("sample.mp4")
        try await createSampleMP4(at: mp4URL)

        for fmt in [VideoOutputFormat.mov, .m4v, .mp4HEVC, .snapshotPNG] {
            var opts = ConversionOptions()
            opts.videoFormat = fmt
            opts.videoSnapshotTimeSeconds = 0.2
            let out = tempDir.appendingPathComponent("vid_out.\(fmt.fileExtension)")
            _ = try await MediaEngine.convertVideo(inputURL: mp4URL, outputURL: out, options: opts)
            try await OutputVerifier.verify(url: out)
        }

        // Trim + Speed 2x on video
        var speedOpts = ConversionOptions()
        speedOpts.videoFormat = .mp4H264
        speedOpts.mediaTrimEnabled = true
        speedOpts.mediaTrimStartSeconds = 0.0
        speedOpts.mediaTrimEndSeconds = 15.0
        speedOpts.mediaSpeedMultiplier = 2.0
        let fastMP4 = tempDir.appendingPathComponent("fast.mp4")
        _ = try await MediaEngine.convertVideo(inputURL: mp4URL, outputURL: fastMP4, options: speedOpts)
        try await OutputVerifier.verify(url: fastMP4)
    }

    @Test func image1080SquareAndDuplicateActionWork() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let widePNG = tempDir.appendingPathComponent("wide.png")
        try createSamplePNG(at: widePNG, width: 400, height: 200)
        var opts = ConversionOptions()
        opts.imageFormat = .png
        opts.imageResizeMode = .presetSocialSquare
        let sqOut = tempDir.appendingPathComponent("sq.png")
        _ = try await ImageEngine.convertImage(inputURL: widePNG, outputURL: sqOut, options: opts)
        let sqRep = try #require(NSImage(contentsOf: sqOut)?.representations.first)
        #expect(sqRep.pixelsWide == 1080)
        #expect(sqRep.pixelsHigh == 1080)

        let dupMsg = await MainActor.run { FileActionsEngine.duplicateFiles([widePNG]) }
        #expect(dupMsg.contains("Duplicated 1"))
        #expect(FileManager.default.fileExists(atPath: tempDir.appendingPathComponent("wide copy.png").path))
    }

    @Test func compressNeverInflatesPDFAndHitsTargetImageKB() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // 1. Small vector PDF must NEVER grow larger when compressed
        let tinyPDF = tempDir.appendingPathComponent("tiny.pdf")
        var box = CGRect(x: 0, y: 0, width: 612, height: 792)
        let pdfConsumer = try #require(CGDataConsumer(url: tinyPDF as CFURL))
        let pCtx = try #require(CGContext(consumer: pdfConsumer, mediaBox: &box, nil))
        pCtx.beginPDFPage(nil)
        pCtx.setFillColor(NSColor.black.cgColor)
        pCtx.fill(CGRect(x: 72, y: 700, width: 200, height: 24))
        pCtx.endPDFPage()
        pCtx.closePDF()
        let origPDFBytes = (try FileManager.default.attributesOfItem(atPath: tinyPDF.path)[.size] as? Int64) ?? 0
        var pdfOpts = ConversionOptions()
        pdfOpts.pdfAction = .compress
        let outPDFs = try await PDFEngine.processSinglePDF(inputURL: tinyPDF, outputDirectory: tempDir, options: pdfOpts)
        let cmpPDFBytes = (try FileManager.default.attributesOfItem(atPath: outPDFs[0].path)[.size] as? Int64) ?? Int64.max
        try await OutputVerifier.verify(url: outPDFs[0])
        #expect(cmpPDFBytes <= origPDFBytes)

        // 2. Large noisy 2400x1800 image compressed to <= 200 KB must genuinely fit <= 200 KB
        let bigPNG = tempDir.appendingPathComponent("noisy.png")
        let w = 2400, h = 1800
        var pixels = [UInt8](repeating: 255, count: w * h * 4)
        var rng: UInt64 = 0x123456789ABCDEF
        for i in stride(from: 0, to: pixels.count, by: 4) {
            rng = rng &* 6364136223846793005 &+ 1442695040888963407
            pixels[i] = UInt8((rng >> 32) & 0xFF)
            pixels[i + 1] = UInt8((rng >> 40) & 0xFF)
            pixels[i + 2] = UInt8((rng >> 48) & 0xFF)
            pixels[i + 3] = 255
        }
        let cs = CGColorSpace(name: CGColorSpace.sRGB)!
        let ctx = CGContext(data: &pixels, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: cs, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        let bigCG = ctx.makeImage()!
        let dest = CGImageDestinationCreateWithURL(bigPNG as CFURL, "public.png" as CFString, 1, nil)!
        CGImageDestinationAddImage(dest, bigCG, nil)
        #expect(CGImageDestinationFinalize(dest))

        var imgOpts = ConversionOptions()
        imgOpts.imageFormat = .jpeg
        imgOpts.useTargetSizeKB = true
        imgOpts.targetSizeKB = 200
        let outJPG = tempDir.appendingPathComponent("noisy_200kb.jpg")
        _ = try await ImageEngine.convertImage(inputURL: bigPNG, outputURL: outJPG, options: imgOpts)
        try await OutputVerifier.verify(url: outJPG)
        let outBytes = (try FileManager.default.attributesOfItem(atPath: outJPG.path)[.size] as? Int64) ?? Int64.max
        #expect(outBytes <= 200 * 1024)
    }

    @MainActor
    @Test func onboardingPersistenceAndIconsValid() {
        let suiteName = "org.opensource.Lemonn.onboardingTest.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        #expect(AppState.loadOnboardingCompleted(from: defaults) == false)
        AppState.saveOnboardingCompleted(true, to: defaults)
        #expect(AppState.loadOnboardingCompleted(from: defaults) == true)

        #expect(OnboardingStep.allCases == [.intro, .instructions])
        for name in OnboardingView.introIconNames + OnboardingView.instructionIconNames {
            #expect(NSImage(systemSymbolName: name, accessibilityDescription: nil) != nil, "Missing SF Symbol: \(name)")
        }

        // Verify semantic version comparator used by auto-updater
        #expect(UpdateManager.isVersion("v2.1.0", newerThan: "2.0.0") == true)
        #expect(UpdateManager.isVersion("2.0.1", newerThan: "2.0.0") == true)
        #expect(UpdateManager.isVersion("2.0.0", newerThan: "2.0.0") == false)
        #expect(UpdateManager.isVersion("v1.9.9", newerThan: "2.0.0") == false)

        // Verify trusted HTTPS update URL guard
        #expect(SecurityGuard.isTrustedUpdateURL(URL(string: "https://github.com/Radityaa06/Lemonn/releases/download/v2.2.0/Lemonn-macOS-universal.zip")!) == true)
        #expect(SecurityGuard.isTrustedUpdateURL(URL(string: "http://github.com/Radityaa06/Lemonn/releases/latest")!) == false)
        #expect(SecurityGuard.isTrustedUpdateURL(URL(string: "https://evil.example.com/Lemonn.zip")!) == false)

        // Verify non-rate-limited web redirect fallback helpers
        #expect(UpdateManager.extractTag(fromReleaseURL: URL(string: "https://github.com/Radityaa06/Lemonn/releases/tag/v1.1.2")!) == "v1.1.2")
        #expect(UpdateManager.extractTag(fromReleaseURL: URL(string: "https://github.com/other/repo/releases/tag/v9.9.9")!) == nil)
        #expect(UpdateManager.extractTag(fromReleaseURL: URL(string: "https://evil.example.com/Radityaa06/Lemonn/releases/tag/v9.9.9")!) == nil)
        #expect(UpdateManager.extractTag(fromReleaseURL: URL(string: "https://github.com/Radityaa06/Lemonn/releases/latest")!) == nil)
        #expect(UpdateManager.directDownloadURL(forTag: "v1.1.2")?.absoluteString == "https://github.com/Radityaa06/Lemonn/releases/download/v1.1.2/Lemonn-macOS-universal.zip")
        #expect(UpdateManager.directDownloadURL(forTag: "v1.1.2/evil") == nil)
    }

    @Test func newBundleOCRAndQRAndCollageAndGIFAndSHA256() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // 1. Streaming SHA-256 known vector ("hello")
        let helloURL = tempDir.appendingPathComponent("hello.txt")
        try Data("hello".utf8).write(to: helloURL)
        let digest = try FileActionsEngine.computeSHA256Hex(for: helloURL)
        #expect(digest == "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")

        // 2. QR Code generate + decode
        let qrURL = tempDir.appendingPathComponent("qr.png")
        let qrFilter = CIFilter(name: "CIQRCodeGenerator")!
        qrFilter.setValue(Data("https://lemonn.local".utf8), forKey: "inputMessage")
        let qrCI = qrFilter.outputImage!.transformed(by: CGAffineTransform(scaleX: 10, y: 10))
        let ctx = CIContext()
        let qrCG = try #require(ctx.createCGImage(qrCI, from: qrCI.extent))
        let qrDest = try #require(CGImageDestinationCreateWithURL(qrURL as CFURL, "public.png" as CFString, 1, nil))
        CGImageDestinationAddImage(qrDest, qrCG, nil)
        #expect(CGImageDestinationFinalize(qrDest))
        let decoded = try VisionEngine.decodeQRCodes(from: qrURL)
        #expect(decoded.contains("https://lemonn.local"))

        // 3. On-device Vision OCR on rendered text PNG
        let ocrURL = tempDir.appendingPathComponent("ocr.png")
        let rep = try #require(NSBitmapImageRep(
            bitmapDataPlanes: nil, pixelsWide: 400, pixelsHigh: 120,
            bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
            colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0
        ))
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
        NSColor.white.setFill()
        NSBezierPath(rect: NSRect(x: 0, y: 0, width: 400, height: 120)).fill()
        NSAttributedString(string: "LEMONN OCR", attributes: [
            .font: NSFont.boldSystemFont(ofSize: 42),
            .foregroundColor: NSColor.black
        ]).draw(at: NSPoint(x: 30, y: 36))
        NSGraphicsContext.restoreGraphicsState()
        try #require(rep.representation(using: .png, properties: [:])).write(to: ocrURL)
        let text = try await VisionEngine.extractText(inputURL: ocrURL)
        #expect(text.uppercased().contains("LEMONN"))

        // 4. Image Collage (4 images -> 2x2 grid = 1248x1248 PNG)
        var imgs: [URL] = []
        for i in 1...4 {
            let u = tempDir.appendingPathComponent("c\(i).png")
            try createSamplePNG(at: u, width: 200, height: 150)
            imgs.append(u)
        }
        let collageURL = tempDir.appendingPathComponent("collage.png")
        _ = try VisionEngine.createCollage(imageURLs: imgs, outputURL: collageURL)
        try await OutputVerifier.verify(url: collageURL)
        let cRep = try #require(NSImage(contentsOf: collageURL)?.representations.first)
        #expect(cRep.pixelsWide == 1248)
        #expect(cRep.pixelsHigh == 1248)

        // 5. Native Video -> Animated GIF & 720p MP4 (zero ffmpeg!)
        let mp4URL = tempDir.appendingPathComponent("vid.mp4")
        try await createSampleMP4(at: mp4URL)
        var gifOpts = ConversionOptions()
        gifOpts.videoFormat = .gif
        let gifOut = tempDir.appendingPathComponent("anim.gif")
        _ = try await MediaEngine.convertVideo(inputURL: mp4URL, outputURL: gifOut, options: gifOpts)
        try await OutputVerifier.verify(url: gifOut)

        var p720Opts = ConversionOptions()
        p720Opts.videoFormat = .mp4_720p
        let p720Out = tempDir.appendingPathComponent("hd720.mp4")
        _ = try await MediaEngine.convertVideo(inputURL: mp4URL, outputURL: p720Out, options: p720Opts)
        try await OutputVerifier.verify(url: p720Out)
    }

    @Test func regressionFixesEXIFOrientationAudioAndPDFRotation() async throws {
        let tempDir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: tempDir) }

        // 1. EXIF Orientation=6 (300x120 stored -> 120x300 upright) preserved metadata must NOT double-rotate
        let exifJPG = tempDir.appendingPathComponent("exif6.jpg")
        let basePNG = tempDir.appendingPathComponent("base.png")
        try createSamplePNG(at: basePNG, width: 300, height: 120)
        let baseSrc = try #require(CGImageSourceCreateWithURL(basePNG as CFURL, nil))
        let baseCG = try #require(CGImageSourceCreateImageAtIndex(baseSrc, 0, nil))
        let exifDest = try #require(CGImageDestinationCreateWithURL(exifJPG as CFURL, "public.jpeg" as CFString, 1, nil))
        CGImageDestinationAddImage(exifDest, baseCG, [
            kCGImagePropertyOrientation: 6,
            kCGImagePropertyTIFFDictionary: [kCGImagePropertyTIFFOrientation: 6]
        ] as CFDictionary)
        #expect(CGImageDestinationFinalize(exifDest))

        var preserveOpts = ConversionOptions()
        preserveOpts.imageFormat = .jpeg
        preserveOpts.imageStripMetadata = false
        let outJPG = tempDir.appendingPathComponent("exif6_out.jpg")
        _ = try await ImageEngine.convertImage(inputURL: exifJPG, outputURL: outJPG, options: preserveOpts)
        let outSrc = try #require(CGImageSourceCreateWithURL(outJPG as CFURL, nil))
        let outProps = try #require(CGImageSourceCopyPropertiesAtIndex(outSrc, 0, nil) as? [CFString: Any])
        #expect((outProps[kCGImagePropertyPixelWidth] as? Int) == 120)
        #expect((outProps[kCGImagePropertyPixelHeight] as? Int) == 300)
        let outOrient = (outProps[kCGImagePropertyOrientation] as? Int) ?? 1
        #expect(outOrient == 1)
        if let tiff = outProps[kCGImagePropertyTIFFDictionary] as? [CFString: Any] {
            #expect(((tiff[kCGImagePropertyTIFFOrientation] as? Int) ?? 1) == 1)
        }

        // 2. Collage handles EXIF-oriented photos cleanly
        let collageURL = tempDir.appendingPathComponent("exif_collage.png")
        _ = try VisionEngine.createCollage(imageURLs: [exifJPG, basePNG], outputURL: collageURL)
        try await OutputVerifier.verify(url: collageURL)

        // 3. PDF negative rotation normalizes to 270; grayscale/compress on rotated PDF swaps upright bounds
        let rectPDF = tempDir.appendingPathComponent("rect.pdf")
        var box = CGRect(x: 0, y: 0, width: 400, height: 200)
        let consumer = try #require(CGDataConsumer(url: rectPDF as CFURL))
        let pCtx = try #require(CGContext(consumer: consumer, mediaBox: &box, nil))
        pCtx.beginPDFPage(nil)
        pCtx.setFillColor(NSColor.systemBlue.cgColor)
        pCtx.fill(CGRect(x: 0, y: 0, width: 400, height: 200))
        pCtx.endPDFPage()
        pCtx.closePDF()

        var rotOpts = ConversionOptions()
        rotOpts.pdfAction = .rotate
        rotOpts.pdfRotationDegrees = -90
        let rotOuts = try await PDFEngine.processSinglePDF(inputURL: rectPDF, outputDirectory: tempDir, options: rotOpts)
        let rotDoc = try #require(PDFDocument(url: rotOuts[0]))
        #expect(rotDoc.page(at: 0)?.rotation == 270)

        var grayOpts = ConversionOptions()
        grayOpts.pdfAction = .grayscale
        grayOpts.pdfRenderDPI = 72
        let grayOuts = try await PDFEngine.processSinglePDF(inputURL: rotOuts[0], outputDirectory: tempDir, options: grayOpts)
        let grayDoc = try #require(PDFDocument(url: grayOuts[0]))
        let grayBounds = try #require(grayDoc.page(at: 0)?.bounds(for: .mediaBox))
        #expect(abs(grayBounds.width - 200) < 2)
        #expect(abs(grayBounds.height - 400) < 2)
        // Verify rotated PDF renders with non-blank content filling the swapped upright bounds (no double-rotation crop)
        let grayThumb = try #require(grayDoc.page(at: 0)?.thumbnail(of: CGSize(width: 100, height: 200), for: .mediaBox))
        let grayRep = try #require(grayThumb.tiffRepresentation.flatMap(NSBitmapImageRep.init(data:)))
        let topSample = try #require(grayRep.colorAt(x: 50, y: 20)?.usingColorSpace(.sRGB))
        let botSample = try #require(grayRep.colorAt(x: 50, y: 180)?.usingColorSpace(.sRGB))
        #expect(topSample.redComponent < 0.7) // Blue rendered as darker gray, not blank white (1.0)
        #expect(botSample.redComponent < 0.7)

        // 4. Stale videoFormat == .extractWAV must NOT break audio -> MP3 conversion via ffmpeg
        if ExternalTools.shared.ffmpegPath != nil {
            let wavURL = tempDir.appendingPathComponent("tone.wav")
            try createSampleWAV(at: wavURL, durationSeconds: 0.4)
            var staleOpts = ConversionOptions()
            staleOpts.videoFormat = .extractWAV
            staleOpts.audioFormat = .mp3
            let mp3Out = tempDir.appendingPathComponent("stale_test.mp3")
            _ = try await MediaEngine.convertAudio(inputURL: wavURL, outputURL: mp3Out, options: staleOpts)
            try await OutputVerifier.verify(url: mp3Out)
        }

        // 5. UpdateManager shellQuote safety
        let quoted = UpdateManager.shellQuote("/Applications/My 'App' $1.app")
        #expect(quoted == "'/Applications/My '\"'\"'App'\"'\"' $1.app'")
    }

    private func createSampleWAV(at url: URL, durationSeconds: Double) throws {
        let sampleRate: Int = 44100
        let numSamples = Int(Double(sampleRate) * durationSeconds)
        var data = Data()
        let byteRate = UInt32(sampleRate * 2)
        let dataSize = UInt32(numSamples * 2)

        func appendU32(_ v: UInt32) { var le = v.littleEndian; data.append(Data(bytes: &le, count: 4)) }
        func appendU16(_ v: UInt16) { var le = v.littleEndian; data.append(Data(bytes: &le, count: 2)) }

        data.append(Data("RIFF".utf8))
        appendU32(36 + dataSize)
        data.append(Data("WAVEfmt ".utf8))
        appendU32(16)
        appendU16(1) // PCM
        appendU16(1) // mono
        appendU32(UInt32(sampleRate))
        appendU32(byteRate)
        appendU16(2) // block align
        appendU16(16) // bits per sample
        data.append(Data("data".utf8))
        appendU32(dataSize)
        for i in 0..<numSamples {
            let s = Int16(sin(2.0 * .pi * 440.0 * Double(i) / Double(sampleRate)) * 8000.0)
            var le = s.littleEndian
            data.append(Data(bytes: &le, count: 2))
        }
        try data.write(to: url)
    }

    private func createSampleMP4(at url: URL) async throws {
        let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
        let settings: [String: Any] = [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: 160,
            AVVideoHeightKey: 120
        ]
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: settings)
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: input,
            sourcePixelBufferAttributes: [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32ARGB,
                kCVPixelBufferWidthKey as String: 160,
                kCVPixelBufferHeightKey as String: 120
            ]
        )
        writer.add(input)
        writer.startWriting()
        writer.startSession(atSourceTime: .zero)

        let fps: Int32 = 10
        for frame in 0..<8 {
            while !input.isReadyForMoreMediaData {
                try await Task.sleep(nanoseconds: 5_000_000)
            }
            var pb: CVPixelBuffer?
            CVPixelBufferCreate(nil, 160, 120, kCVPixelFormatType_32ARGB, nil, &pb)
            if let pb {
                adaptor.append(pb, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: fps))
            }
        }
        input.markAsFinished()
        await writer.finishWriting()
        if writer.status != .completed {
            throw writer.error ?? NSError(domain: "Test", code: 99)
        }
    }
}
