// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI
import UniformTypeIdentifiers

struct InteractiveWheelStageView: View {
    @ObservedObject var appState: AppState

    private var wheelScale: CGFloat {
        RadialGeometry.clampedScale(CGFloat(appState.wheelScale))
    }

    private var wheelSize: CGFloat {
        RadialGeometry.canvasSize(forScale: wheelScale)
    }

    private var activeURLs: [URL] {
        if !appState.radialPreviewURLs.isEmpty {
            return appState.radialPreviewURLs
        }
        return appState.jobs.map(\.inputURL)
    }

    private var recipes: [ConversionRecipe] {
        CapabilityResolver.resolveWheelItems(for: activeURLs, mode: appState.radialMode)
    }

    var body: some View {
        HStack(spacing: 0) {
            // Left/Center Stage: Live Interactive Radial Wheel Drop Target
            VStack(spacing: 14) {
                // Mode Pill Switcher
                HStack(spacing: 8) {
                    ForEach(RadialMode.allCases) { mode in
                        Button {
                            appState.radialMode = mode
                            appState.inlineWheelSelectedIndex = nil
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: mode.systemImage)
                                Text(mode.rawValue)
                                    .fontWeight(.semibold)
                                Text(mode.shortcutLabel.components(separatedBy: " ").first ?? "")
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.primary.opacity(0.1))
                                    .clipShape(Capsule())
                            }
                            .font(.subheadline)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(
                                appState.radialMode == mode
                                ? modeColor(mode).opacity(0.22)
                                : Color.secondary.opacity(0.12)
                            )
                            .foregroundStyle(appState.radialMode == mode ? modeColor(mode) : .primary)
                            .clipShape(Capsule())
                            .overlay(
                                Capsule().stroke(
                                    appState.radialMode == mode ? modeColor(mode) : Color.clear,
                                    lineWidth: 1.5
                                )
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 14)

                Text("Drop files directly onto any slice of the wheel — or hold ⇧ / ⌘ / ⌃ while dragging anywhere in Finder")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)

                Spacer(minLength: 4)

                // Interactive Embedded Radial Wheel with live NSDraggingDestination hover tracking
                ZStack {
                    InlineRadialWheelDisplay(appState: appState, recipes: recipes)
                    InlineWheelDropOverlay(
                        recipes: recipes,
                        wheelScale: wheelScale,
                        onDragEntered: { urls, pt in
                            if !urls.isEmpty {
                                appState.radialPreviewURLs = urls
                                appState.addFiles(urls)
                            }
                            updateInlineIndex(at: pt)
                        },
                        onDragUpdated: { pt in
                            updateInlineIndex(at: pt)
                        },
                        onDragExited: {
                            appState.inlineWheelSelectedIndex = nil
                        },
                        onDropFiles: { urls, pt in
                            let targetURLs = urls.isEmpty ? activeURLs : urls
                            updateInlineIndex(at: pt)
                            let currentRecipes = CapabilityResolver.resolveWheelItems(for: targetURLs, mode: appState.radialMode)
                            guard let idx = appState.inlineWheelSelectedIndex,
                                  currentRecipes.indices.contains(idx),
                                  currentRecipes[idx].isEnabled else {
                                // Dropped in center hub -> stage files without converting yet
                                if !urls.isEmpty {
                                    appState.radialPreviewURLs = urls
                                    appState.addFiles(urls)
                                    appState.quickStatusMessage = "Loaded \(urls.count) file(s). Click or drop on a wedge!"
                                }
                                return !urls.isEmpty
                            }
                            let chosen = currentRecipes[idx]
                            Task { @MainActor in
                                appState.executeRadialRecipe(chosen, urls: targetURLs)
                            }
                            return true
                        }
                    )
                    .frame(width: wheelSize, height: wheelSize)
                }
                .frame(width: wheelSize, height: wheelSize)

                Spacer(minLength: 4)

                // Bottom quick bar
                HStack(spacing: 10) {
                    Button {
                        appState.openFilePicker()
                    } label: {
                        Label("Pick Files...", systemImage: "plus.circle.fill")
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Color.lemonAccent)

                    if !activeURLs.isEmpty {
                        Button("Clear Files") {
                            appState.clearAllJobs()
                        }
                        .buttonStyle(.bordered)
                    }

                    Button {
                        appState.activeWorkspaceTab = .studio
                    } label: {
                        Label("Open Batch & Editors", systemImage: "slider.horizontal.3")
                    }
                    .buttonStyle(.bordered)
                }
                .padding(.bottom, 14)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(
                LinearGradient(
                    colors: [
                        Color(nsColor: .windowBackgroundColor),
                        Color.lemonAccent.opacity(0.05)
                    ],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            )

            Divider()

            // Right Side Panel: Loaded Files, Draggable Result, and Recent Local History
            VStack(alignment: .leading, spacing: 14) {
                Text("Active Files")
                    .font(.headline)

                if activeURLs.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("No files loaded yet.")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Text("Drop images, PDFs, docs, videos, audio, or archives onto the wheel to convert immediately.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.secondary.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                } else {
                    ScrollView {
                        VStack(spacing: 6) {
                            ForEach(activeURLs, id: \.path) { url in
                                HStack(spacing: 8) {
                                    Image(systemName: FileCategory.detect(for: url).systemImage)
                                        .foregroundStyle(Color.lemonAccent)
                                    Text(url.lastPathComponent)
                                        .font(.caption.weight(.medium))
                                        .lineLimit(1)
                                    Spacer()
                                    Text(FileCategory.detect(for: url).rawValue)
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                    Button {
                                        appState.radialPreviewURLs.removeAll { $0 == url }
                                        appState.jobs.removeAll { $0.inputURL == url }
                                    } label: {
                                        Image(systemName: "xmark.circle.fill")
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                    .buttonStyle(.borderless)
                                    .help("Remove \(url.lastPathComponent)")
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(Color.secondary.opacity(0.08))
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                        }
                    }
                    .frame(maxHeight: 130)
                }

                if let errMsg = appState.quickErrorMessage {
                    HStack(alignment: .top, spacing: 8) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(.red)
                        Text(errMsg)
                            .font(.caption)
                            .foregroundStyle(.red)
                            .textSelection(.enabled)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.red.opacity(0.1))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                } else if appState.isConverting {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text(appState.quickStatusMessage ?? "Processing...")
                            .font(.caption.weight(.medium))
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.lemonAccent.opacity(0.14))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                } else if !appState.recentQuickOutputs.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Ready to Drag Out")
                            .font(.headline)

                        DragOutFileView(
                            urls: appState.recentQuickOutputs,
                            label: appState.recentQuickOutputs.count == 1
                                ? appState.recentQuickOutputs[0].lastPathComponent
                                : "\(appState.recentQuickOutputs.count) converted files",
                            subtitle: "Drag straight into Finder, Mail, or Desktop"
                        )
                        .frame(height: 46)

                        HStack {
                            Button {
                                NSWorkspace.shared.activateFileViewerSelecting(appState.recentQuickOutputs)
                            } label: {
                                Label("Reveal in Finder", systemImage: "folder")
                            }
                            .buttonStyle(.bordered)
                            Spacer()
                        }
                    }
                } else if let msg = appState.quickStatusMessage {
                    Text(msg)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Divider()

                HStack {
                    Text("Recent Activity")
                        .font(.headline)
                    Spacer()
                    if !appState.jobHistory.isEmpty {
                        Button("Clear") {
                            JobHistoryStore.shared.clear()
                            appState.jobHistory = []
                        }
                        .font(.caption)
                        .buttonStyle(.borderless)
                    }
                }

                if appState.jobHistory.isEmpty {
                    Text("Completed conversions & actions appear here (stored locally, zero telemetry).")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    ScrollView {
                        VStack(spacing: 6) {
                            ForEach(appState.jobHistory.prefix(10)) { entry in
                                HStack {
                                    Image(systemName: entry.succeeded ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                                        .foregroundStyle(entry.succeeded ? .green : .red)
                                        .font(.caption)
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text("\(entry.operation) • \(entry.itemCount) .\(entry.fileExtension)")
                                            .font(.caption.weight(.medium))
                                            .lineLimit(1)
                                        if entry.originalBytes > 0 && entry.outputBytes > 0 {
                                            Text("\(ByteCountFormatter.string(fromByteCount: entry.originalBytes, countStyle: .file)) → \(ByteCountFormatter.string(fromByteCount: entry.outputBytes, countStyle: .file))")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    Text(entry.formattedTime)
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                .padding(.vertical, 3)
                            }
                        }
                    }
                }

                Spacer()
            }
            .padding(16)
            .frame(width: 310)
        }
    }

    private func updateInlineIndex(at flippedPoint: CGPoint) {
        let half = wheelSize / 2
        let center = CGPoint(x: half, y: half)
        let next = RadialGeometry.segmentIndex(
            for: flippedPoint,
            center: center,
            count: recipes.count,
            scale: wheelScale
        )
        if next != appState.inlineWheelSelectedIndex {
            appState.inlineWheelSelectedIndex = next
        }
    }

    private func modeColor(_ mode: RadialMode) -> Color {
        switch mode {
        case .convert: return Color.lemonAccent
        case .tools: return Color.cyan
        case .actions: return Color.green
        }
    }
}

private struct InlineRadialWheelDisplay: View {
    @ObservedObject var appState: AppState
    let recipes: [ConversionRecipe]
    private var wheelScale: CGFloat {
        RadialGeometry.clampedScale(CGFloat(appState.wheelScale))
    }
    private var wheelSize: CGFloat {
        RadialGeometry.canvasSize(forScale: wheelScale)
    }
    private var outerRadius: CGFloat {
        RadialGeometry.outerRadius(forScale: wheelScale)
    }
    private var innerRadius: CGFloat {
        RadialGeometry.innerRadius(forScale: wheelScale)
    }

    private var selectedRecipe: ConversionRecipe? {
        guard let idx = appState.inlineWheelSelectedIndex, recipes.indices.contains(idx) else { return nil }
        return recipes[idx]
    }

    private var activeURLs: [URL] {
        appState.radialPreviewURLs.isEmpty ? appState.jobs.map(\.inputURL) : appState.radialPreviewURLs
    }

    private var modeAccent: Color {
        switch appState.radialMode {
        case .convert: return Color.lemonAccent
        case .tools: return Color.cyan
        case .actions: return Color.green
        }
    }

    var body: some View {
        let scale = wheelScale
        let size = wheelSize
        let outerR = outerRadius
        let innerR = innerRadius
        let wedgePad = max(2, 3 * scale)
        let selectedPop = max(3, 5 * scale)
        ZStack {
            Circle()
                .fill(Color(white: 0.12).opacity(0.92))
                .frame(width: outerR * 2 + round(12 * scale), height: outerR * 2 + round(12 * scale))
                .overlay(Circle().strokeBorder(modeAccent.opacity(0.35), lineWidth: 1.5))
                .shadow(color: .black.opacity(0.32), radius: 20 * scale, y: 6 * scale)

            ForEach(Array(recipes.enumerated()), id: \.element.id) { idx, recipe in
                let angles = RadialGeometry.angleRange(for: idx, count: recipes.count)
                let isSelected = appState.inlineWheelSelectedIndex == idx
                let mid = RadialGeometry.midpoint(
                    for: idx,
                    count: recipes.count,
                    radius: (innerR + outerR) / 2.0,
                    center: CGPoint(x: size / 2, y: size / 2)
                )

                ZStack {
                    RadialWedgeShape(
                        innerRadius: innerR + wedgePad,
                        outerRadius: isSelected && recipe.isEnabled ? outerR + selectedPop : outerR,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                    .fill(!recipe.isEnabled ? Color.white.opacity(0.05) : (isSelected ? modeAccent.opacity(0.9) : Color.white.opacity(0.11)))
                    .overlay(
                        RadialWedgeShape(
                            innerRadius: innerR + wedgePad,
                            outerRadius: isSelected && recipe.isEnabled ? outerR + selectedPop : outerR,
                            startAngle: .degrees(angles.startDeg),
                            endAngle: .degrees(angles.endDeg)
                        )
                        .stroke(isSelected ? Color.white.opacity(0.85) : Color.white.opacity(0.12), lineWidth: isSelected ? 2 : 1)
                    )
                    .animation(.easeOut(duration: 0.11), value: isSelected)

                    VStack(spacing: max(2, 4 * scale)) {
                        Image(systemName: recipe.systemImage)
                            .font(.system(size: max(14, 22 * scale), weight: .semibold))
                            .foregroundStyle(!recipe.isEnabled ? .white.opacity(0.35) : (isSelected ? .white : modeAccent))
                        Text(recipe.title)
                            .font(.system(size: max(9.5, 13 * scale), weight: .bold))
                            .foregroundStyle(recipe.isEnabled ? .white : .white.opacity(0.45))
                            .lineLimit(1)
                    }
                    .frame(width: round(96 * scale))
                    .position(mid)
                }
            }

            // Center hub
            VStack(spacing: max(2, 5 * scale)) {
                if let selected = selectedRecipe {
                    Image(systemName: selected.systemImage)
                        .font(.system(size: max(14, 22 * scale), weight: .bold))
                        .foregroundStyle(selected.isEnabled ? modeAccent : .red)
                    Text(selected.title)
                        .font(.system(size: max(10.5, 14.5 * scale), weight: .bold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(selected.disabledReason ?? selected.subtitle)
                        .font(.system(size: max(8.5, 10.5 * scale)))
                        .foregroundStyle(selected.isEnabled ? Color.white.opacity(0.75) : Color.orange)
                        .lineLimit(2)
                        .multilineTextAlignment(.center)
                        .frame(width: round(112 * scale))
                } else {
                    Image(systemName: appState.radialMode.systemImage)
                        .font(.system(size: max(14, 22 * scale), weight: .semibold))
                        .foregroundStyle(modeAccent)
                    Text(appState.radialMode.rawValue)
                        .font(.system(size: max(10.5, 14.5 * scale), weight: .bold))
                        .foregroundStyle(.white)
                    Text(activeURLs.isEmpty ? "Drop Files" : (activeURLs.count == 1 ? activeURLs[0].lastPathComponent : "\(activeURLs.count) files"))
                        .font(.system(size: max(8.5, 10.5 * scale)))
                        .foregroundStyle(.white.opacity(0.72))
                        .lineLimit(1)
                        .frame(width: round(114 * scale))
                }
            }
            .frame(width: innerR * 2 - 4, height: innerR * 2 - 4)
            .background(
                Circle()
                    .fill(Color(white: 0.16))
                    .overlay(Circle().strokeBorder(modeAccent.opacity(0.7), lineWidth: 1.5))
            )
        }
        .frame(width: size, height: size)
    }
}

private struct InlineWheelDropOverlay: NSViewRepresentable {
    let recipes: [ConversionRecipe]
    let wheelScale: CGFloat
    let onDragEntered: ([URL], CGPoint) -> Void
    let onDragUpdated: (CGPoint) -> Void
    let onDragExited: () -> Void
    let onDropFiles: ([URL], CGPoint) -> Bool

    func makeNSView(context: Context) -> InlineWheelNSView {
        let v = InlineWheelNSView()
        v.onDragEntered = onDragEntered
        v.onDragUpdated = onDragUpdated
        v.onDragExited = onDragExited
        v.onDropFiles = onDropFiles
        v.onClickPoint = { pt in
            let half = RadialGeometry.canvasSize(forScale: wheelScale) / 2
            let idx = RadialGeometry.segmentIndex(for: pt, center: CGPoint(x: half, y: half), count: recipes.count, scale: wheelScale)
            if let idx, recipes.indices.contains(idx) {
                let target = recipes[idx]
                Task { @MainActor in
                    guard target.isEnabled else {
                        AppState.shared.quickErrorMessage = target.disabledReason ?? "Option unavailable"
                        return
                    }
                    let urls = AppState.shared.radialPreviewURLs.isEmpty ? AppState.shared.jobs.map(\.inputURL) : AppState.shared.radialPreviewURLs
                    if urls.isEmpty {
                        AppState.shared.openFilePicker()
                    } else {
                        AppState.shared.executeRadialRecipe(target, urls: urls)
                    }
                }
            } else {
                // Clicked center hub -> pick files
                Task { @MainActor in
                    AppState.shared.openFilePicker()
                }
            }
        }
        return v
    }

    func updateNSView(_ nsView: InlineWheelNSView, context: Context) {
        nsView.onDragEntered = onDragEntered
        nsView.onDragUpdated = onDragUpdated
        nsView.onDragExited = onDragExited
        nsView.onDropFiles = onDropFiles
        nsView.onClickPoint = { pt in
            let half = RadialGeometry.canvasSize(forScale: wheelScale) / 2
            let idx = RadialGeometry.segmentIndex(for: pt, center: CGPoint(x: half, y: half), count: recipes.count, scale: wheelScale)
            if let idx, recipes.indices.contains(idx) {
                let target = recipes[idx]
                Task { @MainActor in
                    guard target.isEnabled else {
                        AppState.shared.quickErrorMessage = target.disabledReason ?? "Option unavailable"
                        return
                    }
                    let urls = AppState.shared.radialPreviewURLs.isEmpty ? AppState.shared.jobs.map(\.inputURL) : AppState.shared.radialPreviewURLs
                    if urls.isEmpty {
                        AppState.shared.openFilePicker()
                    } else {
                        AppState.shared.executeRadialRecipe(target, urls: urls)
                    }
                }
            } else {
                Task { @MainActor in
                    AppState.shared.openFilePicker()
                }
            }
        }
    }
}

final class InlineWheelNSView: NSView {
    override var isFlipped: Bool { true }
    var onDragEntered: (([URL], CGPoint) -> Void)?
    var onDragUpdated: ((CGPoint) -> Void)?
    var onDragExited: (() -> Void)?
    var onDropFiles: (([URL], CGPoint) -> Bool)?
    var onClickPoint: ((CGPoint) -> Void)?
    private var trackingArea: NSTrackingArea?

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        registerForDraggedTypes([.fileURL])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let trackingArea { removeTrackingArea(trackingArea) }
        let area = NSTrackingArea(
            rect: bounds,
            options: [.mouseMoved, .mouseEnteredAndExited, .activeInKeyWindow, .inVisibleRect],
            owner: self,
            userInfo: nil
        )
        addTrackingArea(area)
        trackingArea = area
    }

    override func mouseMoved(with event: NSEvent) {
        let pt = convert(event.locationInWindow, from: nil)
        onDragUpdated?(pt)
    }

    override func mouseExited(with event: NSEvent) {
        onDragExited?()
    }

    override func mouseUp(with event: NSEvent) {
        let pt = convert(event.locationInWindow, from: nil)
        onClickPoint?(pt)
    }

    override func draggingEntered(_ sender: NSDraggingInfo) -> NSDragOperation {
        let pt = convert(sender.draggingLocation, from: nil)
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        Task { @MainActor in onDragEntered?(urls, pt) }
        return .copy
    }

    override func draggingUpdated(_ sender: NSDraggingInfo) -> NSDragOperation {
        let pt = convert(sender.draggingLocation, from: nil)
        Task { @MainActor in onDragUpdated?(pt) }
        return .copy
    }

    override func draggingExited(_ sender: NSDraggingInfo?) {
        Task { @MainActor in onDragExited?() }
    }

    override func performDragOperation(_ sender: NSDraggingInfo) -> Bool {
        let pt = convert(sender.draggingLocation, from: nil)
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        return onDropFiles?(urls, pt) ?? false
    }
}
