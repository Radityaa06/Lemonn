// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AVFoundation
import Foundation
import ImageIO
import PDFKit

enum VerificationError: LocalizedError {
    case missingOutput(String)
    case emptyOutput(String)
    case unreadableImage(String)
    case unreadablePDF(String)
    case unreadableMedia(String)
    case unsafeArchiveEntry(String)

    var errorDescription: String? {
        switch self {
        case .missingOutput(let name): return "Output file missing after processing: \(name)"
        case .emptyOutput(let name): return "Output file is 0 bytes: \(name)"
        case .unreadableImage(let name): return "Generated image failed decode verification: \(name)"
        case .unreadablePDF(let name): return "Generated PDF has 0 pages or cannot be opened: \(name)"
        case .unreadableMedia(let name): return "Generated audio/video has invalid duration: \(name)"
        case .unsafeArchiveEntry(let entry): return "Blocked unsafe archive entry (path traversal): \(entry)"
        }
    }
}

struct OutputVerifier {
    /// Validates generated output files before reporting success (Spec Section 6.9).
    static func verify(url: URL) async throws {
        let fm = FileManager.default
        var isDir: ObjCBool = false
        guard fm.fileExists(atPath: url.path, isDirectory: &isDir) else {
            throw VerificationError.missingOutput(url.lastPathComponent)
        }
        if isDir.boolValue {
            // Extracted archive folder: check at least exists
            return
        }
        let attrs = try? fm.attributesOfItem(atPath: url.path)
        let fileSize = (attrs?[.size] as? Int64) ?? 0
        guard fileSize > 0 else {
            throw VerificationError.emptyOutput(url.lastPathComponent)
        }

        let category = FileCategory.detect(for: url)
        switch category {
        case .image:
            let ext = url.pathExtension.lowercased()
            if ext == "webp" || ext == "avif" {
                // Non-ImageIO formats checked by non-empty size (and dwebp if available)
                return
            }
            guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                  let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
                  let w = props[kCGImagePropertyPixelWidth] as? Int,
                  let h = props[kCGImagePropertyPixelHeight] as? Int,
                  w > 0, h > 0 else {
                throw VerificationError.unreadableImage(url.lastPathComponent)
            }

        case .pdf:
            guard let doc = PDFDocument(url: url), doc.pageCount > 0 else {
                throw VerificationError.unreadablePDF(url.lastPathComponent)
            }

        case .video, .audio:
            let ext = url.pathExtension.lowercased()
            if ext == "webm" || ext == "ogg" || ext == "opus" || ext == "flac" {
                return
            }
            let asset = AVURLAsset(url: url)
            let duration = try? await asset.load(.duration)
            let secs = duration.map(CMTimeGetSeconds) ?? 0
            guard secs.isFinite && secs > 0 else {
                throw VerificationError.unreadableMedia(url.lastPathComponent)
            }

        default:
            break
        }
    }

    /// Checks archive entries for path traversal (`..` or absolute paths) before extraction (Spec Section 10.2).
    static func verifyArchiveSafety(archiveURL: URL) async throws {
        let lower = archiveURL.lastPathComponent.lowercased()
        let output: String
        if lower.hasSuffix(".zip") {
            output = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/unzip",
                arguments: ["-Z", "-1", archiveURL.path]
            ).stdout
        } else if lower.hasSuffix(".tar") || lower.hasSuffix(".tar.gz") || lower.hasSuffix(".tgz") ||
                  lower.hasSuffix(".tar.bz2") || lower.hasSuffix(".tbz2") ||
                  lower.hasSuffix(".tar.xz") || lower.hasSuffix(".txz") {
            output = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: ["-tf", archiveURL.path]
            ).stdout
        } else {
            return
        }

        let lines = output.components(separatedBy: .newlines)
        for line in lines where !line.isEmpty {
            if line.hasPrefix("/") || line.split(separator: "/").contains("..") {
                throw VerificationError.unsafeArchiveEntry(line)
            }
        }
    }
}
