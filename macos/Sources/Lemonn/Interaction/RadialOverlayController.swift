// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

final class RadialOverlayPanel: NSPanel {
    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { false }
}

final class RadialOverlayDropNSView: NSView {
    override var isFlipped: Bool { true }

    var onDragEntered: (([URL], CGPoint) -> Void)?
    var onDragUpdated: ((CGPoint) -> Void)?
    var onDragExited: (() -> Void)?
    var onDropFiles: (([URL], CGPoint) -> Bool)?
    var onKeyAction: ((NSEvent) -> Bool)?
    private var trackingArea: NSTrackingArea?

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        registerForDraggedTypes([.fileURL, NSPasteboard.PasteboardType("NSFilenamesPboardType")])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override var acceptsFirstResponder: Bool { true }

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let trackingArea { removeTrackingArea(trackingArea) }
        let area = NSTrackingArea(
            rect: bounds,
            options: [.mouseMoved, .mouseEnteredAndExited, .activeAlways, .inVisibleRect],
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

    override func keyDown(with event: NSEvent) {
        if onKeyAction?(event) == true { return }
        super.keyDown(with: event)
    }

    override func draggingEntered(_ sender: NSDraggingInfo) -> NSDragOperation {
        let pt = convert(sender.draggingLocation, from: nil)
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        Task { @MainActor in
            onDragEntered?(urls, pt)
        }
        return .copy
    }

    override func draggingUpdated(_ sender: NSDraggingInfo) -> NSDragOperation {
        let pt = convert(sender.draggingLocation, from: nil)
        Task { @MainActor in
            onDragUpdated?(pt)
        }
        return .copy
    }

    override func draggingExited(_ sender: NSDraggingInfo?) {
        Task { @MainActor in
            onDragExited?()
        }
    }

    override func performDragOperation(_ sender: NSDraggingInfo) -> Bool {
        let pt = convert(sender.draggingLocation, from: nil)
        let urls = AppState.extractFileURLs(from: sender.draggingPasteboard)
        return onDropFiles?(urls, pt) ?? false
    }
}

@MainActor
final class RadialOverlayController: NSWindowController {
    private unowned let appState: AppState
    private var wheelScale: CGFloat {
        RadialGeometry.clampedScale(CGFloat(appState.wheelScale))
    }
    private var wheelSize: CGFloat {
        RadialGeometry.canvasSize(forScale: wheelScale)
    }
    private let dropHostView: RadialOverlayDropNSView
    private var localMouseMonitor: Any?
    private var localKeyMonitor: Any?
    private var localFlagsMonitor: Any?

