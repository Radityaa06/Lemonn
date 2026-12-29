// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation
import UniformTypeIdentifiers

enum ImageOutputFormat: String, CaseIterable, Identifiable, Codable {
    case png = "PNG"
    case jpeg = "JPEG"
    case heic = "HEIC"
    case avif = "AVIF"
    case tiff = "TIFF"
    case bmp = "BMP"
    case gif = "GIF"
    case jp2 = "JP2"
    case icns = "ICNS"
    case pdf = "PDF"
    case webp = "WebP"

    var id: String { rawValue }

    var fileExtension: String {
        switch self {
        case .png: return "png"
        case .jpeg: return "jpg"
        case .heic: return "heic"
        case .avif: return "avif"
        case .tiff: return "tiff"
        case .bmp: return "bmp"
        case .gif: return "gif"
        case .jp2: return "jp2"
        case .icns: return "icns"
        case .pdf: return "pdf"
        case .webp: return "webp"
        }
    }

    var utType: UTType? {
        switch self {
        case .png: return .png
        case .jpeg: return .jpeg
        case .heic: return .heic
        case .avif: return UTType("public.avif") ?? UTType(filenameExtension: "avif")
        case .tiff: return .tiff
        case .bmp: return .bmp
        case .gif: return .gif
        case .jp2: return UTType("public.jpeg-2000") ?? UTType(filenameExtension: "jp2")
        case .icns: return .icns
        case .pdf: return .pdf
        case .webp: return UTType("org.webmproject.webp") ?? UTType(filenameExtension: "webp")
        }
    }

    var requiresExternalTool: Bool {
        self == .webp
    }

    var supportsLossyQuality: Bool {
        self == .jpeg || self == .heic || self == .webp || self == .avif || self == .jp2
    }
}

enum ImageResizeMode: String, CaseIterable, Identifiable, Codable {
    case original = "Original Size"
    case maxDimension = "Max Width / Height"
    case percentage = "Percentage Scale"
    case preset1080p = "1920px (Full HD)"
    case preset4K = "3840px (4K)"
    case presetSocialSquare = "1080x1080 (Square)"

    var id: String { rawValue }
}

enum DocumentOutputFormat: String, CaseIterable, Identifiable, Codable {
    case pdf = "PDF"
    case txt = "TXT"
    case rtf = "RTF"
    case html = "HTML"
    case docx = "DOCX"
    case doc = "DOC"
    case odt = "ODT"

    var id: String { rawValue }

    var fileExtension: String { rawValue.lowercased() }
}

enum PDFActionMode: String, CaseIterable, Identifiable, Codable {
    case toImages = "PDF to Images"
    case toTXT = "PDF to TXT"
    case toMarkdown = "PDF to Markdown"
    case toHTML = "PDF to HTML"
    case toRTF = "PDF to RTF"
    case toDOCX = "PDF to DOCX"
    case merge = "Merge PDFs"
    case splitAll = "Split All Pages"
    case extractRange = "Extract Page Range"
    case compress = "Compress PDF"
    case grayscale = "Grayscale PDF"
    case reversePages = "Reverse Pages"
    case rotate = "Rotate Pages"
    case watermark = "Add Text Watermark"
    case stripMetadata = "Strip Metadata"

    var id: String { rawValue }
}

enum VideoOutputFormat: String, CaseIterable, Identifiable, Codable {
    case mp4H264 = "MP4 (H.264)"
    case mp4HEVC = "MP4 (HEVC)"
    case mp4_1080p = "MP4 (1080p)"
    case mp4_720p = "MP4 (720p)"
    case mov = "MOV"
    case m4v = "M4V"
    case extractM4A = "Extract Audio (M4A)"
    case extractWAV = "Extract Audio (WAV)"
    case snapshotPNG = "Snapshot Frame (PNG)"
    case gif = "Animated GIF"
    case webm = "WebM (FFmpeg)"

    var id: String { rawValue }

    var fileExtension: String {
        switch self {
        case .mp4H264, .mp4HEVC, .mp4_1080p, .mp4_720p: return "mp4"
        case .mov: return "mov"
        case .m4v: return "m4v"
        case .extractM4A: return "m4a"
        case .extractWAV: return "wav"
        case .snapshotPNG: return "png"
        case .gif: return "gif"
        case .webm: return "webm"
        }
    }

    var requiresFFmpeg: Bool {
        self == .webm
    }
}

