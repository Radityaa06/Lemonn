// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI
import UniformTypeIdentifiers

final class FloatingShelfPanel: NSPanel {
    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { false }
}

/// Sleek minimal Lemonn Edge Tab — hovering a drag or clicking opens the Circle directly!
final class FloatingShelfWindowController: NSWindowController {
    private unowned let appState: AppState

    init(appState: AppState) {
        self.appState = appState
        let panel = FloatingShelfPanel(
            contentRect: NSRect(x: 0, y: 0, width: 54, height: 108),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = true
        panel.level = .floating
        panel.isFloatingPanel = true
        panel.hidesOnDeactivate = false
        panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
        panel.isMovableByWindowBackground = false

        let view = FloatingEdgeTabView(appState: appState)
        panel.contentView = NSHostingView(rootView: view)
        super.init(window: panel)
        repositionWindow()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func repositionWindow() {
        let mouse = NSEvent.mouseLocation
        guard let window,
              let screen = NSScreen.screens.first(where: { $0.frame.contains(mouse) }) ?? NSScreen.main ?? NSScreen.screens.first else {
            return
        }
        let visible = screen.visibleFrame
        let dragging = appState.isGlobalDragActive

        let width: CGFloat = dragging ? 62 : 48
        let height: CGFloat = dragging ? 122 : 104

        let x: CGFloat = appState.floatingTabEdge == .right
            ? visible.maxX - width - 4
            : visible.minX + 4
        let y = visible.midY - (height / 2)
        window.setFrame(NSRect(x: x, y: y, width: width, height: height), display: true, animate: false)
    }
}

struct VisualEffectBlur: NSViewRepresentable {
    var material: NSVisualEffectView.Material = .hudWindow
    var blendingMode: NSVisualEffectView.BlendingMode = .behindWindow

    func makeNSView(context: Context) -> NSVisualEffectView {
        let view = NSVisualEffectView()
        view.material = material
        view.blendingMode = blendingMode
        view.state = .active
        return view
    }

    func updateNSView(_ nsView: NSVisualEffectView, context: Context) {
        nsView.material = material
        nsView.blendingMode = blendingMode
    }
}

struct EdgeTabDragHoverCatcher: NSViewRepresentable {
    let onDragEnter: ([URL]) -> Void
    let onDropFiles: ([URL]) -> Void
    let onClick: () -> Void

    func makeNSView(context: Context) -> EdgeTabDragCatcherNSView {
        let v = EdgeTabDragCatcherNSView()
        v.onDragEnter = onDragEnter
        v.onDropFiles = onDropFiles
        v.onClick = onClick
        return v
    }

    func updateNSView(_ nsView: EdgeTabDragCatcherNSView, context: Context) {
        nsView.onDragEnter = onDragEnter
        nsView.onDropFiles = onDropFiles
        nsView.onClick = onClick
    }
}

final class EdgeTabDragCatcherNSView: NSView {
    var onDragEnter: (([URL]) -> Void)?
    var onDropFiles: (([URL]) -> Void)?
    var onClick: (() -> Void)?

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        registerForDraggedTypes([.fileURL, NSPasteboard.PasteboardType("NSFilenamesPboardType")])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func mouseUp(with event: NSEvent) {
        onClick?()
    }

    override func draggingEntered(_ sender: NSDraggingInfo) -> NSDragOperation {
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        Task { @MainActor in
            onDragEnter?(urls)
        }
        return .copy
    }

    override func performDragOperation(_ sender: NSDraggingInfo) -> Bool {
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        guard !urls.isEmpty else { return false }
        Task { @MainActor in
            onDropFiles?(urls)
        }
        return true
    }
}

struct FloatingEdgeTabView: View {
    @ObservedObject var appState: AppState

    var body: some View {
        ZStack {
            VisualEffectBlur(material: .hudWindow, blendingMode: .behindWindow)
                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .fill(Color.black.opacity(appState.isGlobalDragActive ? 0.55 : 0.36))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .strokeBorder(
                            appState.isGlobalDragActive ? Color.lemonAccent : Color.white.opacity(0.22),
                            lineWidth: appState.isGlobalDragActive ? 2.2 : 1
                        )
                )

            VStack(spacing: 7) {
                Image(systemName: appState.isConverting ? "gearshape.2.fill" : "circle.grid.cross.fill")
                    .font(.system(size: appState.isGlobalDragActive ? 24 : 20, weight: .semibold))
                    .foregroundStyle(Color.lemonAccent)

                Text(appState.isGlobalDragActive ? "Drop" : "Lemonn")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(.white)
                    .lineLimit(1)

                Image(systemName: appState.floatingTabEdge == .right ? "chevron.left" : "chevron.right")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(.white.opacity(0.65))
            }
            .padding(.vertical, 10)
            .padding(.horizontal, 4)

            EdgeTabDragHoverCatcher(
                onDragEnter: { urls in
                    appState.showRadialWheelNearEdge(mode: appState.radialMode, urls: urls)
                },
                onDropFiles: { urls in
                    appState.addFiles(urls)
                    appState.showRadialWheelNearEdge(mode: .convert, urls: urls)
                },
                onClick: {
                    if appState.isRadialWheelVisible {
                        appState.dismissRadialWheel()
                    } else {
                        appState.showRadialWheelNearEdge(mode: .convert, urls: appState.radialPreviewURLs)
                    }
                }
            )
        }
        .animation(.easeInOut(duration: 0.16), value: appState.isGlobalDragActive)
        .help("Drag files here or click to open the Lemonn Circle")
    }
}

/// Kept for DropZoneView compatibility inside Batch & Editors window.
struct FanFormatDropTile: View {
    let target: QuickDropTarget
    let isHovered: Bool
    let hasQueuedInput: Bool
    let onHoverChanged: (Bool) -> Void
    let onDropURLs: ([URL]) -> Void
    let onClickConvert: () -> Void

