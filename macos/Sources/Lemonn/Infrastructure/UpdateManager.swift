// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import Foundation
import UserNotifications

struct AvailableRelease: Equatable {
    let tagName: String
    let version: String
    let notes: String
    let htmlURL: URL
    let downloadURL: URL?
    let assetName: String?
}

@MainActor
final class UpdateManager: ObservableObject {
    static let shared = UpdateManager()

    nonisolated static let repoSlug = "Radityaa06/Lemonn"
    static let latestAPIURL = URL(string: "https://api.github.com/repos/\(repoSlug)/releases/latest")!
    static let latestWebURL = URL(string: "https://github.com/\(repoSlug)/releases/latest")!
    static let autoCheckDefaultsKey = "lemonn.autoCheckUpdates"
    static let silentUpdateDefaultsKey = "lemonn.silentAutoUpdate"
    nonisolated static let macAssetName = "Lemonn-macOS-universal.zip"

    @Published var autoCheckEnabled: Bool {
        didSet { UserDefaults.standard.set(autoCheckEnabled, forKey: Self.autoCheckDefaultsKey) }
    }
    @Published var silentAutoUpdate: Bool {
        didSet { UserDefaults.standard.set(silentAutoUpdate, forKey: Self.silentUpdateDefaultsKey) }
    }
    @Published var isChecking = false
    @Published var isDownloading = false
    @Published var statusMessage: String?
    @Published var availableRelease: AvailableRelease?

    private var periodicTimer: Timer?
    private var lastNotifiedTag: String?

