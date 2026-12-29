// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

struct SettingsView: View {
    @ObservedObject var appState: AppState
    @ObservedObject private var updater = UpdateManager.shared

    private var missingBrewFormulae: [String] {
        appState.optionalTools.filter { !$0.isInstalled }.map(\.brewFormula)
    }

    private var brewInstallCommand: String {
        let formulae = missingBrewFormulae.filter { !$0.hasPrefix("--cask") }
        let casks = missingBrewFormulae.filter { $0.hasPrefix("--cask") }
        var cmds: [String] = []
        if !formulae.isEmpty {
            cmds.append("brew install \(formulae.joined(separator: " "))")
        }
        if !casks.isEmpty {
            cmds.append("brew install \(casks.joined(separator: " "))")
        }
        return cmds.joined(separator: " && ")
    }

    var body: some View {
        Form {
            Section("Instant Open Shortcut") {
                Picker("Toggle Circle Anywhere", selection: Binding(
                    get: { appState.globalHotkeyPreset },
                    set: { appState.setGlobalHotkey($0) }
                )) {
                    ForEach(GlobalHotkeyPreset.allCases) { preset in
                        Text(preset.displayName).tag(preset)
                    }
                }

                Toggle("Launch Lemonn at Login", isOn: Binding(
                    get: { appState.launchAtLogin },
                    set: { appState.setLaunchAtLogin($0) }
                ))

                Text("Works system-wide from any app with zero Accessibility permissions needed.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section("Circle Drag Controls") {
                let sectionModifierChoices = DragModifierChoice.allCases.filter { $0 != .shift }
                Toggle("Enable Circle on Modifier + Drag", isOn: $appState.enableModifierDragWheel)
                Picker("Convert Circle", selection: $appState.convertModifier) {
                    ForEach(sectionModifierChoices) { choice in
                        Text(choice.rawValue).tag(choice)
                    }
                }
                Picker("Tools Circle", selection: $appState.toolsModifier) {
                    ForEach(sectionModifierChoices) { choice in
                        Text(choice.rawValue).tag(choice)
                    }
                }
                Picker("Actions Circle", selection: $appState.actionsModifier) {
                    ForEach(sectionModifierChoices) { choice in
                        Text(choice.rawValue).tag(choice)
                    }
                }
                if Set([appState.convertModifier, appState.toolsModifier, appState.actionsModifier]).count < 3 {
                    Label("Each section should use a different modifier key (Command, Option, Control).", systemImage: "exclamationmark.triangle.fill")
                        .font(.caption)
                        .foregroundStyle(.orange)
                }
                Text("Hold Shift while dragging any file in Finder to open the Circle. Inside the Circle, press Shift + Command (Convert), Shift + Option (Tools), or Shift + Control (Actions). Press Escape to cancel.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                Divider()

                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text("Wheel Size")
                            .fontWeight(.medium)
                        Spacer()
                        Text("\(Int(RadialGeometry.canvasSize(forScale: CGFloat(appState.wheelScale)))) pt · \(Int(round(appState.wheelScale * 100)))%")
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundStyle(.secondary)
                        Button("Reset") {
                            appState.wheelScale = Double(RadialGeometry.defaultWheelScale)
                        }
                        .controlSize(.small)
                        .disabled(abs(appState.wheelScale - Double(RadialGeometry.defaultWheelScale)) < 0.001)
                    }

                    HStack(spacing: 8) {
                        Button {
                            appState.wheelScale = Double(RadialGeometry.clampedScale(CGFloat(appState.wheelScale - 0.05)))
                        } label: {
                            Image(systemName: "minus.circle")
                        }
                        .buttonStyle(.borderless)
                        .help("Decrease wheel size")

                        Slider(
                            value: $appState.wheelScale,
                            in: Double(RadialGeometry.minWheelScale)...Double(RadialGeometry.maxWheelScale),
                            step: 0.05
                        )
                        .accessibilityLabel("Wheel Size")

                        Button {
                            appState.wheelScale = Double(RadialGeometry.clampedScale(CGFloat(appState.wheelScale + 0.05)))
                        } label: {
                            Image(systemName: "plus.circle")
                        }
                        .buttonStyle(.borderless)
                        .help("Increase wheel size")
                    }

                    Text("Adjusts both the embedded Circle and the global floating wheel immediately.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            Section("Output Defaults") {
                Picker("Destination", selection: $appState.options.outputDestination) {
                    ForEach(OutputDestination.allCases) { dest in
                        Text(dest.rawValue).tag(dest)
                    }
                }

                TextField("Filename Suffix", text: $appState.options.filenameSuffix)
                Toggle("Overwrite existing files", isOn: $appState.options.overwriteExisting)
                Toggle("Move original to Trash after verified conversion", isOn: $appState.options.replaceOriginalMoveToTrash)
                Toggle("Reveal converted files in Finder", isOn: $appState.options.revealInFinderOnFinish)
            }

            Section("Updates") {
                Toggle("Automatically check for updates", isOn: $updater.autoCheckEnabled)
                Toggle("Install updates silently in background", isOn: $updater.silentAutoUpdate)
                    .disabled(!updater.autoCheckEnabled)
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Current version: v\(updater.currentVersion)")
                            .font(.caption.weight(.medium))
                        if let msg = updater.statusMessage {
                            Text(msg)
                                .font(.caption2)
                                .foregroundStyle(updater.availableRelease != nil ? Color.lemonAccent : .secondary)
                        }
                    }
                    Spacer()
                    Button("From File...") {
                        updater.installFromLocalFileInteractively()
                    }
                    .disabled(updater.isDownloading)
                    if let rel = updater.availableRelease {
                        Button("Install \(rel.tagName)") {
                            Task { await updater.downloadAndInstall(rel) }
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(Color.lemonAccent)
                        .disabled(updater.isDownloading)
                    } else {
                        Button(updater.isChecking ? "Checking..." : "Check Now") {
                            Task { await updater.checkForUpdates(userInitiated: true) }
                        }
                        .disabled(updater.isChecking)
                    }
                }
            }

            Section("Help & Getting Started") {
                HStack {
                    Text("Replay the welcome introduction and controls guide.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button("Show Guide...") {
                        appState.showOnboarding(startingAt: .intro)
                    }
                }
            }

            Section("Optional Free Homebrew Power-Ups") {
                Text("Lemonn works offline out of the box using built-in macOS frameworks. Installing these free open-source tools unlocks extra formats:")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                ForEach(appState.optionalTools) { tool in
                    HStack {
                        Image(systemName: tool.isInstalled ? "checkmark.circle.fill" : "circle.dashed")
                            .foregroundStyle(tool.isInstalled ? .green : .secondary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tool.name)
                                .font(.body.weight(.medium))
                            Text(tool.unlocksDescription)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(tool.isInstalled ? "Installed" : "brew install \(tool.brewFormula)")
                            .font(.caption.monospaced())
                            .foregroundStyle(tool.isInstalled ? .green : .secondary)
                    }
                }

                HStack {
                    Button("Refresh Detection") {
                        appState.refreshOptionalTools()
                    }
                    Spacer()
                    if !brewInstallCommand.isEmpty {
                        Button(appState.copiedBrewCommand ? "Copied!" : "Copy Brew Install Command") {
                            NSPasteboard.general.clearContents()
                            NSPasteboard.general.setString(brewInstallCommand, forType: .string)
                            appState.copiedBrewCommand = true
                            DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
                                appState.copiedBrewCommand = false
                            }
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(Color.lemonAccent)
                    }
                }
            }
        }
        .formStyle(.grouped)
        .frame(width: 560, height: 540)
    }
}
