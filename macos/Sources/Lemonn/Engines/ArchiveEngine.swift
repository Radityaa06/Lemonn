// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

struct ArchiveEngine {
    static func compress(
        inputURLs: [URL],
        outputURL: URL,
        format: ArchiveFormat
    ) async throws -> URL {
        guard let first = inputURLs.first else {
            throw ConverterError.invalidParameter("No files selected to archive.")
        }
        let parentDir = first.deletingLastPathComponent()
        let allSameParent = inputURLs.allSatisfy { $0.deletingLastPathComponent().path == parentDir.path }
        let relativeNames = inputURLs.map { url -> String in
            allSameParent ? url.lastPathComponent : url.path
        }

        // Build clean -C <dir> <filename> args for tar when files span multiple directories
        var tarEntryArgs: [String] = []
        if allSameParent {
            tarEntryArgs = relativeNames
        } else {
            for url in inputURLs {
                tarEntryArgs.append(contentsOf: ["-C", url.deletingLastPathComponent().path, url.lastPathComponent])
            }
        }

        switch format {
        case .zip:
            var args = ["-r", "-y"]
            if !allSameParent {
                args.append("-j")
            }
            args.append(outputURL.path)
            args.append(contentsOf: relativeNames)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/zip",
                arguments: args,
                workingDirectory: parentDir
            )
            return outputURL

        case .tar:
            var args = ["-cf", outputURL.path]
            args.append(contentsOf: tarEntryArgs)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: args,
                workingDirectory: parentDir
            )
            return outputURL

        case .tarGz:
            var args = ["-czf", outputURL.path]
            args.append(contentsOf: tarEntryArgs)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: args,
                workingDirectory: parentDir
            )
            return outputURL

        case .tarBz2:
            var args = ["-cjf", outputURL.path]
            args.append(contentsOf: tarEntryArgs)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: args,
                workingDirectory: parentDir
            )
            return outputURL

        case .tarXz:
            var args = ["-cJf", outputURL.path]
            args.append(contentsOf: tarEntryArgs)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: args,
                workingDirectory: parentDir
            )
            return outputURL
        }
    }

    static func extract(inputURL: URL, destinationDirectory: URL) async throws -> URL {
        try await OutputVerifier.verifyArchiveSafety(archiveURL: inputURL)
        let baseName = stripArchiveExtension(from: inputURL.lastPathComponent)
        var targetFolder = destinationDirectory.appendingPathComponent(baseName, isDirectory: true)
        var counter = 2
        while FileManager.default.fileExists(atPath: targetFolder.path) {
            targetFolder = destinationDirectory.appendingPathComponent("\(baseName)_\(counter)", isDirectory: true)
            counter += 1
        }
        try FileManager.default.createDirectory(at: targetFolder, withIntermediateDirectories: true)

        let lower = inputURL.lastPathComponent.lowercased()
        if lower.hasSuffix(".zip") {
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/unzip",
                arguments: ["-o", inputURL.path, "-d", targetFolder.path]
            )
            return targetFolder
        } else if lower.hasSuffix(".tar") || lower.hasSuffix(".tar.gz") || lower.hasSuffix(".tgz") ||
                  lower.hasSuffix(".tar.bz2") || lower.hasSuffix(".tbz2") ||
                  lower.hasSuffix(".tar.xz") || lower.hasSuffix(".txz") {
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/tar",
                arguments: ["-xf", inputURL.path, "-C", targetFolder.path]
            )
            return targetFolder
        } else if lower.hasSuffix(".gz") {
            let outFile = targetFolder.appendingPathComponent(inputURL.deletingPathExtension().lastPathComponent)
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/gzip",
                arguments: ["-dc", inputURL.path],
                stdoutFileURL: outFile
            )
            return targetFolder
        }

        throw ConverterError.unsupportedFormat(inputURL.pathExtension)
    }

    private static func stripArchiveExtension(from filename: String) -> String {
        for suffix in [".tar.gz", ".tar.bz2", ".tar.xz", ".tgz", ".tbz2", ".txz", ".zip", ".tar", ".gz"] {
            if filename.lowercased().hasSuffix(suffix) {
                return String(filename.dropLast(suffix.count))
            }
        }
        return (filename as NSString).deletingPathExtension
    }
}
