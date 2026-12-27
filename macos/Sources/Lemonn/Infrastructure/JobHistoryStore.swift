// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

/// Non-sensitive local operation history (Spec Section 9.2 & 9.5 — no file contents or private metadata).
struct JobHistoryEntry: Identifiable, Codable, Equatable {
    let id: UUID
    let timestamp: Date
    let operation: String
    let fileExtension: String
    let itemCount: Int
    let originalBytes: Int64
    let outputBytes: Int64
    let succeeded: Bool

    var formattedTime: String {
        timestamp.formatted(date: .omitted, time: .shortened)
    }
}

final class JobHistoryStore: @unchecked Sendable {
    static let shared = JobHistoryStore()
    private let maxEntries = 50
    private let fileURL: URL
    private let queue = DispatchQueue(label: "org.opensource.Lemonn.history", qos: .utility)
    private let lock = NSLock()
    private var cache: [JobHistoryEntry]?

    init() {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = appSupport.appendingPathComponent("Lemonn", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        self.fileURL = dir.appendingPathComponent("history.json")
    }

    func load() -> [JobHistoryEntry] {
        lock.lock()
        if let cache {
            lock.unlock()
            return cache
        }
        lock.unlock()

        let loaded: [JobHistoryEntry]
        if let data = try? Data(contentsOf: fileURL),
           let entries = try? JSONDecoder().decode([JobHistoryEntry].self, from: data) {
            loaded = entries
        } else {
            loaded = []
        }

        lock.lock()
        cache = loaded
        lock.unlock()
        return loaded
    }

    func append(_ entry: JobHistoryEntry) -> [JobHistoryEntry] {
        var current = load()
        current.insert(entry, at: 0)
        if current.count > maxEntries {
            current = Array(current.prefix(maxEntries))
        }
        lock.lock()
        cache = current
        lock.unlock()

        let snapshot = current
        let destURL = fileURL
        queue.async {
            if let data = try? JSONEncoder().encode(snapshot) {
                try? data.write(to: destURL, options: .atomic)
            }
        }
        return current
    }

    func clear() {
        lock.lock()
        cache = []
        lock.unlock()
        let destURL = fileURL
        queue.async {
            try? FileManager.default.removeItem(at: destURL)
        }
    }
}