    init(appState: AppState) {
        self.appState = appState
        let initialSize = RadialGeometry.canvasSize(forScale: CGFloat(appState.wheelScale))
        self.dropHostView = RadialOverlayDropNSView(frame: NSRect(x: 0, y: 0, width: initialSize, height: initialSize))
        let panel = RadialOverlayPanel(
            contentRect: NSRect(x: 0, y: 0, width: initialSize, height: initialSize),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.level = .screenSaver
        panel.isFloatingPanel = true
        panel.hidesOnDeactivate = false
        panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]

        let swiftUIView = RadialWheelView(
            appState: appState,
            onSelectRecipe: { [weak appState] recipe in
                appState?.executeRadialRecipe(recipe, urls: appState?.radialPreviewURLs ?? [], showToast: true)
            },
            onCancel: { [weak appState] in
                appState?.dismissRadialWheel()
            }
        )
        let hosting = NSHostingView(rootView: swiftUIView)
        hosting.frame = dropHostView.bounds
        hosting.autoresizingMask = [.width, .height]
        dropHostView.addSubview(hosting)

        panel.contentView = dropHostView
        super.init(window: panel)

        wireCallbacks()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func wireCallbacks() {
        dropHostView.onDragEntered = { [weak self] urls, pt in
            guard let self else { return }
            if !urls.isEmpty {
                self.appState.radialPreviewURLs = urls
            }
            self.updateSelection(at: pt)
        }
        dropHostView.onDragUpdated = { [weak self] pt in
            self?.updateSelection(at: pt)
        }
        dropHostView.onDragExited = { [weak self] in
            self?.appState.radialSelectedIndex = nil
        }
        dropHostView.onDropFiles = { [weak self] urls, pt in
            guard let self else { return false }
            let targetURLs = urls.isEmpty ? self.appState.radialPreviewURLs : urls
            self.updateSelection(at: pt)
            let recipes = CapabilityResolver.resolveWheelItems(
                for: targetURLs,
                mode: self.appState.radialMode,
                page: self.appState.radialPage,
                folder: self.appState.radialFolder
            )
            guard let idx = self.appState.radialSelectedIndex,
                  recipes.indices.contains(idx),
                  recipes[idx].isEnabled else {
                self.appState.dismissRadialWheel()
                return false
            }
            let chosen = recipes[idx]
            if chosen.engineID == "page_nav" || chosen.engineID == "folder_back" {
                Task { @MainActor in
                    self.appState.executeRadialRecipe(chosen, urls: targetURLs, showToast: true)
                }
                return false
            }
            Task { @MainActor in
                self.appState.executeRadialRecipe(chosen, urls: targetURLs, showToast: true)
            }
            return true
        }
        dropHostView.onKeyAction = { [weak self] event in
            self?.handleKeyEvent(event) ?? false
        }
    }

    func showCenteredAtCursor() {
        let mouse = NSEvent.mouseLocation
        show(centeredAt: mouse)
    }

    func showCenteredOnScreen() {
        let mouse = NSEvent.mouseLocation
        let screen = (NSScreen.screens.first(where: { $0.frame.contains(mouse) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        show(centeredAt: NSPoint(x: screen.midX, y: screen.midY))
    }

    func showNearEdge(_ edge: FloatingTabEdge) {
        let mouse = NSEvent.mouseLocation
        let screen = (NSScreen.screens.first(where: { $0.frame.contains(mouse) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        let centerX: CGFloat = edge == .right
            ? screen.maxX - (wheelSize / 2) - 66
            : screen.minX + (wheelSize / 2) + 66
        show(centeredAt: NSPoint(x: centerX, y: screen.midY))
    }

    private func show(centeredAt point: NSPoint) {
        guard let window else { return }
        let screenFrame = (NSScreen.screens.first(where: { $0.frame.contains(point) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)

        var x = point.x - wheelSize / 2
        var y = point.y - wheelSize / 2
        x = max(screenFrame.minX + 8, min(screenFrame.maxX - wheelSize - 8, x))
        y = max(screenFrame.minY + 8, min(screenFrame.maxY - wheelSize - 8, y))

        window.setFrame(NSRect(x: x, y: y, width: wheelSize, height: wheelSize), display: true)
        window.orderFrontRegardless()
        window.makeFirstResponder(dropHostView)
        installMouseMoveMonitor()
    }

    func applyCurrentWheelScale() {
        guard let window else { return }
        let newSize = wheelSize
        let oldFrame = window.frame
        let center = NSPoint(x: oldFrame.midX, y: oldFrame.midY)
        let screenFrame = (NSScreen.screens.first(where: { $0.frame.contains(center) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        var x = center.x - newSize / 2
        var y = center.y - newSize / 2
        x = max(screenFrame.minX + 8, min(screenFrame.maxX - newSize - 8, x))
        y = max(screenFrame.minY + 8, min(screenFrame.maxY - newSize - 8, y))
        window.setFrame(NSRect(x: x, y: y, width: newSize, height: newSize), display: true)
        dropHostView.needsLayout = true
    }

    func hide() {
        removeMouseMoveMonitor()
        window?.orderOut(nil)
    }

    private func updateSelection(at flippedPoint: CGPoint) {
        let recipes = CapabilityResolver.resolveWheelItems(
            for: appState.radialPreviewURLs,
            mode: appState.radialMode,
            page: appState.radialPage,
            folder: appState.radialFolder
        )
        let size = wheelSize
        let center = CGPoint(x: size / 2, y: size / 2)
        let newIdx = RadialGeometry.segmentIndex(
            for: flippedPoint,
            center: center,
            count: recipes.count,
            scale: wheelScale
        )
        if newIdx != appState.radialSelectedIndex {
            appState.radialSelectedIndex = newIdx
        }
    }

    private func handleKeyEvent(_ event: NSEvent) -> Bool {
        let recipes = CapabilityResolver.resolveWheelItems(
            for: appState.radialPreviewURLs,
            mode: appState.radialMode,
            page: appState.radialPage,
            folder: appState.radialFolder
        )
        guard !recipes.isEmpty else { return false }

        switch event.keyCode {
        case 53: // Escape
            if appState.radialFolder != nil {
                appState.radialFolder = nil
                appState.radialPage = 0
                appState.radialSelectedIndex = nil
            } else {
                appState.dismissRadialWheel()
            }
            return true
        case 51: // Backspace/Delete -> back to main category circle
            if appState.radialFolder != nil {
                appState.radialFolder = nil
                appState.radialPage = 0
                appState.radialSelectedIndex = nil
                return true
            }
            return false
        case 18: // "1" -> Convert
            appState.radialMode = .convert
            appState.radialFolder = nil
            appState.radialPage = 0
            appState.radialSelectedIndex = nil
            return true
        case 19: // "2" -> Tools
            appState.radialMode = .tools
            appState.radialFolder = nil
            appState.radialPage = 0
            appState.radialSelectedIndex = nil
            return true
        case 20: // "3" -> Actions
            appState.radialMode = .actions
            appState.radialFolder = nil
            appState.radialPage = 0
            appState.radialSelectedIndex = nil
            return true
        case 48: // Tab -> Cycle mode
            let all = RadialMode.allCases
            if let pos = all.firstIndex(of: appState.radialMode) {
                appState.radialMode = all[(pos + 1) % all.count]
                appState.radialFolder = nil
                appState.radialPage = 0
                appState.radialSelectedIndex = nil
            }
            return true
        case 46, 49: // "M" or Space -> Next page when paginated
            appState.radialPage += 1
            appState.radialSelectedIndex = nil
            return true
        case 123, 126: // Left / Up
            let cur = appState.radialSelectedIndex ?? 0
            appState.radialSelectedIndex = (cur - 1 + recipes.count) % recipes.count
            return true
        case 124, 125: // Right / Down
            let cur = appState.radialSelectedIndex ?? -1
            appState.radialSelectedIndex = (cur + 1) % recipes.count
            return true
        case 36, 76: // Return / Enter
            if let idx = appState.radialSelectedIndex, recipes.indices.contains(idx), recipes[idx].isEnabled {
                appState.executeRadialRecipe(recipes[idx], urls: appState.radialPreviewURLs, showToast: true)
            }
            return true
        default:
            return false
        }
    }

    private func installMouseMoveMonitor() {
        if localMouseMonitor == nil {
            localMouseMonitor = NSEvent.addGlobalMonitorForEvents(matching: [.mouseMoved, .leftMouseDragged]) { [weak self] _ in
                Task { @MainActor in
                    guard let self, let win = self.window, win.isVisible else { return }
                    let screenLoc = NSEvent.mouseLocation
                    let winLoc = win.convertPoint(fromScreen: screenLoc)
                    let flipped = CGPoint(x: winLoc.x, y: self.wheelSize - winLoc.y)
                    self.updateSelection(at: flipped)
                }
            }
        }
        if localKeyMonitor == nil {
            localKeyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { [weak self] event in
                guard let self, let win = self.window, win.isVisible else { return event }
                return self.handleKeyEvent(event) ? nil : event
            }
        }
        if localFlagsMonitor == nil {
            localFlagsMonitor = NSEvent.addLocalMonitorForEvents(matching: .flagsChanged) { [weak self] event in
                guard let self, let win = self.window, win.isVisible else { return event }
                self.appState.applyModifierSectionSwitch(event.modifierFlags)
                return event
            }
        }
    }

    private func removeMouseMoveMonitor() {
        if let localMouseMonitor {
            NSEvent.removeMonitor(localMouseMonitor)
            self.localMouseMonitor = nil
        }
        if let localKeyMonitor {
            NSEvent.removeMonitor(localKeyMonitor)
            self.localKeyMonitor = nil
        }
        if let localFlagsMonitor {
            NSEvent.removeMonitor(localFlagsMonitor)
            self.localFlagsMonitor = nil
        }
    }
}

@MainActor
final class ResultToastWindowController: NSWindowController {
    private unowned let appState: AppState

    init(appState: AppState) {
        self.appState = appState
        let panel = RadialOverlayPanel(
            contentRect: NSRect(x: 0, y: 0, width: 290, height: 140),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.level = .floating
        panel.isFloatingPanel = true
        panel.hidesOnDeactivate = false
        panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]

        let view = CircleResultToastView(appState: appState) { [weak appState] in
            appState?.dismissResultToast()
        }
        panel.contentView = NSHostingView(rootView: view)
        super.init(window: panel)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func show(near anchor: NSPoint) {
        guard let window else { return }
        let screen = (NSScreen.screens.first(where: { $0.frame.contains(anchor) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        let w: CGFloat = 290
        let h: CGFloat = appState.isConverting ? 58 : (appState.quickErrorMessage != nil ? 110 : 146)
        let x = max(screen.minX + 12, min(screen.maxX - w - 12, anchor.x - w / 2))
        let y = max(screen.minY + 12, min(screen.maxY - h - 12, anchor.y - h / 2))
        window.setFrame(NSRect(x: x, y: y, width: w, height: h), display: true)
        window.orderFrontRegardless()
    }

    func hide() {
        window?.orderOut(nil)
    }
}
