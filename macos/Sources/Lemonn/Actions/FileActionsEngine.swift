// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import CryptoKit
import Foundation

@MainActor
struct FileActionsEngine {
    /// Executes FileFlow Section 8 actions: AirDrop/Share, Float, Copy Files, Move, Copy Path, Open Terminal.
    static func perform(
        action: FileActionKind,
        urls: [URL],
        appState: AppState
    ) -> String {
        guard !urls.isEmpty else { return "No files selected." }

        switch action {
        case .airdrop:
            return shareViaSystemPicker(urls: urls, preferAirDrop: true)

        case .shareMenu:
            return shareViaSystemPicker(urls: urls, preferAirDrop: false)

        case .float:
            appState.addFilesToFloatShelf(urls)
            return "Pinned \(urls.count) item(s) to Float Shelf"

        case .copyFiles:
            let pb = NSPasteboard.general
            pb.clearContents()
            let success = pb.writeObjects(urls as [NSURL])
            return success ? "Copied \(urls.count) file reference(s)" : "Failed to copy file references"

        case .copyPath:
            let paths = urls.map(\.path).joined(separator: "\n")
            let pb = NSPasteboard.general
            pb.clearContents()
            let success = pb.setString(paths, forType: .string)
            return success ? "Copied \(urls.count) path(s) as text" : "Failed to copy paths"

        case .copyName:
            let names = urls.map(\.lastPathComponent).joined(separator: "\n")
            let pb = NSPasteboard.general
            pb.clearContents()
            let success = pb.setString(names, forType: .string)
            return success ? "Copied \(urls.count) filename(s)" : "Failed to copy filenames"

        case .copyFolder:
            let folders = Array(Set(urls.map { $0.deletingLastPathComponent().path })).joined(separator: "\n")
            let pb = NSPasteboard.general
            pb.clearContents()
            let success = pb.setString(folders, forType: .string)
            return success ? "Copied parent folder path" : "Failed to copy folder path"

        case .copySHA256:
            do {
                let hashes = try urls.map { url -> String in
                    let hex = try computeSHA256Hex(for: url)
                    return urls.count > 1 ? "\(hex)  \(url.lastPathComponent)" : hex
                }.joined(separator: "\n")
                let pb = NSPasteboard.general
                pb.clearContents()
                pb.setString(hashes, forType: .string)
                return "Copied SHA-256 hash"
            } catch {
                return "SHA-256 failed: \(error.localizedDescription)"
            }

        case .copyBase64:
            guard urls.count == 1 else {
                return "Select 1 file for Base64 copy"
            }
            let url = urls[0]
            let attrs = try? FileManager.default.attributesOfItem(atPath: url.path)
            let size = (attrs?[.size] as? Int64) ?? 0
            guard size <= 10 * 1024 * 1024 else {
                return "File too large for clipboard Base64 (>10 MB)"
            }
            do {
                let b64 = try Data(contentsOf: url).base64EncodedString()
                let pb = NSPasteboard.general
                pb.clearContents()
                pb.setString(b64, forType: .string)
                return "Copied Base64 (\(b64.count) chars)"
            } catch {
                return "Base64 failed: \(error.localizedDescription)"
            }

        case .readQR:
            do {
                let codes = try VisionEngine.decodeQRCodes(from: urls[0])
                guard !codes.isEmpty else {
                    return "No QR code found in \(urls[0].lastPathComponent)"
                }
                let joined = codes.joined(separator: "\n")
                let pb = NSPasteboard.general
                pb.clearContents()
                pb.setString(joined, forType: .string)
                return "Copied QR: \(joined.prefix(48))"
            } catch {
                return "QR read failed: \(error.localizedDescription)"
            }

        case .removeBG:
            let overwrite = appState.options.overwriteExisting
            appState.runCustomAction(urls: urls, label: "Remove BG") { inputURL, outDir in
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: inputURL.deletingPathExtension().lastPathComponent,
                    suffix: "_nobg",
                    fileExtension: "png",
                    directory: outDir,
                    overwrite: overwrite
                )
                return try await VisionEngine.removeBackground(inputURL: inputURL, outputURL: outURL)
            }
            return "Removing background..."

        case .ocrToText:
            let overwrite = appState.options.overwriteExisting
            appState.runCustomAction(urls: urls, label: "OCR Text") { inputURL, outDir in
                let text = try await VisionEngine.extractText(inputURL: inputURL)
                await MainActor.run {
                    let pb = NSPasteboard.general
                    pb.clearContents()
                    pb.setString(text, forType: .string)
                }
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: inputURL.deletingPathExtension().lastPathComponent,
                    suffix: "_ocr",
                    fileExtension: "txt",
                    directory: outDir,
                    overwrite: overwrite
                )
                try text.write(to: outURL, atomically: true, encoding: .utf8)
                return outURL
            }
            return "Extracting text (OCR)..."

