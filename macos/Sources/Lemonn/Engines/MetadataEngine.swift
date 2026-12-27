// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AVFoundation
import Foundation
import ImageIO
import PDFKit

struct MetadataEngine {
    static func inspect(url: URL) async -> [MetadataEntry] {
        var entries: [MetadataEntry] = []

        // Basic file system info
        if let attrs = try? FileManager.default.attributesOfItem(atPath: url.path) {
            if let size = attrs[.size] as? Int64 {
                entries.append(MetadataEntry(
                    group: "File",
                    key: "Size",
                    value: ByteCountFormatter.string(fromByteCount: size, countStyle: .file)
                ))
            }
            if let created = attrs[.creationDate] as? Date {
                entries.append(MetadataEntry(group: "File", key: "Created", value: created.formatted()))
            }
            if let modified = attrs[.modificationDate] as? Date {
                entries.append(MetadataEntry(group: "File", key: "Modified", value: modified.formatted()))
            }
        }

        let category = FileCategory.detect(for: url)
        switch category {
        case .image:
            let imgEntries = await Task.detached(priority: .utility) { inspectImage(url: url) }.value
            entries.append(contentsOf: imgEntries)
        case .pdf:
            let pdfEntries = await Task.detached(priority: .utility) { inspectPDF(url: url) }.value
            entries.append(contentsOf: pdfEntries)
        case .video, .audio:
            entries.append(contentsOf: await inspectMedia(url: url))
        default:
            break
        }

        // If exiftool is installed, enrich with exiftool JSON output if native returned sparse metadata
        if let exiftool = ExternalTools.shared.exiftoolPath,
           let out = try? await ExternalTools.shared.runProcess(executable: exiftool, arguments: ["-G", "-s", url.path]).stdout {
            let lines = out.components(separatedBy: .newlines)
            var existingKeys = Set(entries.map { $0.key })
            for line in lines {
                guard let bracketEnd = line.firstIndex(of: "]"),
                      let colonIdx = line[bracketEnd...].firstIndex(of: ":") else { continue }
                let group = String(line[line.index(after: line.startIndex)..<bracketEnd]).trimmingCharacters(in: .whitespaces)
                let key = String(line[line.index(after: bracketEnd)..<colonIdx]).trimmingCharacters(in: .whitespaces)
                let val = String(line[line.index(after: colonIdx)...]).trimmingCharacters(in: .whitespaces)
                if !key.isEmpty && !val.isEmpty && !existingKeys.contains(key) {
                    existingKeys.insert(key)
                    entries.append(MetadataEntry(group: group, key: key, value: val))
                }
            }
        }

        return entries
    }

    static func stripPrivacyMetadata(inputURL: URL, outputURL: URL) async throws -> URL {
        let category = FileCategory.detect(for: inputURL)

        if let exiftool = ExternalTools.shared.exiftoolPath, category == .image || category == .pdf {
            try? FileManager.default.removeItem(at: outputURL)
            try FileManager.default.copyItem(at: inputURL, to: outputURL)
            _ = try await ExternalTools.shared.runProcess(
                executable: exiftool,
                arguments: ["-all=", "-overwrite_original", outputURL.path]
            )
            return outputURL
        }

        switch category {
        case .image:
            var opts = ConversionOptions()
            opts.imageStripMetadata = true
            let ext = inputURL.pathExtension.lowercased()
            switch ext {
            case "jpg", "jpeg": opts.imageFormat = .jpeg
            case "tif", "tiff": opts.imageFormat = .tiff
            case "heic", "heif": opts.imageFormat = .heic
            case "bmp": opts.imageFormat = .bmp
            case "gif": opts.imageFormat = .gif
            case "webp": opts.imageFormat = .webp
            default: opts.imageFormat = .png
            }
            opts.imageQuality = 0.95
            return try await Task.detached(priority: .userInitiated) {
                try await ImageEngine.convertImage(inputURL: inputURL, outputURL: outputURL, options: opts)
            }.value

        case .pdf:
            guard let doc = PDFDocument(url: inputURL) else {
                throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
            }
            doc.documentAttributes = [:]
            guard doc.write(to: outputURL) else {
                throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
            }
            return outputURL

        case .video, .audio:
            var opts = ConversionOptions()
            opts.mediaStripMetadata = true
            let ext = inputURL.pathExtension.lowercased()
            if category == .video {
                switch ext {
                case "mov": opts.videoFormat = .mov
                case "m4v": opts.videoFormat = .m4v
                default: opts.videoFormat = .mp4H264
                }
                return try await MediaEngine.convertVideo(inputURL: inputURL, outputURL: outputURL, options: opts)
            } else {
                switch ext {
                case "wav": opts.audioFormat = .wav
                case "aiff", "aif": opts.audioFormat = .aiff
                case "caf": opts.audioFormat = .caf
                default: opts.audioFormat = .m4a
                }
                return try await MediaEngine.convertAudio(inputURL: inputURL, outputURL: outputURL, options: opts)
            }

        default:
            throw ConverterError.unsupportedFormat("Metadata stripping for .\(inputURL.pathExtension)")
        }
    }

    private static func inspectImage(url: URL) -> [MetadataEntry] {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [String: Any] else {
            return []
        }
        var results: [MetadataEntry] = []
        for (key, value) in props.sorted(by: { $0.key < $1.key }) {
            if let nested = value as? [String: Any] {
                let cleanGroup = key.replacingOccurrences(of: "{", with: "").replacingOccurrences(of: "}", with: "")
                for (nk, nv) in nested.sorted(by: { $0.key < $1.key }) {
                    results.append(MetadataEntry(group: cleanGroup, key: nk, value: "\(nv)"))
                }
            } else {
                results.append(MetadataEntry(group: "Image", key: key, value: "\(value)"))
            }
        }
        return results
    }

    private static func inspectPDF(url: URL) -> [MetadataEntry] {
        guard let doc = PDFDocument(url: url) else { return [] }
        var results: [MetadataEntry] = [
            MetadataEntry(group: "PDF", key: "PageCount", value: "\(doc.pageCount)"),
            MetadataEntry(group: "PDF", key: "Encrypted", value: doc.isEncrypted ? "Yes" : "No")
        ]
        if let attrs = doc.documentAttributes {
            for (k, v) in attrs {
                results.append(MetadataEntry(group: "PDF", key: "\(k)", value: "\(v)"))
            }
        }
        return results
    }

    private static func inspectMedia(url: URL) async -> [MetadataEntry] {
        let asset = AVURLAsset(url: url)
        var results: [MetadataEntry] = []
        if let duration = try? await asset.load(.duration) {
            let secs = CMTimeGetSeconds(duration)
            if secs.isFinite {
                results.append(MetadataEntry(group: "Media", key: "Duration", value: String(format: "%.2f s", secs)))
            }
        }
        if let metadata = try? await asset.load(.commonMetadata) {
            for item in metadata {
                let keyName = item.commonKey?.rawValue ?? "Tag"
                if let val = try? await item.load(.stringValue), !val.isEmpty {
                    results.append(MetadataEntry(group: "Media", key: keyName, value: val))
                }
            }
        }
        return results
    }
}
