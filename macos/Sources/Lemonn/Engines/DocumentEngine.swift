// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import Foundation
import WebKit

@MainActor
private final class HTMLPDFRenderer: NSObject, WKNavigationDelegate {
    private static var activeRenderers: Set<HTMLPDFRenderer> = []
    private var webView: WKWebView?
    private var continuation: CheckedContinuation<Data, Error>?
    private var timeoutTask: Task<Void, Never>?

    func render(htmlString: String, baseURL: URL?) async throws -> Data {
        try await withCheckedThrowingContinuation { continuation in
            Self.activeRenderers.insert(self)
            self.continuation = continuation
            let config = WKWebViewConfiguration()
            let view = WKWebView(frame: NSRect(x: 0, y: 0, width: 816, height: 1056), configuration: config)
            view.navigationDelegate = self
            self.webView = view
            self.timeoutTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: 15_000_000_000)
                self?.finish(with: .failure(ConverterError.failedToWriteOutput("PDF rendering timed out.")))
            }
            view.loadHTMLString(htmlString, baseURL: baseURL)
        }
    }

    private func finish(with result: Result<Data, Error>) {
        timeoutTask?.cancel()
        timeoutTask = nil
        guard let cont = continuation else { return }
        continuation = nil
        webView?.stopLoading()
        webView?.navigationDelegate = nil
        webView = nil
        Self.activeRenderers.remove(self)
        cont.resume(with: result)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        // Leave rect unset (.null) so multi-page documents render their full height without clipping.
        let pdfConfig = WKPDFConfiguration()
        webView.createPDF(configuration: pdfConfig) { [weak self] result in
            guard let self else { return }
            self.finish(with: result)
        }
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        finish(with: .failure(error))
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        finish(with: .failure(error))
    }
}

struct DocumentEngine {
    private static let textutilFormats: Set<String> = ["txt", "rtf", "rtfd", "html", "htm", "doc", "docx", "odt", "webarchive"]
    private static let officeFormats: Set<String> = ["ppt", "pptx", "xlsx", "ods", "odp", "pages", "key", "numbers"]

