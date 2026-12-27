// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

enum ConverterError: LocalizedError {
    case unsupportedFormat(String)
    case missingOptionalTool(tool: String, brewFormula: String, purpose: String)
    case failedToLoadInput(String)
    case failedToWriteOutput(String)
    case invalidParameter(String)
    case processFailed(command: String, stderr: String)

    var errorDescription: String? {
        switch self {
        case .unsupportedFormat(let msg):
            return "Unsupported format: \(msg)"
        case .missingOptionalTool(let tool, let formula, let purpose):
            return "\(purpose) requires free open-source '\(tool)'. Install via Homebrew: brew install \(formula)"
        case .failedToLoadInput(let msg):
            return "Could not read input file: \(msg)"
        case .failedToWriteOutput(let msg):
            return "Could not write output file: \(msg)"
        case .invalidParameter(let msg):
            return "Invalid option: \(msg)"
        case .processFailed(let command, let stderr):
            let trimmed = stderr.trimmingCharacters(in: .whitespacesAndNewlines)
            return "\(command) failed: \(trimmed.isEmpty ? "unknown error" : trimmed)"
        }
    }
}

struct OptionalToolStatus: Identifiable, Equatable {
    let id: String
    let name: String
    let executablePath: String?
    let brewFormula: String
    let unlocksDescription: String

    var isInstalled: Bool { executablePath != nil }
}

final class ExternalTools: @unchecked Sendable {
    static let shared = ExternalTools()

    private let lock = NSLock()
    private var cachedPaths: [String: String?] = [:]
    private var didPopulateCache = false

    private let searchDirectories = [
        "/opt/homebrew/bin",
        "/usr/local/bin",
        "/usr/bin",
        "/bin",
        "/Applications/LibreOffice.app/Contents/MacOS"
    ]

    private init() {
        refreshCache()
    }

    /// Scans filesystem once and caches results so UI body passes never run synchronous stat() syscalls.
    func refreshCache() {
        let map: [String: String?] = [
            "ffmpeg": scanExecutable(["ffmpeg"]),
            "cwebp": scanExecutable(["cwebp"]),
            "dwebp": scanExecutable(["dwebp"]),
            "exiftool": scanExecutable(["exiftool"]),
            "pandoc": scanExecutable(["pandoc"]),
            "soffice": scanExecutable(["soffice"])
        ]
        lock.lock()
        cachedPaths = map
        didPopulateCache = true
        lock.unlock()
    }

    private func cachedPath(for key: String) -> String? {
        lock.lock()
        if !didPopulateCache {
            lock.unlock()
            refreshCache()
            lock.lock()
        }
        let val = cachedPaths[key] ?? nil
        lock.unlock()
        return val
    }

    private func scanExecutable(_ names: [String]) -> String? {
        let fm = FileManager.default
        var dirs = searchDirectories
        if let pathEnv = ProcessInfo.processInfo.environment["PATH"] {
            dirs.append(contentsOf: pathEnv.split(separator: ":").map(String.init))
        }
        var seen = Set<String>()
        for dir in dirs where seen.insert(dir).inserted {
            for name in names {
                let candidate = URL(fileURLWithPath: dir).appendingPathComponent(name).path
                if fm.isExecutableFile(atPath: candidate) {
                    return candidate
                }
            }
        }
        return nil
    }

    var ffmpegPath: String? { cachedPath(for: "ffmpeg") }
    var cwebpPath: String? { cachedPath(for: "cwebp") }
    var dwebpPath: String? { cachedPath(for: "dwebp") }
    var exiftoolPath: String? { cachedPath(for: "exiftool") }
    var pandocPath: String? { cachedPath(for: "pandoc") }
    var sofficePath: String? { cachedPath(for: "soffice") }

    func allOptionalToolStatuses() -> [OptionalToolStatus] {
        [
            OptionalToolStatus(
                id: "ffmpeg",
                name: "FFmpeg",
                executablePath: ffmpegPath,
                brewFormula: "ffmpeg",
                unlocksDescription: "WebM, MKV, MP3, FLAC, OGG, Opus, Animated GIF, AVIF"
            ),
            OptionalToolStatus(
                id: "webp",
                name: "WebP (cwebp/dwebp)",
                executablePath: cwebpPath,
                brewFormula: "webp",
                unlocksDescription: "WebP image encoding and decoding"
            ),
            OptionalToolStatus(
                id: "exiftool",
                name: "ExifTool",
                executablePath: exiftoolPath,
                brewFormula: "exiftool",
                unlocksDescription: "Deep EXIF/XMP/IPTC metadata inspection & stripping"
            ),
            OptionalToolStatus(
                id: "pandoc",
                name: "Pandoc",
                executablePath: pandocPath,
                brewFormula: "pandoc",
                unlocksDescription: "Advanced Markdown, EPUB, LaTeX, DOCX conversions"
            ),
            OptionalToolStatus(
                id: "libreoffice",
                name: "LibreOffice (headless)",
                executablePath: sofficePath,
                brewFormula: "--cask libreoffice",
                unlocksDescription: "PPTX, XLSX, ODP, ODS, Pages-compatible Office to PDF"
            )
        ]
    }

