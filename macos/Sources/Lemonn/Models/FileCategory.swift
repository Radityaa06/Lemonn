// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation
import UniformTypeIdentifiers

enum FileCategory: String, CaseIterable, Identifiable, Codable {
    case image = "Image"
    case pdf = "PDF"
    case document = "Document"
    case video = "Video"
    case audio = "Audio"
    case archive = "Archive"
    case other = "Other"

    var id: String { rawValue }

    var systemImage: String {
        switch self {
        case .image: return "photo.on.rectangle.angled"
        case .pdf: return "doc.richtext"
        case .document: return "doc.text"
        case .video: return "film"
        case .audio: return "waveform"
        case .archive: return "archivebox"
        case .other: return "doc"
        }
    }

    static let imageExtensions: Set<String> = [
        "png", "jpg", "jpeg", "heic", "heif", "tif", "tiff", "bmp", "gif", "webp", "avif",
        "dng", "cr2", "cr3", "nef", "arw", "raf", "orf", "rw2", "pef", "srw"
    ]

    static let rawExtensions: Set<String> = [
        "dng", "cr2", "cr3", "nef", "arw", "raf", "orf", "rw2", "pef", "srw"
    ]

    static let pdfExtensions: Set<String> = ["pdf"]

    static let documentExtensions: Set<String> = [
        "txt", "rtf", "rtfd", "html", "htm", "doc", "docx", "odt", "md", "markdown", "webarchive",
        "epub", "ppt", "pptx", "odp", "xlsx", "ods", "pages", "key", "numbers"
    ]

    static let videoExtensions: Set<String> = [
        "mp4", "mov", "m4v", "mkv", "webm", "avi", "flv", "wmv", "ts", "mpg", "mpeg"
    ]

    static let audioExtensions: Set<String> = [
        "m4a", "mp3", "wav", "aiff", "aif", "caf", "flac", "ogg", "opus", "aac", "wma"
    ]

    static let archiveExtensions: Set<String> = [
        "zip", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz"
    ]

    static func detect(for url: URL) -> FileCategory {
        var isDir: ObjCBool = false
        if FileManager.default.fileExists(atPath: url.path, isDirectory: &isDir), isDir.boolValue {
            if url.pathExtension.lowercased() == "rtfd" {
                return .document
            }
            return .other
        }
        let ext = url.pathExtension.lowercased()
        let fullName = url.lastPathComponent.lowercased()
        if fullName.hasSuffix(".tar.gz") || fullName.hasSuffix(".tar.bz2") || fullName.hasSuffix(".tar.xz") {
            return .archive
        }
        if imageExtensions.contains(ext) { return .image }
        if pdfExtensions.contains(ext) { return .pdf }
        if documentExtensions.contains(ext) { return .document }
        if videoExtensions.contains(ext) { return .video }
        if audioExtensions.contains(ext) { return .audio }
        if archiveExtensions.contains(ext) { return .archive }
        return .other
    }
}

enum ToolMode: String, CaseIterable, Identifiable {
    case convert = "Convert"
    case pdfTools = "PDF Tools"
    case mediaTools = "Media Tools"
    case archive = "Archive"
    case privacy = "Privacy & Metadata"

    var id: String { rawValue }

    var systemImage: String {
        switch self {
        case .convert: return "arrow.triangle.2.circlepath"
        case .pdfTools: return "doc.viewfinder"
        case .mediaTools: return "scissors"
        case .archive: return "archivebox"
        case .privacy: return "lock.shield"
        }
    }
}