    static func convert(
        inputURL: URL,
        outputURL: URL,
        targetFormat: DocumentOutputFormat
    ) async throws -> URL {
        let inputExt = inputURL.pathExtension.lowercased()

        // Tier 1: Optional LibreOffice for pixel-exact Office -> PDF when installed & working
        if officeFormats.contains(inputExt) {
            if let soffice = ExternalTools.shared.sofficePath, targetFormat == .pdf {
                let outDir = outputURL.deletingLastPathComponent()
                do {
                    _ = try await ExternalTools.shared.runProcess(
                        executable: soffice,
                        arguments: ["--headless", "--convert-to", "pdf", "--outdir", outDir.path, inputURL.path]
                    )
                    let produced = outDir
                        .appendingPathComponent(inputURL.deletingPathExtension().lastPathComponent)
                        .appendingPathExtension("pdf")
                    if produced != outputURL && FileManager.default.fileExists(atPath: produced.path) {
                        try? FileManager.default.removeItem(at: outputURL)
                        try FileManager.default.moveItem(at: produced, to: outputURL)
                    }
                    if FileManager.default.fileExists(atPath: outputURL.path),
                       let attrs = try? FileManager.default.attributesOfItem(atPath: outputURL.path),
                       (attrs[.size] as? Int ?? 0) > 0 {
                        return outputURL
                    }
                } catch {
                    // Broken or missing LibreOffice app bundle — fall through to built-in pure-Swift engine for ppt/pptx
                    if inputExt != "pptx" && inputExt != "ppt" {
                        throw error
                    }
                }
            }

            // Tier 2: Built-in pure-Swift PPTX & legacy PPT engine (works with ZERO external tools!)
            if inputExt == "pptx" || inputExt == "ppt" {
                return try await convertPresentationBuiltIn(
                    inputURL: inputURL,
                    outputURL: outputURL,
                    inputExt: inputExt,
                    targetFormat: targetFormat
                )
            }

            throw ConverterError.missingOptionalTool(
                tool: "LibreOffice (soffice)",
                brewFormula: "--cask libreoffice",
                purpose: "Converting .\(inputExt) files"
            )
        }

        if inputExt == "epub" {
            if let pandoc = ExternalTools.shared.pandocPath, targetFormat != .pdf {
                _ = try await ExternalTools.shared.runProcess(
                    executable: pandoc,
                    arguments: [inputURL.path, "-o", outputURL.path]
                )
                return outputURL
            }
            throw ConverterError.missingOptionalTool(
                tool: "pandoc",
                brewFormula: "pandoc",
                purpose: "EPUB conversion"
            )
        }

        // Markdown input handling
        if inputExt == "md" || inputExt == "markdown" {
            let mdText = try String(contentsOf: inputURL, encoding: .utf8)
            if targetFormat == .txt {
                try mdText.write(to: outputURL, atomically: true, encoding: .utf8)
                return outputURL
            }
            let html = markdownToStyledHTML(mdText, title: inputURL.deletingPathExtension().lastPathComponent)
            if targetFormat == .html {
                try html.write(to: outputURL, atomically: true, encoding: .utf8)
                return outputURL
            }
            if targetFormat == .pdf {
                let pdfData = try await renderHTMLToPDF(html: html, baseURL: inputURL.deletingLastPathComponent())
                try pdfData.write(to: outputURL)
                return outputURL
            }
            // md -> html -> rtf/doc/docx/odt via textutil
            let tmpHTML = FileManager.default.temporaryDirectory
                .appendingPathComponent(UUID().uuidString)
                .appendingPathExtension("html")
            defer { try? FileManager.default.removeItem(at: tmpHTML) }
            try html.write(to: tmpHTML, atomically: true, encoding: .utf8)
            return try await runTextUtil(inputURL: tmpHTML, outputURL: outputURL, targetExt: targetFormat.fileExtension)
        }

        // Standard textutil-supported inputs -> PDF
        if targetFormat == .pdf {
            if inputExt == "html" || inputExt == "htm" {
                let html = try String(contentsOf: inputURL, encoding: .utf8)
                let pdfData = try await renderHTMLToPDF(html: html, baseURL: inputURL.deletingLastPathComponent())
                try pdfData.write(to: outputURL)
                return outputURL
            }
            if inputExt == "txt" {
                let txt = try String(contentsOf: inputURL, encoding: .utf8)
                let escaped = escapeHTML(txt)
                let html = """
                <!doctype html><html><head><meta charset="utf-8"><style>
                body { font-family: -apple-system, BlinkMacSystemFont, "SF Pro Text", sans-serif; font-size: 12pt; line-height: 1.5; margin: 40px; color: #1d1d1f; white-space: pre-wrap; }
                </style></head><body>\(escaped)</body></html>
                """
                let pdfData = try await renderHTMLToPDF(html: html, baseURL: inputURL.deletingLastPathComponent())
                try pdfData.write(to: outputURL)
                return outputURL
            }
            if textutilFormats.contains(inputExt) {
                let tmpHTML = FileManager.default.temporaryDirectory
                    .appendingPathComponent(UUID().uuidString)
                    .appendingPathExtension("html")
                defer { try? FileManager.default.removeItem(at: tmpHTML) }
                _ = try await runTextUtil(inputURL: inputURL, outputURL: tmpHTML, targetExt: "html")
                let html = try String(contentsOf: tmpHTML, encoding: .utf8)
                let pdfData = try await renderHTMLToPDF(html: html, baseURL: inputURL.deletingLastPathComponent())
                try pdfData.write(to: outputURL)
                return outputURL
            }
        }

        // textutil direct conversion
        if textutilFormats.contains(inputExt) {
            return try await runTextUtil(inputURL: inputURL, outputURL: outputURL, targetExt: targetFormat.fileExtension)
        }

        if let pandoc = ExternalTools.shared.pandocPath {
            _ = try await ExternalTools.shared.runProcess(
                executable: pandoc,
                arguments: [inputURL.path, "-o", outputURL.path]
            )
            return outputURL
        }

        throw ConverterError.unsupportedFormat("\(inputExt) -> \(targetFormat.rawValue)")
    }

    private static func runTextUtil(inputURL: URL, outputURL: URL, targetExt: String) async throws -> URL {
        _ = try await ExternalTools.shared.runProcess(
            executable: "/usr/bin/textutil",
            arguments: ["-convert", targetExt, inputURL.path, "-output", outputURL.path]
        )
        return outputURL
    }

    @MainActor
    private static func renderHTMLToPDF(html: String, baseURL: URL?) async throws -> Data {
        let renderer = HTMLPDFRenderer()
        return try await renderer.render(htmlString: html, baseURL: baseURL)
    }

