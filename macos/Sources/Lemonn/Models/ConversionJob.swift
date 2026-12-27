// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

enum JobStatus: Equatable {
    case pending
    case running
    case completed
    case failed(String)

    var label: String {
        switch self {
        case .pending: return "Ready"
        case .running: return "Processing..."
        case .completed: return "Done"
        case .failed(let msg): return "Error: \(msg)"
        }
    }

    var isCompleted: Bool {
        if case .completed = self { return true }
        return false
    }
}

struct ConversionJob: Identifiable {
    let id = UUID()
    let inputURL: URL
    let category: FileCategory
    let originalSize: Int64
    var outputURLs: [URL] = []
    var outputSize: Int64 = 0
    var status: JobStatus = .pending
    var progress: Double = 0
    var note: String = ""

    init(inputURL: URL) {
        self.inputURL = inputURL
        self.category = FileCategory.detect(for: inputURL)
        let attrs = try? FileManager.default.attributesOfItem(atPath: inputURL.path)
        self.originalSize = (attrs?[.size] as? Int64) ?? 0
    }

    var formattedOriginalSize: String {
        ByteCountFormatter.string(fromByteCount: originalSize, countStyle: .file)
    }

    var formattedOutputSize: String {
        guard outputSize > 0 else { return "—" }
        return ByteCountFormatter.string(fromByteCount: outputSize, countStyle: .file)
    }

    var savingsDescription: String? {
        guard originalSize > 0, outputSize > 0 else { return nil }
        let diff = Double(originalSize - outputSize) / Double(originalSize) * 100.0
        if diff >= 1 {
            return String(format: "-%.0f%%", diff)
        } else if diff <= -1 {
            return String(format: "+%.0f%%", abs(diff))
        }
        return "0%"
    }
}

struct MetadataEntry: Identifiable, Hashable {
    let id = UUID()
    let group: String
    let key: String
    let value: String
}