    var currentVersion: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.3"
    }

    private init() {
        if UserDefaults.standard.object(forKey: Self.autoCheckDefaultsKey) == nil {
            autoCheckEnabled = true
        } else {
            autoCheckEnabled = UserDefaults.standard.bool(forKey: Self.autoCheckDefaultsKey)
        }
        if UserDefaults.standard.object(forKey: Self.silentUpdateDefaultsKey) == nil {
            silentAutoUpdate = true
        } else {
            silentAutoUpdate = UserDefaults.standard.bool(forKey: Self.silentUpdateDefaultsKey)
        }
    }

    func startPeriodicChecks() {
        if autoCheckEnabled {
            DispatchQueue.main.asyncAfter(deadline: .now() + 6.0) { [weak self] in
                Task { @MainActor in
                    await self?.checkForUpdates(userInitiated: false)
                }
            }
        }
        periodicTimer?.invalidate()
        periodicTimer = Timer.scheduledTimer(withTimeInterval: 12 * 3600, repeats: true) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.autoCheckEnabled else { return }
                await self.checkForUpdates(userInitiated: false)
            }
        }
    }

    /// Semantic version comparator (`"2.1.0"` > `"2.0.0"`, strips leading `"v"`).
    nonisolated static func isVersion(_ candidate: String, newerThan current: String) -> Bool {
        let parse: (String) -> [Int] = { raw in
            raw.trimmingCharacters(in: .whitespacesAndNewlines)
                .replacingOccurrences(of: "^[vV]", with: "", options: .regularExpression)
                .split(separator: "-")
                .first
                .map { $0.split(separator: ".").map { Int($0) ?? 0 } } ?? [0]
        }
        let a = parse(candidate)
        let b = parse(current)
        let n = max(a.count, b.count)
        for i in 0..<n {
            let av = i < a.count ? a[i] : 0
            let bv = i < b.count ? b[i] : 0
            if av != bv { return av > bv }
        }
        return false
    }

    /// Extracts the release tag from a GitHub redirect URL like
    /// `https://github.com/Radityaa06/Lemonn/releases/tag/v1.1.2`.
    nonisolated static func extractTag(fromReleaseURL url: URL) -> String? {
        guard SecurityGuard.isTrustedUpdateURL(url),
              url.host?.lowercased() == "github.com" else {
            return nil
        }
        let repoParts = repoSlug.split(separator: "/").map(String.init)
        let parts = url.pathComponents
        guard parts.count >= 6,
              parts[0] == "/",
              Array(parts[1...2]) == repoParts,
              parts[3] == "releases",
              parts[4] == "tag" else {
            return nil
        }
        let tag = parts[5].trimmingCharacters(in: .whitespacesAndNewlines)
        guard !tag.isEmpty, tag.lowercased() != "latest" else { return nil }
        return tag
    }

    nonisolated static func directDownloadURL(forTag tag: String) -> URL? {
        let trimmed = tag.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !trimmed.contains("/") else { return nil }
        var comps = URLComponents()
        comps.scheme = "https"
        comps.host = "github.com"
        comps.path = "/\(repoSlug)/releases/download/\(trimmed)/\(macAssetName)"
        guard let url = comps.url, SecurityGuard.isTrustedUpdateURL(url) else { return nil }
        return url
    }

    private final class NoRedirectDelegate: NSObject, URLSessionTaskDelegate {
        func urlSession(
            _ session: URLSession,
            task: URLSessionTask,
            willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest,
            completionHandler: @escaping (URLRequest?) -> Void
        ) {
            completionHandler(nil)
        }
    }

    private func fetchLatestReleaseViaAPI() async throws -> (release: AvailableRelease?, statusCode: Int?) {
        var req = URLRequest(url: Self.latestAPIURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12)
        req.setValue("Lemonn/\(currentVersion)", forHTTPHeaderField: "User-Agent")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        let (data, response) = try await URLSession.shared.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            return (nil, nil)
        }
        guard http.statusCode == 200 else {
            return (nil, http.statusCode)
        }
        let decoded = try JSONDecoder().decode(GitHubReleaseDTO.self, from: data)
        let remoteVersion = decoded.tagName.replacingOccurrences(of: "^[vV]", with: "", options: .regularExpression)
        let asset = decoded.assets.first(where: { $0.name == Self.macAssetName })
            ?? decoded.assets.first(where: { $0.name.lowercased().hasSuffix(".zip") && $0.name.lowercased().contains("mac") })
        let release = AvailableRelease(
            tagName: decoded.tagName,
            version: remoteVersion,
            notes: decoded.body ?? "",
            htmlURL: URL(string: decoded.htmlURL) ?? Self.latestWebURL,
            downloadURL: asset.flatMap { URL(string: $0.browserDownloadURL) },
            assetName: asset?.name
        )
        return (release, 200)
    }

    /// Rate-limit-free fallback: inspects the 302 redirect on `github.com/<repo>/releases/latest`
    /// and probes the direct asset URL without touching `api.github.com`'s 60 req/hr quota.
    private func fetchLatestReleaseViaWebRedirect() async throws -> AvailableRelease {
        let delegate = NoRedirectDelegate()
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 15
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: config, delegate: delegate, delegateQueue: nil)
        defer { session.finishTasksAndInvalidate() }

        var req = URLRequest(url: Self.latestWebURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        req.httpMethod = "HEAD"
        req.setValue("Lemonn/\(currentVersion)", forHTTPHeaderField: "User-Agent")

        let (_, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse,
              let location = http.value(forHTTPHeaderField: "Location"),
              let redirectURL = URL(string: location, relativeTo: Self.latestWebURL)?.absoluteURL,
              let tag = Self.extractTag(fromReleaseURL: redirectURL) else {
            throw ConverterError.failedToLoadInput("Could not determine latest version from GitHub.")
        }

        let remoteVersion = tag.replacingOccurrences(of: "^[vV]", with: "", options: .regularExpression)
        var verifiedDownload: URL?
        if let candidate = Self.directDownloadURL(forTag: tag) {
            var assetReq = URLRequest(url: candidate, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12)
            assetReq.httpMethod = "HEAD"
            assetReq.setValue("Lemonn/\(currentVersion)", forHTTPHeaderField: "User-Agent")
            if let (_, assetResp) = try? await session.data(for: assetReq),
               let assetHTTP = assetResp as? HTTPURLResponse {
                if assetHTTP.statusCode == 200 {
                    verifiedDownload = candidate
                } else if (300...399).contains(assetHTTP.statusCode),
                          let loc = assetHTTP.value(forHTTPHeaderField: "Location"),
                          let resolved = URL(string: loc, relativeTo: candidate)?.absoluteURL,
                          SecurityGuard.isTrustedUpdateURL(resolved) {
                    verifiedDownload = candidate
                }
            }
        }

        return AvailableRelease(
            tagName: tag,
            version: remoteVersion,
            notes: "A new version of Lemonn is ready to install.",
            htmlURL: redirectURL,
            downloadURL: verifiedDownload,
            assetName: verifiedDownload != nil ? Self.macAssetName : nil
        )
    }

    func checkForUpdates(userInitiated: Bool) async {
        guard !isChecking, !isDownloading else { return }
        isChecking = true
        if userInitiated { statusMessage = "Checking for updates..." }
        defer { isChecking = false }

        var apiStatus: Int?
        var resolvedRelease: AvailableRelease?

        do {
            let apiResult = try await fetchLatestReleaseViaAPI()
            apiStatus = apiResult.statusCode
            resolvedRelease = apiResult.release
        } catch {
            // Fall through to the non-rate-limited web redirect check.
        }

        if resolvedRelease == nil {
            do {
                resolvedRelease = try await fetchLatestReleaseViaWebRedirect()
            } catch {
                if userInitiated {
                    if apiStatus == 403 || apiStatus == 429 {
                        statusMessage = "GitHub API rate limit hit. Try again shortly."
                    } else if let apiStatus {
                        statusMessage = "Could not reach GitHub Releases (HTTP \(apiStatus))."
                    } else {
                        statusMessage = "Update check failed: \(error.localizedDescription)"
                    }
                }
                return
            }
        }

        guard let release = resolvedRelease else { return }

        if Self.isVersion(release.version, newerThan: currentVersion) {
            availableRelease = release
            statusMessage = "Update available: \(release.tagName)"
            if !userInitiated && silentAutoUpdate && release.downloadURL != nil {
                lastNotifiedTag = release.tagName
                await postSystemNotification(
                    title: "Updating Lemonn to \(release.tagName)",
                    body: "Installing silently in the background and relaunching..."
                )
                await downloadAndInstall(release)
            } else if userInitiated || lastNotifiedTag != release.tagName {
                lastNotifiedTag = release.tagName
                await postSystemNotification(
                    title: "Lemonn \(release.tagName) Available",
                    body: "Click 'Check for Updates' in the Menu Bar to install the latest version."
                )
                if userInitiated {
                    presentUpdateAlert(for: release)
                }
            }
        } else {
            availableRelease = nil
            if userInitiated {
                statusMessage = "You're up to date (v\(currentVersion))."
            }
        }
    }

    private func postSystemNotification(title: String, body: String) async {
        guard Bundle.main.bundleURL.pathExtension == "app" else { return }
        let center = UNUserNotificationCenter.current()
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
        guard granted else { return }

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        let req = UNNotificationRequest(identifier: "lemonn.update.\(UUID().uuidString)", content: content, trigger: nil)
        try? await center.add(req)
    }

    /// Offline installer: picks a local Lemonn-macOS-universal.zip or Lemonn.app, verifies signature + bundle ID, and upgrades in place.
    func installFromLocalFileInteractively() {
        let panel = NSOpenPanel()
        panel.title = "Select Lemonn Update Package"
        panel.message = "Choose a downloaded Lemonn-macOS-universal.zip or Lemonn.app."
        panel.allowsMultipleSelection = false
        panel.canChooseDirectories = true
        panel.canChooseFiles = true
        panel.allowedContentTypes = [.zip, .applicationBundle]
        NSApp.activate(ignoringOtherApps: true)
        guard panel.runModal() == .OK, let picked = panel.url else { return }
        Task { await installLocalPackage(from: picked) }
    }

    func installLocalPackage(from localURL: URL) async {
        guard !isDownloading else { return }
        isDownloading = true
        statusMessage = "Verifying local update..."
        defer { isDownloading = false }
        let staging = FileManager.default.temporaryDirectory
            .appendingPathComponent("LemonnLocalUpdate-\(UUID().uuidString)", isDirectory: true)
        var handoffToUpdater = false
        defer {
            if !handoffToUpdater {
                try? FileManager.default.removeItem(at: staging)
            }
        }
        do {
            try FileManager.default.createDirectory(at: staging, withIntermediateDirectories: true)

            let candidateApp: URL
            if localURL.pathExtension.lowercased() == "zip" {
                _ = try await ExternalTools.shared.runProcess(
                    executable: "/usr/bin/ditto",
                    arguments: ["-x", "-k", localURL.path, staging.path]
                )
                candidateApp = staging.appendingPathComponent("Lemonn.app", isDirectory: true)
            } else if localURL.pathExtension.lowercased() == "app" {
                candidateApp = staging.appendingPathComponent("Lemonn.app", isDirectory: true)
                try FileManager.default.copyItem(at: localURL, to: candidateApp)
            } else {
                throw ConverterError.failedToLoadInput("Unsupported package: \(localURL.lastPathComponent)")
            }

            handoffToUpdater = try await verifyAndSwapApp(newApp: candidateApp, staging: staging, label: localURL.lastPathComponent)
        } catch {
            statusMessage = "Offline update failed: \(error.localizedDescription)"
        }
    }

    nonisolated static func shellQuote(_ value: String) -> String {
        "'" + value.replacingOccurrences(of: "'", with: "'\"'\"'") + "'"
    }

    private func verifyAndSwapApp(newApp: URL, staging: URL, label: String) async throws -> Bool {
        guard FileManager.default.fileExists(atPath: newApp.path) else {
            throw ConverterError.failedToLoadInput("Update package did not contain Lemonn.app.")
        }

        // Strict signature & bundle-ID verification before replacing running bundle
        _ = try await ExternalTools.shared.runProcess(
            executable: "/usr/bin/codesign",
            arguments: ["--verify", "--deep", "--strict", newApp.path]
        )
        let plistURL = newApp.appendingPathComponent("Contents/Info.plist")
        guard let data = try? Data(contentsOf: plistURL),
              let plist = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any],
              let remoteID = plist["CFBundleIdentifier"] as? String else {
            throw ConverterError.failedToLoadInput("Update package Info.plist missing or unreadable.")
        }
        guard remoteID == SecurityGuard.expectedBundleID else {
            throw ConverterError.failedToLoadInput("Update bundle identifier mismatch (\(remoteID)).")
        }

        let targetApp = Bundle.main.bundleURL.pathExtension == "app"
            ? Bundle.main.bundleURL
            : URL(fileURLWithPath: "/Applications/Lemonn.app")

        let targetParent = targetApp.deletingLastPathComponent()
        guard FileManager.default.isWritableFile(atPath: targetParent.path) else {
            statusMessage = "Verified — drag Lemonn.app into Applications."
            NSWorkspace.shared.activateFileViewerSelecting([newApp])
            return true
        }

        statusMessage = "Installing \(label) & restarting..."
        let pid = ProcessInfo.processInfo.processIdentifier
        let scriptPath = staging.appendingPathComponent("apply_update.sh")
        let qTarget = Self.shellQuote(targetApp.path)
        let qOld = Self.shellQuote("\(targetApp.path).old")
        let qNew = Self.shellQuote(newApp.path)
        let qStaging = Self.shellQuote(staging.path)
        let script = """
        #!/bin/sh
        PID=\(pid)
        while kill -0 "$PID" 2>/dev/null; do sleep 0.2; done
        rm -rf \(qOld)
        mv \(qTarget) \(qOld) 2>/dev/null || true
        cp -R \(qNew) \(qTarget)
        xattr -dr com.apple.quarantine \(qTarget) 2>/dev/null || true
        rm -rf \(qOld) \(qStaging)
        /System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f \(qTarget) 2>/dev/null || true
        open \(qTarget)
        """
        try script.write(to: scriptPath, atomically: true, encoding: .utf8)
        try FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: scriptPath.path)

        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/bin/sh")
        proc.arguments = [scriptPath.path]
        try proc.run()

        NSApp.terminate(nil)
        return true
    }

    func presentUpdateAlert(for release: AvailableRelease) {
        NSApp.activate(ignoringOtherApps: true)
        let alert = NSAlert()
        alert.messageText = "Lemonn \(release.tagName) is available"
        let snippet = release.notes.trimmingCharacters(in: .whitespacesAndNewlines)
        let preview = snippet.isEmpty ? "A new version of Lemonn is ready to install." : String(snippet.prefix(420))
        alert.informativeText = "Current version: v\(currentVersion)\n\n\(preview)"
        alert.alertStyle = .informational
        if release.downloadURL != nil {
            alert.addButton(withTitle: "Download & Install")
        }
        alert.addButton(withTitle: "View on GitHub")
        alert.addButton(withTitle: "Later")

        let response = alert.runModal()
        if release.downloadURL != nil && response == .alertFirstButtonReturn {
            Task { await downloadAndInstall(release) }
        } else if (release.downloadURL != nil && response == .alertSecondButtonReturn)
                    || (release.downloadURL == nil && response == .alertFirstButtonReturn) {
            NSWorkspace.shared.open(release.htmlURL)
        }
    }

    func downloadAndInstall(_ release: AvailableRelease) async {
        guard let url = release.downloadURL, !isDownloading else { return }
        guard SecurityGuard.isTrustedUpdateURL(url) else {
            statusMessage = "Blocked untrusted update source."
            return
        }
        isDownloading = true
        statusMessage = "Downloading \(release.tagName)..."
        defer { isDownloading = false }

        let staging = FileManager.default.temporaryDirectory
            .appendingPathComponent("LemonnUpdate-\(UUID().uuidString)", isDirectory: true)
        var handoffToUpdater = false
        defer {
            if !handoffToUpdater {
                try? FileManager.default.removeItem(at: staging)
            }
        }

        do {
            let (tempZip, response) = try await URLSession.shared.download(from: url)
            if let finalURL = response.url, !SecurityGuard.isTrustedUpdateURL(finalURL) {
                try? FileManager.default.removeItem(at: tempZip)
                statusMessage = "Blocked untrusted update redirect."
                return
            }
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                statusMessage = "Download failed."
                return
            }

            try FileManager.default.createDirectory(at: staging, withIntermediateDirectories: true)

            let zipDest = staging.appendingPathComponent("Lemonn.zip")
            try FileManager.default.moveItem(at: tempZip, to: zipDest)

            statusMessage = "Verifying update..."
            _ = try await ExternalTools.shared.runProcess(
                executable: "/usr/bin/ditto",
                arguments: ["-x", "-k", zipDest.path, staging.path]
            )

            let newApp = staging.appendingPathComponent("Lemonn.app", isDirectory: true)
            guard FileManager.default.fileExists(atPath: newApp.path) else {
                throw ConverterError.failedToLoadInput("Downloaded archive did not contain Lemonn.app.")
            }

            handoffToUpdater = try await verifyAndSwapApp(newApp: newApp, staging: staging, label: release.tagName)
        } catch {
            statusMessage = "Update failed: \(error.localizedDescription)"
        }
    }

    private struct GitHubReleaseDTO: Decodable {
        let tagName: String
        let htmlURL: String
        let body: String?
        let assets: [AssetDTO]

        enum CodingKeys: String, CodingKey {
            case tagName = "tag_name"
            case htmlURL = "html_url"
            case body
            case assets
        }

        struct AssetDTO: Decodable {
            let name: String
            let browserDownloadURL: String

            enum CodingKeys: String, CodingKey {
                case name
                case browserDownloadURL = "browser_download_url"
            }
        }
    }
}
