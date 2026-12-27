// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        NSApp.activate(ignoringOtherApps: true)
        Task { @MainActor in
            if !SecurityGuard.verifyBundleIntegrity() {
                let alert = NSAlert()
                alert.messageText = "Lemonn Integrity Check Failed"
                alert.informativeText = "This copy of Lemonn appears modified or corrupted. Please reinstall from the official release."
                alert.alertStyle = .critical
                alert.addButton(withTitle: "Quit")
                alert.runModal()
                NSApp.terminate(nil)
                return
            }
            AppState.shared.startDragMonitor()
            UpdateManager.shared.startPeriodicChecks()
            if !AppState.shared.hasCompletedOnboarding {
                // First-time launch: show Introduction & Instructions before opening the Circle
                AppState.shared.showOnboarding(startingAt: .intro)
            } else {
                // Returning launch: open ONLY the pure borderless Circle controller
                AppState.shared.showRadialWheelCenteredOnScreen(mode: .convert)
            }
        }
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        Task { @MainActor in
            if AppState.shared.isOnboardingVisible {
                AppState.shared.showOnboarding(startingAt: AppState.shared.onboardingStep)
            } else if !AppState.shared.isRadialWheelVisible {
                AppState.shared.showRadialWheelCenteredOnScreen(mode: AppState.shared.radialMode)
            }
        }
        return true
    }

    func application(_ application: NSApplication, open urls: [URL]) {
        Task { @MainActor in
            AppState.shared.radialPreviewURLs = urls
            AppState.shared.showRadialWheelCenteredOnScreen(mode: .convert, urls: urls)
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        false
    }
}

@main
struct LemonnApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @StateObject private var appState = AppState.shared
    @Environment(\.openWindow) private var openWindow

    var body: some Scene {
        // Pure Menu Bar controller (shows the concise instruction card & shortcuts)
        MenuBarExtra("Lemonn", systemImage: "circle.grid.cross.fill") {
            MenuBarPopoverView(
                appState: appState,
                onOpenCircle: {
                    appState.showRadialWheelCenteredOnScreen(mode: appState.radialMode)
                },
                onOpenStudio: {
                    appState.openStudioWindowAction = { openWindow(id: "studio") }
                    appState.showStudioWindow()
                }
            )
        }
        .menuBarExtraStyle(.window)

        // Optional Batch & Editors window — only opened if explicitly clicked from Menu Bar
        Window("Lemonn Batch & Editors", id: "studio") {
            StudioContentView(appState: appState)
                .frame(minWidth: 880, minHeight: 560)
        }

        Settings {
            SettingsView(appState: appState)
        }
    }
}

struct StudioContentView: View {
    @ObservedObject var appState: AppState

    var body: some View {
        HSplitView {
            DropZoneView(appState: appState)
                .frame(minWidth: 480)

            OptionsPanelView(appState: appState)
                .frame(minWidth: 320, maxWidth: 420)
        }
    }
}

struct MenuBarPopoverView: View {
    @ObservedObject var appState: AppState
    @ObservedObject private var updater = UpdateManager.shared
    let onOpenCircle: () -> Void
    let onOpenStudio: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "circle.grid.cross.fill")
                    .font(.title3)
                    .foregroundStyle(Color.lemonAccent)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Lemonn")
                        .font(.headline)
                    Text("Press \(appState.globalHotkeyPreset.shortBadge) anywhere")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Button {
                    onOpenCircle()
                } label: {
                    Text(appState.isRadialWheelVisible ? "Active" : "Circle")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(Color.black)
                }
                .buttonStyle(.borderedProminent)
                .tint(Color.lemonAccent)
                .controlSize(.small)
            }

            // Shift-guarded section switches (no accidental triggers during normal Cmd/Opt/Ctrl shortcuts)
            HStack(spacing: 8) {
                shortcutBadge("⇧ + ⌘", label: "Convert", color: Color.lemonAccent) {
                    appState.showRadialWheelCenteredOnScreen(mode: .convert)
                }
                shortcutBadge("⇧ + ⌥", label: "Tools", color: Color(red: 0.25, green: 0.85, blue: 0.96)) {
                    appState.showRadialWheelCenteredOnScreen(mode: .tools)
                }
                shortcutBadge("⇧ + ⌃", label: "Actions", color: Color(red: 0.34, green: 0.88, blue: 0.52)) {
                    appState.showRadialWheelCenteredOnScreen(mode: .actions)
                }
            }

            if !appState.jobHistory.isEmpty {
                Divider()
                Text("Recent")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                ForEach(appState.jobHistory.prefix(4)) { entry in
                    HStack {
                        Image(systemName: entry.succeeded ? "checkmark.circle.fill" : "xmark.circle.fill")
                            .foregroundStyle(entry.succeeded ? Color.lemonAccent : .red)
                            .font(.caption)
                        Text("\(entry.operation) (\(entry.itemCount) • .\(entry.fileExtension))")
                            .font(.caption)
                            .lineLimit(1)
                        Spacer()
                        Text(entry.formattedTime)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }

            if let rel = updater.availableRelease {
                Button {
                    updater.presentUpdateAlert(for: rel)
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "arrow.down.circle.fill")
                            .foregroundStyle(Color.lemonAccent)
                        Text("Update Available: \(rel.tagName)")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.primary)
                        Spacer()
                        Text("Install")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(Color.black)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.lemonAccent)
                            .clipShape(Capsule())
                    }
                    .padding(.horizontal, 9)
                    .padding(.vertical, 6)
                    .background(Color.lemonAccent.opacity(0.14))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
            }

            Divider()

            HStack {
                SettingsLink {
                    Text("Settings...")
                }
                .buttonStyle(.borderless)
                Text("•")
                    .foregroundStyle(.tertiary)
                Button("Guide...") {
                    appState.showOnboarding(startingAt: .intro)
                }
                .buttonStyle(.borderless)
                Text("•")
                    .foregroundStyle(.tertiary)
                Button("Updates") {
                    Task { await updater.checkForUpdates(userInitiated: true) }
                }
                .buttonStyle(.borderless)
                Spacer()
                Button("Quit") {
                    NSApp.terminate(nil)
                }
                .buttonStyle(.borderless)
                .foregroundStyle(.secondary)
            }
            .font(.caption)
        }
        .padding(14)
        .frame(width: 292)
    }

    private func shortcutBadge(_ keys: String, label: String, color: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Text(keys)
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(color)
                Text(label)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
            .background(color.opacity(0.14))
            .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
    }
}