    private static func escapeHTML(_ str: String) -> String {
        str
            .replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
    }

    private static func markdownToStyledHTML(_ markdown: String, title: String) -> String {
        let lines = markdown.components(separatedBy: .newlines)
        var bodyParts: [String] = []
        var inCodeBlock = false
        var inList = false

        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.hasPrefix("```") {
                if inList {
                    bodyParts.append("</ul>")
                    inList = false
                }
                if inCodeBlock {
                    bodyParts.append("</code></pre>")
                    inCodeBlock = false
                } else {
                    bodyParts.append("<pre><code>")
                    inCodeBlock = true
                }
                continue
            }
            if inCodeBlock {
                bodyParts.append(escapeHTML(line))
                continue
            }

            if trimmed.isEmpty {
                if inList {
                    bodyParts.append("</ul>")
                    inList = false
                }
                continue
            }

            if trimmed.hasPrefix("### ") {
                if inList { bodyParts.append("</ul>"); inList = false }
                bodyParts.append("<h3>\(inlineMarkdown(String(trimmed.dropFirst(4))))</h3>")
            } else if trimmed.hasPrefix("## ") {
                if inList { bodyParts.append("</ul>"); inList = false }
                bodyParts.append("<h2>\(inlineMarkdown(String(trimmed.dropFirst(3))))</h2>")
            } else if trimmed.hasPrefix("# ") {
                if inList { bodyParts.append("</ul>"); inList = false }
                bodyParts.append("<h1>\(inlineMarkdown(String(trimmed.dropFirst(2))))</h1>")
            } else if trimmed.hasPrefix("- ") || trimmed.hasPrefix("* ") {
                if !inList {
                    bodyParts.append("<ul>")
                    inList = true
                }
                bodyParts.append("<li>\(inlineMarkdown(String(trimmed.dropFirst(2))))</li>")
            } else if trimmed.hasPrefix("> ") {
                if inList { bodyParts.append("</ul>"); inList = false }
                bodyParts.append("<blockquote>\(inlineMarkdown(String(trimmed.dropFirst(2))))</blockquote>")
            } else {
                if inList { bodyParts.append("</ul>"); inList = false }
                bodyParts.append("<p>\(inlineMarkdown(trimmed))</p>")
            }
        }
        if inList { bodyParts.append("</ul>") }
        if inCodeBlock { bodyParts.append("</code></pre>") }

