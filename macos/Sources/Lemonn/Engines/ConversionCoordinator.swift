// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

struct ConversionCoordinator {
    static func quickConvert(
        urls: [URL],
        target: QuickDropTarget,
        baseOptions: ConversionOptions
    ) async -> (jobs: [ConversionJob], outputs: [URL], errors: [String]) {
        var opts = baseOptions
        target.configure(&opts, urls.count)
        let initialJobs = urls.map { ConversionJob(inputURL: $0) }
        var jobMap = Dictionary(uniqueKeysWithValues: initialJobs.map { ($0.id, $0) })

        await processBatch(jobs: initialJobs, toolMode: target.toolMode, options: opts) { id, status, outURLs, note in
            guard var job = jobMap[id] else { return }
            job.status = status
            job.outputURLs = outURLs
            job.note = note
            job.outputSize = outURLs.reduce(0) { sum, url in
                let attrs = try? FileManager.default.attributesOfItem(atPath: url.path)
                return sum + ((attrs?[.size] as? Int64) ?? 0)
            }
            jobMap[id] = job
        }

        let finalJobs = initialJobs.compactMap { jobMap[$0.id] }
        var uniqueOutputs: [URL] = []
        var seen = Set<String>()
        var errors: [String] = []
        for job in finalJobs {
            for out in job.outputURLs where seen.insert(out.path).inserted {
                uniqueOutputs.append(out)
            }
            if case .failed(let msg) = job.status {
                errors.append(msg)
            }
        }
        return (finalJobs, uniqueOutputs, errors)
    }

    static func processBatch(
        jobs: [ConversionJob],
        toolMode: ToolMode,
        options: ConversionOptions,
        onUpdate: @escaping @MainActor (UUID, JobStatus, [URL], String) -> Void
    ) async {
        guard !jobs.isEmpty else { return }

        // Special multi-file bundle modes:
        // 1. Archive Compress
        if toolMode == .archive && options.archiveAction == .compress {
            let firstURL = jobs[0].inputURL
            let outDir = ExternalTools.resolveOutputDirectory(for: firstURL, options: options)
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: options.archiveBundleName.isEmpty ? "Archive" : options.archiveBundleName,
                suffix: "",
                fileExtension: options.archiveFormat.fileExtension,
                directory: outDir,
                overwrite: options.overwriteExisting
            )
            for job in jobs {
                await onUpdate(job.id, .running, [], "")
            }
            do {
                let archive = try await ArchiveEngine.compress(
                    inputURLs: jobs.map(\.inputURL),
                    outputURL: outURL,
                    format: options.archiveFormat
                )
                try await verifyOrCleanup(url: archive)
                for job in jobs {
                    await onUpdate(job.id, .completed, [archive], "Bundled into \(archive.lastPathComponent)")
                }
            } catch {
                for job in jobs {
                    await onUpdate(job.id, .failed(error.localizedDescription), [], "")
                }
            }
            return
        }