    var body: some View {
        Button {
            onClickConvert()
        } label: {
            HStack(spacing: 8) {
                Image(systemName: target.systemImage)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(isHovered ? Color.black : Color.lemonAccent)
                    .frame(width: 22)

                VStack(alignment: .leading, spacing: 1) {
                    Text(target.title)
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundStyle(isHovered ? Color.black : .primary)
                        .lineLimit(1)
                    Text(target.subtitle)
                        .font(.system(size: 10))
                        .foregroundStyle(isHovered ? Color.black.opacity(0.75) : .secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(isHovered ? Color.lemonAccent : Color.secondary.opacity(0.12))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(
                        isHovered ? Color.white.opacity(0.7) : Color.secondary.opacity(0.2),
                        lineWidth: isHovered ? 1.5 : 1
                    )
            )
            .scaleEffect(isHovered ? 1.04 : 1.0)
            .animation(.easeOut(duration: 0.12), value: isHovered)
        }
        .buttonStyle(.plain)
        .onDrop(of: [.fileURL], isTargeted: Binding(
            get: { isHovered },
            set: { onHoverChanged($0) }
        )) { providers in
            let urlProviders = providers.filter { $0.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) }
            guard !urlProviders.isEmpty else { return false }
            let group = DispatchGroup()
            let lock = NSLock()
            var collected: [URL] = []
            for provider in urlProviders {
                group.enter()
                provider.loadItem(forTypeIdentifier: UTType.fileURL.identifier, options: nil) { item, _ in
                    defer { group.leave() }
                    if let data = item as? Data, let url = URL(dataRepresentation: data, relativeTo: nil) {
                        lock.lock(); collected.append(url); lock.unlock()
                    } else if let url = item as? URL {
                        lock.lock(); collected.append(url); lock.unlock()
                    }
                }
            }
            group.notify(queue: .main) {
                lock.lock(); let finalURLs = collected; lock.unlock()
                if !finalURLs.isEmpty {
                    Task { @MainActor in onDropURLs(finalURLs) }
                }
            }
            return true
        }
    }
}