        return """
        <!doctype html>
        <html>
        <head>
        <meta charset="utf-8">
        <title>\(escapeHTML(title))</title>
        <style>
          body { font-family: -apple-system, BlinkMacSystemFont, "SF Pro Text", sans-serif; line-height: 1.6; color: #1d1d1f; margin: 40px; font-size: 11.5pt; }
          h1, h2, h3 { color: #111; margin-top: 1.2em; }
          h1 { border-bottom: 1px solid #e5e5ea; padding-bottom: 6px; }
          code { font-family: "SF Mono", Menlo, monospace; background: #f5f5f7; padding: 2px 5px; border-radius: 4px; font-size: 10pt; }
          pre { background: #f5f5f7; padding: 12px; border-radius: 8px; overflow-x: auto; }
          pre code { background: transparent; padding: 0; }
          blockquote { border-left: 3px solid #ff7a00; padding-left: 12px; color: #555; margin-left: 0; }
        </style>
        </head>
        <body>\(bodyParts.joined(separator: "\n"))</body>
        </html>
        """
    }

    private static func inlineMarkdown(_ text: String) -> String {
        var result = escapeHTML(text)
        // Bold **text**
        if let regex = try? NSRegularExpression(pattern: "\\*\\*(.+?)\\*\\*") {
            result = regex.stringByReplacingMatches(in: result, range: NSRange(result.startIndex..., in: result), withTemplate: "<strong>$1</strong>")
        }
        // Italic *text*
        if let regex = try? NSRegularExpression(pattern: "\\*(.+?)\\*") {
            result = regex.stringByReplacingMatches(in: result, range: NSRange(result.startIndex..., in: result), withTemplate: "<em>$1</em>")
        }
        // Inline code `code`
        if let regex = try? NSRegularExpression(pattern: "`([^`]+)`") {
            result = regex.stringByReplacingMatches(in: result, range: NSRange(result.startIndex..., in: result), withTemplate: "<code>$1</code>")
        }
        return result
    }

    // MARK: - Built-in Pure-Swift PPTX & Legacy PPT Engine (Zero LibreOffice Required)

    struct ParsedSlide {
        let index: Int
        var title: String
        var lines: [String]
        var notes: [String]
        var imageFileURLs: [URL]
    }

    static func convertPresentationBuiltIn(
        inputURL: URL,
        outputURL: URL,
        inputExt: String,
        targetFormat: DocumentOutputFormat
    ) async throws -> URL {
        let title = inputURL.deletingPathExtension().lastPathComponent
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("lemonn_ppt_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: workDir) }

        let slides: [ParsedSlide]
        if inputExt == "pptx" {
            slides = try await extractPptxSlides(from: inputURL, workDir: workDir)
        } else {
            slides = try extractLegacyPptSlides(from: inputURL, title: title)
        }

        if targetFormat == .txt {
            let text = renderSlidesToText(slides, title: title)
            try text.write(to: outputURL, atomically: true, encoding: .utf8)
            return outputURL
        }

        let html = renderSlidesToHTML(slides, title: title, workDir: workDir)
        if targetFormat == .html {
            try html.write(to: outputURL, atomically: true, encoding: .utf8)
            return outputURL
        }

        if targetFormat == .pdf {
            let pdfData = try await renderHTMLToPDF(html: html, baseURL: workDir)
            try pdfData.write(to: outputURL)
            return outputURL
        }

        // rtf, doc, docx, odt via built-in macOS textutil
        let tmpHTML = workDir.appendingPathComponent("slides.html")
        try html.write(to: tmpHTML, atomically: true, encoding: .utf8)
        return try await runTextUtil(inputURL: tmpHTML, outputURL: outputURL, targetExt: targetFormat.fileExtension)
    }

    static func extractPptxSlides(from inputURL: URL, workDir: URL) async throws -> [ParsedSlide] {
        _ = try await ExternalTools.shared.runProcess(
            executable: "/usr/bin/unzip",
            arguments: ["-q", "-o", inputURL.path, "-d", workDir.path]
        )
        let slidesDir = workDir.appendingPathComponent("ppt/slides", isDirectory: true)
        let fm = FileManager.default
        guard fm.fileExists(atPath: slidesDir.path) else {
            return [ParsedSlide(index: 1, title: inputURL.deletingPathExtension().lastPathComponent, lines: ["No slide XML found inside presentation."], notes: [], imageFileURLs: [])]
        }

        let slideFiles = try fm.contentsOfDirectory(at: slidesDir, includingPropertiesForKeys: nil)
            .filter { $0.pathExtension.lowercased() == "xml" && $0.lastPathComponent.lowercased().hasPrefix("slide") }
            .sorted { a, b in
                let na = Int(a.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? 0
                let nb = Int(b.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? 0
                return na < nb
            }

        var parsed: [ParsedSlide] = []
        for (idx, slideURL) in slideFiles.enumerated() {
            let slideNum = Int(slideURL.deletingPathExtension().lastPathComponent.filter(\.isNumber)) ?? (idx + 1)
            let data = try Data(contentsOf: slideURL)
            let textParser = SlideXMLParagraphParser(data: data)
            let paragraphs = textParser.parse()

            let firstTitle = paragraphs.first?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "Slide \(slideNum)"
            let bodyLines = Array(paragraphs.dropFirst()).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

            // Parse optional speaker notes
            let notesURL = workDir.appendingPathComponent("ppt/notesSlides/notesSlide\(slideNum).xml")
            var notes: [String] = []
            if let notesData = try? Data(contentsOf: notesURL) {
                notes = SlideXMLParagraphParser(data: notesData).parse().filter { line in
                    let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
                    return !t.isEmpty && Int(t) == nil
                }
            }

            // Parse optional embedded slide images via relationship file
            var images: [URL] = []
            let relsURL = workDir.appendingPathComponent("ppt/slides/_rels/slide\(slideNum).xml.rels")
            if let relsData = try? Data(contentsOf: relsURL) {
                let targets = SlideRelsImageParser(data: relsData).parse()
                for target in targets {
                    let normalized = target.replacingOccurrences(of: "../", with: "ppt/")
                    let imgURL = workDir.appendingPathComponent(normalized)
                    if fm.fileExists(atPath: imgURL.path) {
                        images.append(imgURL)
                    }
                }
            }

            parsed.append(ParsedSlide(index: slideNum, title: firstTitle, lines: bodyLines, notes: notes, imageFileURLs: images))
        }

        if parsed.isEmpty {
            return [ParsedSlide(index: 1, title: inputURL.deletingPathExtension().lastPathComponent, lines: ["Presentation contains no readable slides."], notes: [], imageFileURLs: [])]
        }
        return parsed
    }

    static func extractLegacyPptSlides(from inputURL: URL, title: String) throws -> [ParsedSlide] {
        let data = try Data(contentsOf: inputURL)
        let ignoredTerms: Set<String> = [
            "root entry", "current user", "powerpoint document", "summaryinformation",
            "documentsummaryinformation", "pictures", "times new roman", "calibri", "arial",
            "comic sans ms", "courier new", "ms sans serif", "wingdings", "symbol",
            "tahoma", "verdana", "georgia", "cambria", "segoe ui", "microsoft powerpoint",
            "blank presentation", "default design", "click to edit master"
        ]

        var collected: [String] = []
        var seen = Set<String>()

        func pushCandidate(_ raw: String) {
            let trimmed = raw
                .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmed.count >= 4, trimmed.count <= 400 else { return }
            let lower = trimmed.lowercased()
            if ignoredTerms.contains(lower) { return }
            if lower.hasPrefix("http://schemas.") || lower.hasPrefix("urn:") || lower.hasPrefix("ppt/") { return }
            let letters = trimmed.unicodeScalars.filter { CharacterSet.letters.contains($0) }.count
            guard letters >= 3, Double(letters) / Double(max(1, trimmed.count)) >= 0.45 else { return }
            if seen.insert(lower).inserted {
                collected.append(trimmed)
            }
        }

        // Pass 1: Extract UTF-16LE text runs (PowerPoint 97-2003 TextCharsAtom)
        let bytes = [UInt8](data)
        var i = 0
        var utf16Buf: [UInt16] = []
        while i + 1 < bytes.count {
            let unit = UInt16(bytes[i]) | (UInt16(bytes[i + 1]) << 8)
            let isPrintable = (unit >= 0x20 && unit <= 0x7E) || (unit >= 0x00A0 && unit <= 0x024F) || unit == 0x09
            if isPrintable {
                utf16Buf.append(unit)
                i += 2
            } else {
                if utf16Buf.count >= 4 {
                    pushCandidate(String(utf16CodeUnits: utf16Buf, count: utf16Buf.count))
                }
                utf16Buf.removeAll(keepingCapacity: true)
                i += (unit == 0x000A || unit == 0x000D) ? 2 : 1
            }
        }
        if utf16Buf.count >= 4 {
            pushCandidate(String(utf16CodeUnits: utf16Buf, count: utf16Buf.count))
        }

        // Pass 2: Extract ASCII text runs (PowerPoint 97-2003 TextBytesAtom)
        if collected.count < 3 {
            var asciiBuf: [UInt8] = []
            for b in bytes {
                if b >= 0x20 && b <= 0x7E {
                    asciiBuf.append(b)
                } else {
                    if asciiBuf.count >= 6, let s = String(bytes: asciiBuf, encoding: .ascii) {
                        pushCandidate(s)
                    }
                    asciiBuf.removeAll(keepingCapacity: true)
                }
            }
            if asciiBuf.count >= 6, let s = String(bytes: asciiBuf, encoding: .ascii) {
                pushCandidate(s)
            }
        }

        if collected.isEmpty {
            return [ParsedSlide(
                index: 1,
                title: title,
                lines: ["Legacy .ppt binary contained no extractable text. Install LibreOffice for exact visual slide rendering."],
                notes: [],
                imageFileURLs: []
            )]
        }

        // Group clean text runs into readable slide-sized cards (~8 lines per page)
        let chunkSize = 8
        var slides: [ParsedSlide] = []
        var offset = 0
        var idx = 1
        while offset < collected.count {
            let slice = Array(collected[offset..<min(collected.count, offset + chunkSize)])
            slides.append(ParsedSlide(index: idx, title: slice.first ?? title, lines: Array(slice.dropFirst()), notes: [], imageFileURLs: []))
            offset += chunkSize
            idx += 1
        }
        return slides
    }

    private static func renderSlidesToText(_ slides: [ParsedSlide], title: String) -> String {
        var out: [String] = [title, String(repeating: "=", count: max(12, title.count)), ""]
        for s in slides {
            out.append("--- Slide \(s.index): \(s.title) ---")
            for line in s.lines {
                out.append("• \(line)")
            }
            if !s.notes.isEmpty {
                out.append("")
                out.append("Notes: \(s.notes.joined(separator: " "))")
            }
            out.append("")
        }
        return out.joined(separator: "\n")
    }

    private static func renderSlidesToHTML(_ slides: [ParsedSlide], title: String, workDir: URL) -> String {
        let cards = slides.map { s -> String in
            let bullets = s.lines.map { "<li>\(escapeHTML($0))</li>" }.joined(separator: "\n")
            let images = s.imageFileURLs.map { url -> String in
                let rel = url.path.replacingOccurrences(of: workDir.path + "/", with: "")
                return "<img class=\"slide-img\" src=\"\(escapeHTML(rel))\" alt=\"Slide image\" />"
            }.joined(separator: "\n")
            let notesBlock = s.notes.isEmpty ? "" : "<div class=\"notes\"><strong>Speaker Notes:</strong> \(escapeHTML(s.notes.joined(separator: " ")))</div>"
            return """
            <section class="slide">
              <div class="slide-meta">Slide \(s.index) of \(slides.count)</div>
              <h1>\(escapeHTML(s.title))</h1>
              \(bullets.isEmpty ? "" : "<ul>\(bullets)</ul>")
              \(images)
              \(notesBlock)
            </section>
            """
        }.joined(separator: "\n")

        return """
        <!doctype html>
        <html>
        <head>
        <meta charset="utf-8">
        <title>\(escapeHTML(title))</title>
        <style>
          @page { size: 11in 6.2in; margin: 0.35in; }
          body { font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", sans-serif; margin: 0; background: #ffffff; color: #1d1d1f; }
          .slide { page-break-after: always; padding: 34px 44px; min-height: 5.2in; box-sizing: border-box; border: 1px solid #e6e4de; border-radius: 14px; background: linear-gradient(180deg,#fffdf8,#f8f5ec); margin-bottom: 18px; }
          .slide:last-child { page-break-after: auto; }
          .slide-meta { font-size: 9pt; font-weight: 700; letter-spacing: 0.08em; text-transform: uppercase; color: #8c6d00; margin-bottom: 10px; }
          h1 { font-size: 24pt; line-height: 1.2; margin: 0 0 18px 0; color: #181816; }
          ul { margin: 0; padding-left: 22px; font-size: 14pt; line-height: 1.55; }
          li { margin-bottom: 8px; }
          .slide-img { max-width: 100%; max-height: 2.8in; border-radius: 8px; margin-top: 14px; display: block; }
          .notes { margin-top: 18px; padding-top: 10px; border-top: 1px dashed #d6d2c6; font-size: 9.5pt; color: #57534e; }
        </style>
        </head>
        <body>\(cards)</body>
        </html>
        """
    }
}

final class SlideXMLParagraphParser: NSObject, XMLParserDelegate {
    private let data: Data
    private var paragraphs: [String] = []
    private var inParagraph = false
    private var inTextNode = false
    private var currentParagraph = ""

    init(data: Data) {
        self.data = data
    }

    func parse() -> [String] {
        let parser = XMLParser(data: data)
        parser.delegate = self
        parser.parse()
        return paragraphs
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        if elementName == "a:p" || elementName.hasSuffix(":p") {
            inParagraph = true
            currentParagraph = ""
        } else if inParagraph && (elementName == "a:t" || elementName.hasSuffix(":t")) {
            inTextNode = true
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inTextNode {
            currentParagraph += string
        }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        if elementName == "a:t" || elementName.hasSuffix(":t") {
            inTextNode = false
        } else if elementName == "a:p" || elementName.hasSuffix(":p") {
            let trimmed = currentParagraph.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty {
                paragraphs.append(trimmed)
            }
            inParagraph = false
            currentParagraph = ""
        }
    }
}

final class SlideRelsImageParser: NSObject, XMLParserDelegate {
    private let data: Data
    private var imageTargets: [String] = []

    init(data: Data) {
        self.data = data
    }

    func parse() -> [String] {
        let parser = XMLParser(data: data)
        parser.delegate = self
        parser.parse()
        return imageTargets
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        guard elementName == "Relationship",
              let type = attributeDict["Type"],
              type.contains("/image"),
              let target = attributeDict["Target"] else { return }
        imageTargets.append(target)
    }
}