    @discardableResult
    func runProcess(
        executable: String,
        arguments: [String],
        workingDirectory: URL? = nil,
        stdoutFileURL: URL? = nil
    ) async throws -> (stdout: String, stderr: String) {
        try await withCheckedThrowingContinuation { continuation in
            DispatchQueue.global(qos: .userInitiated).async {
                let process = Process()
                process.executableURL = URL(fileURLWithPath: executable)
                process.arguments = arguments
                if let workingDirectory {
                    process.currentDirectoryURL = workingDirectory
                }

                let stderrPipe = Pipe()
                process.standardError = stderrPipe

                var stdoutPipe: Pipe?
                var stdoutHandle: FileHandle?
                if let stdoutFileURL {
                    FileManager.default.createFile(atPath: stdoutFileURL.path, contents: nil)
                    if let fh = try? FileHandle(forWritingTo: stdoutFileURL) {
                        stdoutHandle = fh
                        process.standardOutput = fh
                    }
                } else {
                    let pipe = Pipe()
                    stdoutPipe = pipe
                    process.standardOutput = pipe
                }

                do {
                    try process.run()
                    let outData = stdoutPipe?.fileHandleForReading.readDataToEndOfFile() ?? Data()
                    let errData = stderrPipe.fileHandleForReading.readDataToEndOfFile()
                    process.waitUntilExit()
                    try? stdoutHandle?.close()

                    let outStr = String(data: outData, encoding: .utf8) ?? ""
                    let errStr = String(data: errData, encoding: .utf8) ?? ""

                    if process.terminationStatus == 0 {
                        continuation.resume(returning: (outStr, errStr))
                    } else {
                        if let stdoutFileURL {
                            try? FileManager.default.removeItem(at: stdoutFileURL)
                        }
                        let cmdName = URL(fileURLWithPath: executable).lastPathComponent
                        continuation.resume(throwing: ConverterError.processFailed(command: cmdName, stderr: errStr.isEmpty ? outStr : errStr))
                    }
                } catch {
                    try? stdoutHandle?.close()
                    if let stdoutFileURL {
                        try? FileManager.default.removeItem(at: stdoutFileURL)
                    }
                    continuation.resume(throwing: error)
                }
            }
        }
    }

    static func resolveOutputDirectory(for inputURL: URL, options: ConversionOptions) -> URL {
        let fm = FileManager.default
        switch options.outputDestination {
        case .sameFolder:
            return inputURL.deletingLastPathComponent()
        case .downloads:
            return fm.urls(for: .downloadsDirectory, in: .userDomainMask).first ?? inputURL.deletingLastPathComponent()
        case .desktop:
            return fm.urls(for: .desktopDirectory, in: .userDomainMask).first ?? inputURL.deletingLastPathComponent()
        case .custom:
            let trimmed = options.customOutputFolderPath.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty {
                var isDir: ObjCBool = false
                if fm.fileExists(atPath: trimmed, isDirectory: &isDir), isDir.boolValue {
                    return URL(fileURLWithPath: trimmed, isDirectory: true)
                }
            }
            return inputURL.deletingLastPathComponent()
        }
    }

    static func makeUniqueOutputURL(
        baseName: String,
        suffix: String,
        fileExtension: String,
        directory: URL,
        overwrite: Bool
    ) -> URL {
        let cleanBase = baseName.isEmpty ? "output" : baseName
        let candidateName = "\(cleanBase)\(suffix).\(fileExtension)"
        var candidate = directory.appendingPathComponent(candidateName)
        if overwrite || !FileManager.default.fileExists(atPath: candidate.path) {
            return candidate
        }
        var counter = 2
        while FileManager.default.fileExists(atPath: candidate.path) {
            let nextName = "\(cleanBase)\(suffix)_\(counter).\(fileExtension)"
            candidate = directory.appendingPathComponent(nextName)
            counter += 1
        }
        return candidate
    }
}
