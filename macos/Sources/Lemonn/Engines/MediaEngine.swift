// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AVFoundation
import CoreImage
import Foundation
import ImageIO
import UniformTypeIdentifiers

struct MediaEngine {
    static func convertVideo(
        inputURL: URL,
        outputURL: URL,
        options: ConversionOptions
    ) async throws -> URL {
        // Video frame snapshot
        if options.videoFormat == .snapshotPNG {
            return try await extractSnapshot(
                inputURL: inputURL,
                outputURL: outputURL,
                atSeconds: options.videoSnapshotTimeSeconds
            )
        }

        // Animated GIF: prefer FFmpeg palette if installed, otherwise native ImageIO GIF encoder (zero dependencies!)
        if options.videoFormat == .gif {
            if ExternalTools.shared.ffmpegPath != nil {
                return try await convertWithFFmpeg(
                    inputURL: inputURL,
                    outputURL: outputURL,
                    options: options,
                    isVideo: true
                )
            }
            return try await convertVideoToGIFNative(
                inputURL: inputURL,
                outputURL: outputURL,
                options: options
            )
        }

        // FFmpeg-backed formats (WebM / exotic containers)
        if options.videoFormat.requiresFFmpeg {
            return try await convertWithFFmpeg(
                inputURL: inputURL,
                outputURL: outputURL,
                options: options,
                isVideo: true
            )
        }

        // Extract WAV directly via ffmpeg or afconvert
        if options.videoFormat == .extractWAV {
            if ExternalTools.shared.ffmpegPath != nil {
                return try await convertWithFFmpeg(
                    inputURL: inputURL,
                    outputURL: outputURL,
                    options: options,
                    isVideo: false
                )
            }
            let tmpM4A = FileManager.default.temporaryDirectory
                .appendingPathComponent(UUID().uuidString)
                .appendingPathExtension("m4a")
            defer { try? FileManager.default.removeItem(at: tmpM4A) }
            try await exportWithAVFoundation(
                inputURL: inputURL,
                outputURL: tmpM4A,
                presetName: AVAssetExportPresetAppleM4A,
                fileType: .m4a,
                options: options
            )
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/afconvert",
                arguments: ["-f", "WAVE", "-d", "LEI16", tmpM4A.path, outputURL.path]
            )
            return outputURL
        }

        let preset: String
        let fileType: AVFileType
        switch options.videoFormat {
        case .mp4H264:
            preset = AVAssetExportPresetHighestQuality
            fileType = .mp4
        case .mp4HEVC:
            preset = AVAssetExportPresetHEVCHighestQuality
            fileType = .mp4
        case .mp4_1080p:
            preset = AVAssetExportPreset1920x1080
            fileType = .mp4
        case .mp4_720p:
            preset = AVAssetExportPreset1280x720
            fileType = .mp4
        case .mov:
            preset = AVAssetExportPresetHighestQuality
            fileType = .mov
        case .m4v:
            preset = AVAssetExportPresetHighestQuality
            fileType = .m4v
        case .extractM4A:
            preset = AVAssetExportPresetAppleM4A
            fileType = .m4a
        case .extractWAV, .snapshotPNG, .webm, .gif:
            preset = AVAssetExportPresetHighestQuality
            fileType = .mp4
        }