        case .collage:
            let overwrite = appState.options.overwriteExisting
            appState.runBatchCustomAction(urls: urls, label: "Collage") { allURLs, outDir in
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: allURLs[0].deletingPathExtension().lastPathComponent,
                    suffix: "_collage",
                    fileExtension: "png",
                    directory: outDir,
                    overwrite: overwrite
                )
                return try await Task.detached(priority: .userInitiated) {
                    try VisionEngine.createCollage(imageURLs: allURLs, outputURL: outURL)
                }.value
            }
            return "Building collage..."

        case .move:
            return moveFilesInteractively(urls: urls)

        case .duplicate:
            return duplicateFiles(urls)

        case .reveal:
            NSWorkspace.shared.activateFileViewerSelecting(urls)
            return "Revealed \(urls.count) item(s) in Finder"

        case .trash:
            return trashFiles(urls)

        case .terminal:
            return openContainingFolderInTerminal(for: urls[0])

        case .quickLook:
            return openQuickLook(for: urls[0])

        case .getInfo:
            appState.addFiles(urls)
            appState.selectedMode = .privacy
            if let first = urls.first {
                Task { await appState.inspectMetadata(for: first) }
            }
            appState.showStudioWindow()
            return "Opened metadata inspector"
        }
    }

    nonisolated static func computeSHA256Hex(for url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while autoreleasepool(invoking: {
            let chunk = handle.readData(ofLength: 1_048_576)
            if chunk.isEmpty { return false }
            hasher.update(data: chunk)
            return true
        }) {}
        let digest = hasher.finalize()
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    static func duplicateFiles(_ urls: [URL]) -> String {
        let fm = FileManager.default
        var copied = 0
        var firstError: String?
        for url in urls {
            let dir = url.deletingLastPathComponent()
            let base = url.deletingPathExtension().lastPathComponent
            let ext = url.pathExtension
            var candidate = dir.appendingPathComponent(ext.isEmpty ? "\(base) copy" : "\(base) copy.\(ext)")
            var idx = 2
            while fm.fileExists(atPath: candidate.path) {
                candidate = dir.appendingPathComponent(ext.isEmpty ? "\(base) copy \(idx)" : "\(base) copy \(idx).\(ext)")
                idx += 1
            }
            do {
                try fm.copyItem(at: url, to: candidate)
                copied += 1
            } catch {
                if firstError == nil { firstError = error.localizedDescription }
            }
        }
        if let firstError {
            return "Duplicated \(copied), failed: \(firstError)"
        }
        return "Duplicated \(copied) item(s)"
    }

    private static func trashFiles(_ urls: [URL]) -> String {
        let fm = FileManager.default
        var trashed = 0
        var firstError: String?
        for url in urls {
            do {
                try fm.trashItem(at: url, resultingItemURL: nil)
                trashed += 1
            } catch {
                if firstError == nil { firstError = error.localizedDescription }
            }
        }
        if let firstError {
            return "Trashed \(trashed), failed: \(firstError)"
        }
        return "Moved \(trashed) item(s) to Trash"
    }

    private static func openQuickLook(for url: URL) -> String {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/usr/bin/qlmanage")
        process.arguments = ["-p", url.path]
        process.standardOutput = FileHandle.nullDevice
        process.standardError = FileHandle.nullDevice
        do {
            try process.run()
            return "Opened Quick Look for \(url.lastPathComponent)"
        } catch {
            return "Quick Look failed: \(error.localizedDescription)"
        }
    }

    private static func shareViaSystemPicker(urls: [URL], preferAirDrop: Bool = true) -> String {
        if preferAirDrop, let airDrop = NSSharingService(named: .sendViaAirDrop), airDrop.canPerform(withItems: urls) {
            airDrop.perform(withItems: urls)
            return "Opened AirDrop for \(urls.count) item(s)"
        }
        // Fallback to native Share picker anchored near current mouse
        let picker = NSSharingServicePicker(items: urls)
        let mouseLoc = NSEvent.mouseLocation
        let helperWin = NSWindow(
            contentRect: NSRect(x: mouseLoc.x, y: mouseLoc.y, width: 1, height: 1),
            styleMask: .borderless,
            backing: .buffered,
            defer: false
        )
        helperWin.isOpaque = false
        helperWin.backgroundColor = .clear
        helperWin.level = .floating
        helperWin.makeKeyAndOrderFront(nil)
        if let contentView = helperWin.contentView {
            picker.show(relativeTo: contentView.bounds, of: contentView, preferredEdge: .minY)
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 6.0) {
            helperWin.close()
        }
        return "Opened Share menu for \(urls.count) item(s)"
    }

    static func moveFilesInteractively(urls: [URL]) -> String {
        let panel = NSOpenPanel()
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.canCreateDirectories = true
        panel.allowsMultipleSelection = false
        panel.prompt = "Move Here"
        panel.message = "Choose destination folder for \(urls.count) item(s)"

        NSApp.activate(ignoringOtherApps: true)
        guard panel.runModal() == .OK, let destDir = panel.url else {
            return "Move cancelled"
        }

        let report = moveFiles(urls, toDirectory: destDir)
        if report.failures.isEmpty {
            return "Moved \(report.moved.count) item(s) to \(destDir.lastPathComponent)"
        } else {
            return "Moved \(report.moved.count), failed \(report.failures.count): \(report.failures[0])"
        }
    }

    /// Collision-safe, self-descendant-safe move (Spec Section 8.3).
    static func moveFiles(_ urls: [URL], toDirectory destDir: URL) -> (moved: [URL], failures: [String]) {
        let fm = FileManager.default
        var moved: [URL] = []
        var failures: [String] = []
        let resolvedDest = destDir.standardizedFileURL.resolvingSymlinksInPath()

        guard fm.isWritableFile(atPath: resolvedDest.path) else {
            return ([], ["Destination folder is not writable: \(destDir.lastPathComponent)"])
        }

        for src in urls {
            let resolvedSrc = src.standardizedFileURL.resolvingSymlinksInPath()
            // Prevent moving a folder into itself or its own descendant
            if resolvedDest.path == resolvedSrc.path || resolvedDest.path.hasPrefix(resolvedSrc.path + "/") {
                failures.append("Cannot move '\(src.lastPathComponent)' into itself.")
                continue
            }

            let baseName = src.deletingPathExtension().lastPathComponent
            let ext = src.pathExtension
            var candidate = resolvedDest.appendingPathComponent(src.lastPathComponent)
            var counter = 1
            while fm.fileExists(atPath: candidate.path) {
                let nextName = ext.isEmpty ? "\(baseName) (\(counter))" : "\(baseName) (\(counter)).\(ext)"
                candidate = resolvedDest.appendingPathComponent(nextName)
                counter += 1
            }

            do {
                try fm.moveItem(at: src, to: candidate)
                moved.append(candidate)
            } catch {
                failures.append("\(src.lastPathComponent): \(error.localizedDescription)")
            }
        }
        return (moved, failures)
    }

    private static func openContainingFolderInTerminal(for url: URL) -> String {
        var isDir: ObjCBool = false
        let folderURL: URL
        if FileManager.default.fileExists(atPath: url.path, isDirectory: &isDir), isDir.boolValue {
            folderURL = url
        } else {
            folderURL = url.deletingLastPathComponent()
        }

        let terminalURL = URL(fileURLWithPath: "/System/Applications/Utilities/Terminal.app")
        let config = NSWorkspace.OpenConfiguration()
        config.activates = true
        NSWorkspace.shared.open([folderURL], withApplicationAt: terminalURL, configuration: config)
        return "Opened \(folderURL.lastPathComponent) in Terminal"
    }
}