enum AudioOutputFormat: String, CaseIterable, Identifiable, Codable {
    case m4a = "M4A (AAC)"
    case wav = "WAV (PCM)"
    case aiff = "AIFF"
    case caf = "CAF"
    case mp3 = "MP3 (FFmpeg)"
    case flac = "FLAC (FFmpeg)"
    case ogg = "OGG Vorbis (FFmpeg)"
    case opus = "Opus (FFmpeg)"

    var id: String { rawValue }

    var fileExtension: String {
        switch self {
        case .m4a: return "m4a"
        case .wav: return "wav"
        case .aiff: return "aiff"
        case .caf: return "caf"
        case .mp3: return "mp3"
        case .flac: return "flac"
        case .ogg: return "ogg"
        case .opus: return "opus"
        }
    }

    var requiresFFmpeg: Bool {
        self == .mp3 || self == .flac || self == .ogg || self == .opus
    }
}

enum ArchiveFormat: String, CaseIterable, Identifiable, Codable {
    case zip = "ZIP"
    case tarGz = "TAR.GZ"
    case tarBz2 = "TAR.BZ2"
    case tarXz = "TAR.XZ"
    case tar = "TAR"

    var id: String { rawValue }

    var fileExtension: String {
        switch self {
        case .zip: return "zip"
        case .tarGz: return "tar.gz"
        case .tarBz2: return "tar.bz2"
        case .tarXz: return "tar.xz"
        case .tar: return "tar"
        }
    }
}

enum ArchiveAction: String, CaseIterable, Identifiable, Codable {
    case compress = "Compress to Archive"
    case extract = "Extract Archive"

    var id: String { rawValue }
}

enum OutputDestination: String, CaseIterable, Identifiable, Codable {
    case sameFolder = "Same Folder as Source"
    case downloads = "Downloads Folder"
    case desktop = "Desktop"
    case custom = "Custom Folder"

    var id: String { rawValue }
}

struct ConversionOptions: Codable {
    // General output
    var outputDestination: OutputDestination = .sameFolder
    var customOutputFolderPath: String = ""
    var filenameSuffix: String = "_converted"
    var overwriteExisting: Bool = false
    var replaceOriginalMoveToTrash: Bool = false
    var revealInFinderOnFinish: Bool = false

    // Image options
    var imageFormat: ImageOutputFormat = .png
    var imageQuality: Double = 0.85
    var useTargetSizeKB: Bool = false
    var targetSizeKB: Int = 500
    var imageResizeMode: ImageResizeMode = .original
    var maxWidth: Int = 1920
    var maxHeight: Int = 1920
    var scalePercentage: Double = 50
    var imageStripMetadata: Bool = true
    var imageCombineToSinglePDF: Bool = false
    var imageWatermarkEnabled: Bool = false
    var imageWatermarkText: String = "Lemonn"
    var imageWatermarkOpacity: Double = 0.35
    var imageBrightness: Double = 0.0     // -0.5 to 0.5
    var imageContrast: Double = 1.0       // 0.5 to 1.5
    var imageSaturation: Double = 1.0     // 0.0 to 2.0
    var imageGrayscale: Bool = false
    var imageRotateDegrees: Int = 0       // 0, 90, 180, 270

    // Document & Presentation options
    var documentFormat: DocumentOutputFormat = .pdf
    var slidesAction: SlidesActionMode = .convert

    // PDF options
    var pdfAction: PDFActionMode = .toImages
    var pdfImageFormat: ImageOutputFormat = .png
    var pdfRenderDPI: Double = 150
    var pdfCompressionQuality: Double = 0.65
    var pdfPageRange: String = "1-3"
    var pdfRotationDegrees: Int = 90
    var pdfWatermarkText: String = "CONFIDENTIAL"

    // Video / Audio options
    var videoFormat: VideoOutputFormat = .mp4H264
    var audioFormat: AudioOutputFormat = .m4a
    var mediaTrimEnabled: Bool = false
    var mediaTrimStartSeconds: Double = 0
    var mediaTrimEndSeconds: Double = 15
    var mediaSpeedMultiplier: Double = 1.0
    var videoSnapshotTimeSeconds: Double = 1.0
    var mediaStripMetadata: Bool = true

    // Archive options
    var archiveAction: ArchiveAction = .compress
    var archiveFormat: ArchiveFormat = .zip
    var archiveBundleName: String = "Archive"
}