        do {
            try await exportWithAVFoundation(
                inputURL: inputURL,
                outputURL: outputURL,
                presetName: preset,
                fileType: fileType,
                options: options
            )
            return outputURL
        } catch {
            // If input container isn't natively readable by AVFoundation (e.g. MKV/WebM), try FFmpeg if installed
            if ExternalTools.shared.ffmpegPath != nil {
                return try await convertWithFFmpeg(
                    inputURL: inputURL,
                    outputURL: outputURL,
                    options: options,
                    isVideo: options.videoFormat != .extractM4A
                )
            }
            throw error
        }
    }

    static func convertAudio(
        inputURL: URL,
        outputURL: URL,
        options: ConversionOptions
    ) async throws -> URL {
        if options.audioFormat.requiresFFmpeg {
            return try await convertWithFFmpeg(
                inputURL: inputURL,
                outputURL: outputURL,
                options: options,
                isVideo: false
            )
        }

        // Native afconvert handles M4A, WAV, AIFF, CAF cleanly when no trim/speed needed
        if !options.mediaTrimEnabled && abs(options.mediaSpeedMultiplier - 1.0) < 0.01 {
            switch options.audioFormat {
            case .m4a:
                do {
                    try await exportWithAVFoundation(
                        inputURL: inputURL,
                        outputURL: outputURL,
                        presetName: AVAssetExportPresetAppleM4A,
                        fileType: .m4a,
                        options: options
                    )
                    return outputURL
                } catch {
                    if ExternalTools.shared.ffmpegPath != nil {
                        return try await convertWithFFmpeg(inputURL: inputURL, outputURL: outputURL, options: options, isVideo: false)
                    }
                    throw error
                }
            case .wav:
                _ = try await ExternalTools.shared.runProcess(
                    executable: "/usr/bin/afconvert",
                    arguments: ["-f", "WAVE", "-d", "LEI16", inputURL.path, outputURL.path]
                )
                return outputURL
            case .aiff:
                _ = try await ExternalTools.shared.runProcess(
                    executable: "/usr/bin/afconvert",
                    arguments: ["-f", "AIFF", "-d", "BEI16", inputURL.path, outputURL.path]
                )
                return outputURL
            case .caf:
                _ = try await ExternalTools.shared.runProcess(
                    executable: "/usr/bin/afconvert",
                    arguments: ["-f", "caff", "-d", "LEI16", inputURL.path, outputURL.path]
                )
                return outputURL
            default:
                break
            }
        }

        // With trim or speed adjustments, export M4A first via AVFoundation then convert via afconvert if needed
        let targetIsM4A = options.audioFormat == .m4a
        let tempM4A = targetIsM4A
            ? outputURL
            : FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension("m4a")
        defer {
            if !targetIsM4A { try? FileManager.default.removeItem(at: tempM4A) }
        }

        try await exportWithAVFoundation(
            inputURL: inputURL,
            outputURL: tempM4A,
            presetName: AVAssetExportPresetAppleM4A,
            fileType: .m4a,
            options: options
        )

        if targetIsM4A { return outputURL }

        let afArgs: [String]
        switch options.audioFormat {
        case .wav: afArgs = ["-f", "WAVE", "-d", "LEI16", tempM4A.path, outputURL.path]
        case .aiff: afArgs = ["-f", "AIFF", "-d", "BEI16", tempM4A.path, outputURL.path]
        case .caf: afArgs = ["-f", "caff", "-d", "LEI16", tempM4A.path, outputURL.path]
        default: afArgs = ["-f", "WAVE", "-d", "LEI16", tempM4A.path, outputURL.path]
        }
        _ = try await ExternalTools.shared.runProcess(executable: "/usr/bin/afconvert", arguments: afArgs)
        return outputURL
    }

    private static func exportWithAVFoundation(
        inputURL: URL,
        outputURL: URL,
        presetName: String,
        fileType: AVFileType,
        options: ConversionOptions
    ) async throws {
        let asset = AVURLAsset(url: inputURL)
        let duration = try await asset.load(.duration)
        let totalSeconds = CMTimeGetSeconds(duration)
        guard totalSeconds.isFinite && totalSeconds > 0 else {
            throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
        }

        let startSec = options.mediaTrimEnabled ? max(0, min(options.mediaTrimStartSeconds, totalSeconds - 0.1)) : 0
        let endSec = options.mediaTrimEnabled ? max(startSec + 0.1, min(options.mediaTrimEndSeconds, totalSeconds)) : totalSeconds
        let timeRange = CMTimeRange(
            start: CMTime(seconds: startSec, preferredTimescale: 600),
            end: CMTime(seconds: endSec, preferredTimescale: 600)
        )

        let exportAsset: AVAsset
        let speed = options.mediaSpeedMultiplier
        if abs(speed - 1.0) > 0.01 {
            let composition = AVMutableComposition()
            try await composition.insertTimeRange(timeRange, of: asset, at: .zero)
            let origDuration = CMTimeSubtract(timeRange.end, timeRange.start)
            let scaledDuration = CMTime(seconds: CMTimeGetSeconds(origDuration) / max(0.25, min(4.0, speed)), preferredTimescale: 600)
            composition.scaleTimeRange(CMTimeRange(start: .zero, duration: origDuration), toDuration: scaledDuration)
            exportAsset = composition
        } else {
            exportAsset = asset
        }

        guard let exporter = AVAssetExportSession(asset: exportAsset, presetName: presetName) else {
            throw ConverterError.unsupportedFormat("AVFoundation cannot export \(inputURL.lastPathComponent) with selected preset.")
        }

        if FileManager.default.fileExists(atPath: outputURL.path) {
            try? FileManager.default.removeItem(at: outputURL)
        }

        exporter.outputURL = outputURL
        exporter.outputFileType = fileType
        exporter.shouldOptimizeForNetworkUse = true
        if abs(speed - 1.0) <= 0.01 && options.mediaTrimEnabled {
            exporter.timeRange = timeRange
        }
        if options.mediaStripMetadata {
            exporter.metadata = []
        }

        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            exporter.exportAsynchronously {
                continuation.resume()
            }
        }

        if exporter.status != .completed {
            throw exporter.error ?? ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
    }

    private static func extractSnapshot(inputURL: URL, outputURL: URL, atSeconds: Double) async throws -> URL {
        let asset = AVURLAsset(url: inputURL)
        let duration = try await asset.load(.duration)
        let maxSec = max(0, CMTimeGetSeconds(duration) - 0.05)
        let targetSec = max(0, min(atSeconds, maxSec))

        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero

        let (cgImage, _) = try await generator.image(at: CMTime(seconds: targetSec, preferredTimescale: 600))
        guard let dest = CGImageDestinationCreateWithURL(outputURL as CFURL, UTType.png.identifier as CFString, 1, nil) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        CGImageDestinationAddImage(dest, cgImage, nil)
        guard CGImageDestinationFinalize(dest) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        return outputURL
    }

    private static func convertVideoToGIFNative(
        inputURL: URL,
        outputURL: URL,
        options: ConversionOptions
    ) async throws -> URL {
        let asset = AVURLAsset(url: inputURL)
        let duration = try await asset.load(.duration)
        let totalSeconds = CMTimeGetSeconds(duration)
        guard totalSeconds.isFinite && totalSeconds > 0 else {
            throw ConverterError.failedToLoadInput(inputURL.lastPathComponent)
        }

        let startSec = options.mediaTrimEnabled ? max(0, min(options.mediaTrimStartSeconds, totalSeconds - 0.1)) : 0
        let endSec = options.mediaTrimEnabled ? max(startSec + 0.1, min(options.mediaTrimEndSeconds, totalSeconds)) : min(totalSeconds, 12.0)
        let clipDuration = max(0.2, endSec - startSec)
        let fps: Double = 10.0
        let maxFrames = 120
        let frameCount = max(2, min(maxFrames, Int(clipDuration * fps)))
        let delayTime = clipDuration / Double(frameCount)

        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 640, height: 640)
        generator.requestedTimeToleranceBefore = CMTime(seconds: 0.08, preferredTimescale: 600)
        generator.requestedTimeToleranceAfter = CMTime(seconds: 0.08, preferredTimescale: 600)

        guard let dest = CGImageDestinationCreateWithURL(outputURL as CFURL, UTType.gif.identifier as CFString, frameCount, nil) else {
            throw ConverterError.failedToWriteOutput(outputURL.lastPathComponent)
        }
        let fileProperties: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFLoopCount: 0]
        ]
        CGImageDestinationSetProperties(dest, fileProperties as CFDictionary)

        let frameProperties: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFUnclampedDelayTime: delayTime]
        ]

        var added = 0
        for idx in 0..<frameCount {
            let timeSec = startSec + Double(idx) * delayTime
            let cmTime = CMTime(seconds: timeSec, preferredTimescale: 600)
            if let (cgFrame, _) = try? await generator.image(at: cmTime) {
                autoreleasepool {
                    CGImageDestinationAddImage(dest, cgFrame, frameProperties as CFDictionary)
                }
                added += 1
            }
        }

        guard added > 0, CGImageDestinationFinalize(dest) else {
            throw ConverterError.failedToWriteOutput("Could not encode animated GIF frames.")
        }
        return outputURL
    }

    private static func convertWithFFmpeg(
        inputURL: URL,
        outputURL: URL,
        options: ConversionOptions,
        isVideo: Bool
    ) async throws -> URL {
        guard let ffmpeg = ExternalTools.shared.ffmpegPath else {
            throw ConverterError.missingOptionalTool(
                tool: "ffmpeg",
                brewFormula: "ffmpeg",
                purpose: "Converting to \(outputURL.pathExtension.uppercased())"
            )
        }

        var args: [String] = ["-y"]
        if options.mediaTrimEnabled {
            args.append(contentsOf: ["-ss", String(format: "%.2f", max(0, options.mediaTrimStartSeconds))])
        }
        args.append(contentsOf: ["-i", inputURL.path])
        if options.mediaTrimEnabled {
            let duration = max(0.2, options.mediaTrimEndSeconds - options.mediaTrimStartSeconds)
            args.append(contentsOf: ["-t", String(format: "%.2f", duration)])
        }
        if options.mediaStripMetadata {
            args.append(contentsOf: ["-map_metadata", "-1"])
        }

        let outExt = outputURL.pathExtension.lowercased()
        if isVideo && options.videoFormat == .gif {
            args.append(contentsOf: ["-vf", "fps=15,scale=720:-1:flags=lanczos", "-loop", "0"])
        } else if isVideo && (outExt == "mp4" || outExt == "m4v") {
            if options.videoFormat == .mp4_720p {
                args.append(contentsOf: ["-vf", "scale='min(1280,iw)':-2"])
            } else if options.videoFormat == .mp4_1080p {
                args.append(contentsOf: ["-vf", "scale='min(1920,iw)':-2"])
            }
            if options.videoFormat == .mp4HEVC {
                args.append(contentsOf: ["-c:v", "libx265"])
            } else {
                args.append(contentsOf: ["-c:v", "libx264"])
            }
            args.append(contentsOf: ["-pix_fmt", "yuv420p", "-movflags", "+faststart"])
        } else if !isVideo && outExt == "wav" {
            args.append(contentsOf: ["-vn", "-acodec", "pcm_s16le"])
        } else if !isVideo {
            args.append("-vn")
            if outExt == "ogg" {
                args.append(contentsOf: ["-c:a", "vorbis", "-strict", "-2"])
            }
        }

        args.append(outputURL.path)
        if !isVideo && outExt == "ogg" {
            // Prefer libvorbis when compiled into ffmpeg; fall back to native experimental vorbis encoder.
            var libArgs = Array(args.dropLast(4))
            libArgs.append(contentsOf: ["-c:a", "libvorbis", outputURL.path])
            if (try? await ExternalTools.shared.runProcess(executable: ffmpeg, arguments: libArgs)) != nil {
                return outputURL
            }
        }
        _ = try await ExternalTools.shared.runProcess(executable: ffmpeg, arguments: args)
        return outputURL
    }
}
