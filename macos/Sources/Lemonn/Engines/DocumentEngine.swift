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
    private static let officeFormats: Set<String> = ["pptx", "xlsx", "ods", "odp", "pages", "key", "numbers"]

    static func convert(
        inputURL: URL,
        outputURL: URL,
        targetFormat: DocumentOutputFormat
    ) async throws -> URL {
        let inputExt = inputURL.pathExtension.lowercased()

        // Optional LibreOffice for complex Office / EPUB conversions
        if officeFormats.contains(inputExt) {
            if let soffice = ExternalTools.shared.sofficePath, targetFormat == .pdf {
                let outDir = outputURL.deletingLastPathComponent()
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
                return outputURL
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
}