        // 2. Merge multiple PDFs
        let pdfJobs = jobs.filter { $0.category == .pdf }
        if (toolMode == .pdfTools || toolMode == .convert),
           options.pdfAction == .merge,
           pdfJobs.count > 1 {
            let outDir = ExternalTools.resolveOutputDirectory(for: pdfJobs[0].inputURL, options: options)
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: pdfJobs[0].inputURL.deletingPathExtension().lastPathComponent,
                suffix: "_merged",
                fileExtension: "pdf",
                directory: outDir,
                overwrite: options.overwriteExisting
            )
            for job in pdfJobs { await onUpdate(job.id, .running, [], "") }
            do {
                let urlsToMerge = pdfJobs.map(\.inputURL)
                let merged = try await Task.detached(priority: .userInitiated) {
                    try PDFEngine.mergePDFs(inputURLs: urlsToMerge, outputURL: outURL)
                }.value
                try await verifyOrCleanup(url: merged)
                for job in pdfJobs {
                    await onUpdate(job.id, .completed, [merged], "Merged into \(merged.lastPathComponent)")
                }
            } catch {
                for job in pdfJobs {
                    await onUpdate(job.id, .failed(error.localizedDescription), [], "")
                }
            }
            let nonPDFJobs = jobs.filter { $0.category != .pdf }
            for job in nonPDFJobs {
                await processSingleJob(job: job, toolMode: toolMode, options: options, onUpdate: onUpdate)
            }
            return
        }

        // 3. Combine multiple images into one PDF
        let imageJobs = jobs.filter { $0.category == .image }
        if toolMode == .convert && options.imageFormat == .pdf && options.imageCombineToSinglePDF && imageJobs.count > 1 {
            let outDir = ExternalTools.resolveOutputDirectory(for: imageJobs[0].inputURL, options: options)
            let outURL = ExternalTools.makeUniqueOutputURL(
                baseName: imageJobs[0].inputURL.deletingPathExtension().lastPathComponent,
                suffix: "_combined",
                fileExtension: "pdf",
                directory: outDir,
                overwrite: options.overwriteExisting
            )
            for job in imageJobs { await onUpdate(job.id, .running, [], "") }
            do {
                let urlsToCombine = imageJobs.map(\.inputURL)
                let optsCopy = options
                let pdf = try await Task.detached(priority: .userInitiated) {
                    try ImageEngine.combineImagesToPDF(imageURLs: urlsToCombine, outputURL: outURL, options: optsCopy)
                }.value
                try await verifyOrCleanup(url: pdf)
                for job in imageJobs {
                    await onUpdate(job.id, .completed, [pdf], "Combined into \(pdf.lastPathComponent)")
                }
            } catch {
                for job in imageJobs {
                    await onUpdate(job.id, .failed(error.localizedDescription), [], "")
                }
            }
            let otherJobs = jobs.filter { $0.category != .image }
            for job in otherJobs {
                await processSingleJob(job: job, toolMode: toolMode, options: options, onUpdate: onUpdate)
            }
            return
        }

        // Standard per-file processing
        for job in jobs {
            await processSingleJob(job: job, toolMode: toolMode, options: options, onUpdate: onUpdate)
        }
    }

    private static func trashOriginalIfRequested(original: URL, outputs: [URL], options: ConversionOptions) {
        guard options.replaceOriginalMoveToTrash else { return }
        let stdOrig = original.standardizedFileURL.resolvingSymlinksInPath().path
        // Never trash original if an output overwrote the exact same path
        if outputs.contains(where: { $0.standardizedFileURL.resolvingSymlinksInPath().path == stdOrig }) {
            return
        }
        try? FileManager.default.trashItem(at: original, resultingItemURL: nil)
    }

    private static func verifyOrCleanup(url: URL) async throws {
        do {
            try await OutputVerifier.verify(url: url)
        } catch {
            try? FileManager.default.removeItem(at: url)
            throw error
        }
    }

    private static func processSingleJob(
        job: ConversionJob,
        toolMode: ToolMode,
        options: ConversionOptions,
        onUpdate: @escaping @MainActor (UUID, JobStatus, [URL], String) -> Void
    ) async {
        await onUpdate(job.id, .running, [], "")
        let inputURL = job.inputURL
        let baseName = inputURL.deletingPathExtension().lastPathComponent
        let outDir = ExternalTools.resolveOutputDirectory(for: inputURL, options: options)

        do {
            if toolMode == .privacy {
                let ext = inputURL.pathExtension.isEmpty ? "bin" : inputURL.pathExtension.lowercased()
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: baseName,
                    suffix: "_clean",
                    fileExtension: ext,
                    directory: outDir,
                    overwrite: options.overwriteExisting
                )
                let cleaned = try await MetadataEngine.stripPrivacyMetadata(inputURL: inputURL, outputURL: outURL)
                try await verifyOrCleanup(url: cleaned)
                trashOriginalIfRequested(original: inputURL, outputs: [cleaned], options: options)
                await onUpdate(job.id, .completed, [cleaned], "Privacy metadata stripped")
                return
            }

            if toolMode == .archive && options.archiveAction == .extract {
                let extractedFolder = try await ArchiveEngine.extract(inputURL: inputURL, destinationDirectory: outDir)
                try await verifyOrCleanup(url: extractedFolder)
                await onUpdate(job.id, .completed, [extractedFolder], "Extracted to \(extractedFolder.lastPathComponent)")
                return
            }

            switch job.category {
            case .image:
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: baseName,
                    suffix: options.filenameSuffix,
                    fileExtension: options.imageFormat.fileExtension,
                    directory: outDir,
                    overwrite: options.overwriteExisting
                )
                let optsCopy = options
                let out = try await Task.detached(priority: .userInitiated) {
                    try await ImageEngine.convertImage(inputURL: inputURL, outputURL: outURL, options: optsCopy)
                }.value
                try await verifyOrCleanup(url: out)
                trashOriginalIfRequested(original: inputURL, outputs: [out], options: options)
                await onUpdate(job.id, .completed, [out], "")

            case .pdf:
                let optsCopy = options
                let outs = try await Task.detached(priority: .userInitiated) {
                    try await PDFEngine.processSinglePDF(inputURL: inputURL, outputDirectory: outDir, options: optsCopy)
                }.value
                for out in outs { try await verifyOrCleanup(url: out) }
                trashOriginalIfRequested(original: inputURL, outputs: outs, options: options)
                await onUpdate(job.id, .completed, outs, outs.count > 1 ? "\(outs.count) files created" : "")

            case .document:
                let out: URL
                if options.slidesAction != .convert {
                    out = try await PresentationEngine.process(
                        inputURL: inputURL,
                        outputDirectory: outDir,
                        options: options
                    )
                } else {
                    let outURL = ExternalTools.makeUniqueOutputURL(
                        baseName: baseName,
                        suffix: options.filenameSuffix,
                        fileExtension: options.documentFormat.fileExtension,
                        directory: outDir,
                        overwrite: options.overwriteExisting
                    )
                    out = try await DocumentEngine.convert(inputURL: inputURL, outputURL: outURL, targetFormat: options.documentFormat)
                }
                try await verifyOrCleanup(url: out)
                trashOriginalIfRequested(original: inputURL, outputs: [out], options: options)
                await onUpdate(job.id, .completed, [out], "")

            case .video:
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: baseName,
                    suffix: options.filenameSuffix,
                    fileExtension: options.videoFormat.fileExtension,
                    directory: outDir,
                    overwrite: options.overwriteExisting
                )
                let out = try await MediaEngine.convertVideo(inputURL: inputURL, outputURL: outURL, options: options)
                try await verifyOrCleanup(url: out)
                trashOriginalIfRequested(original: inputURL, outputs: [out], options: options)
                await onUpdate(job.id, .completed, [out], "")

            case .audio:
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: baseName,
                    suffix: options.filenameSuffix,
                    fileExtension: options.audioFormat.fileExtension,
                    directory: outDir,
                    overwrite: options.overwriteExisting
                )
                let out = try await MediaEngine.convertAudio(inputURL: inputURL, outputURL: outURL, options: options)
                try await verifyOrCleanup(url: out)
                trashOriginalIfRequested(original: inputURL, outputs: [out], options: options)
                await onUpdate(job.id, .completed, [out], "")

            case .archive:
                let extractedFolder = try await ArchiveEngine.extract(inputURL: inputURL, destinationDirectory: outDir)
                try await verifyOrCleanup(url: extractedFolder)
                await onUpdate(job.id, .completed, [extractedFolder], "Extracted to \(extractedFolder.lastPathComponent)")

            case .other:
                // Fallback: offer archiving unknown file types
                let outURL = ExternalTools.makeUniqueOutputURL(
                    baseName: baseName,
                    suffix: "",
                    fileExtension: options.archiveFormat.fileExtension,
                    directory: outDir,
                    overwrite: options.overwriteExisting
                )
                let archive = try await ArchiveEngine.compress(inputURLs: [inputURL], outputURL: outURL, format: options.archiveFormat)
                try await verifyOrCleanup(url: archive)
                await onUpdate(job.id, .completed, [archive], "Archived unknown file type")
            }
        } catch {
            await onUpdate(job.id, .failed(error.localizedDescription), [], "")
        }
    }
}
