// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import Combine
import Foundation
import ServiceManagement
import SwiftUI

enum WorkspaceTab: String, CaseIterable, Identifiable {
    case quickWheel = "Circle"
    case studio = "Batch & Editors"

    var id: String { rawValue }
}

enum FloatingTabEdge: String, CaseIterable, Identifiable, Codable {
    case right = "Right Edge"
    case left = "Left Edge"

    var id: String { rawValue }
}

enum DragModifierChoice: String, CaseIterable, Identifiable, Codable {
    case shift = "⇧ Shift"
    case command = "⌘ Command"
    case control = "⌃ Control"
    case option = "⌥ Option"

    var id: String { rawValue }

    var eventFlag: NSEvent.ModifierFlags {
        switch self {
        case .shift: return .shift
        case .command: return .command
        case .control: return .control
        case .option: return .option
        }
    }

    var shortSymbol: String {
        switch self {
        case .shift: return "⇧"
        case .command: return "⌘"
        case .control: return "⌃"
        case .option: return "⌥"
        }
    }
}

@MainActor
final class AppState: ObservableObject {
    static let shared = AppState()

    @Published var jobs: [ConversionJob] = []
    @Published var selectedJobID: UUID?
    @Published var selectedMode: ToolMode = .convert
    @Published var options = ConversionOptions() {
        didSet { savePreferencesIfReady() }
    }
    @Published var isConverting = false
    @Published var inspectedMetadata: [MetadataEntry] = []
    @Published var isInspectingMetadata = false
    @Published var optionalTools: [OptionalToolStatus] = []

    // Sidebar removed by default; only appears if user explicitly uses Actions -> Float
    @Published var floatingShelfVisible = false
    @Published var floatingTabEdge: FloatingTabEdge = .right
    @Published var popFanOnAnyDrag = false
    @Published var isGlobalDragActive = false
    @Published var isFanExpanded = false
    @Published var draggedPreviewURLs: [URL] = []
    @Published var hoveredTargetID: String?
    @Published var recentQuickOutputs: [URL] = []
    @Published var quickStatusMessage: String?
    @Published var quickErrorMessage: String?
    @Published var statusBanner: String?
    @Published var isMainDropTargeted = false
    @Published var isShelfDropTargeted = false
    @Published var autoConvertOnShelfDrop = true
    @Published var metadataSearchText = ""
    @Published var copiedBrewCommand = false

    // Circle drag controls: Shift + Command (Convert), Shift + Option (Tools), Shift + Control (Actions)
    @Published var enableModifierDragWheel = true {
        didSet { savePreferencesIfReady() }
    }
    @Published var convertModifier: DragModifierChoice = .command {
        didSet { savePreferencesIfReady() }
    }
    @Published var toolsModifier: DragModifierChoice = .option {
        didSet { savePreferencesIfReady() }
    }
    @Published var actionsModifier: DragModifierChoice = .control {
        didSet { savePreferencesIfReady() }
    }
    @Published var wheelScale: Double = Double(RadialGeometry.defaultWheelScale) {
        didSet {
            let clamped = Double(RadialGeometry.clampedScale(CGFloat(wheelScale)))
            if wheelScale != clamped {
                wheelScale = clamped
                return
            }
            savePreferencesIfReady()
            radialController?.applyCurrentWheelScale()
        }
    }
    @Published var globalHotkeyPreset: GlobalHotkeyPreset = .controlSpace
    @Published var launchAtLogin: Bool = false
    @Published var hasCompletedOnboarding: Bool = false
    @Published var onboardingStep: OnboardingStep = .intro
    @Published var isOnboardingVisible: Bool = false
    @Published var lastCircleAnchorPoint: NSPoint?

    @Published var activeWorkspaceTab: WorkspaceTab = .quickWheel
    @Published var isRadialWheelVisible = false
    @Published var radialMode: RadialMode = .convert
    @Published var radialPage: Int = 0
    @Published var radialFolder: FileCategory? = nil
    @Published var radialPreviewURLs: [URL] = []
    @Published var radialSelectedIndex: Int?
    @Published var inlineWheelSelectedIndex: Int?
    @Published var jobHistory: [JobHistoryEntry] = []

    var openMainWindowAction: (() -> Void)?
    var openStudioWindowAction: (() -> Void)?

    private var shelfController: FloatingShelfWindowController?
    private var radialController: RadialOverlayController?
    private var resultToastController: ResultToastWindowController?
    private var onboardingController: OnboardingWindowController?
    private var globalDragMonitor: Any?
    private var globalFlagsMonitor: Any?
    private var globalMouseUpMonitor: Any?
    private var globalKeyMonitor: Any?
    private var lastDragChangeCount: Int = -1
    private var lastCheckedDragHasFiles: Bool = false
    private var lastCheckedDragURLs: [URL] = []
    private var wasShiftControlDown: Bool = false

    private let hotkeyDefaultsKey = "lemonn.globalHotkeyPreset"
    private let optionsDefaultsKey = "lemonn.conversionOptions"
    private let prefsDefaultsKey = "lemonn.dragPrefs"
    static let onboardingDefaultsKey = "lemonn.hasCompletedOnboarding"
    private var didFinishInit = false

    private struct PersistedDragPrefs: Codable {
        var enableModifierDragWheel: Bool
        var convertModifier: DragModifierChoice
        var toolsModifier: DragModifierChoice
        var actionsModifier: DragModifierChoice
        var wheelScale: Double?
    }

    init() {
        refreshOptionalTools()
        jobHistory = JobHistoryStore.shared.load()
        if let saved = UserDefaults.standard.string(forKey: hotkeyDefaultsKey),
           let preset = GlobalHotkeyPreset(rawValue: saved) {
            globalHotkeyPreset = preset
        }
        if let data = UserDefaults.standard.data(forKey: optionsDefaultsKey),
           let decoded = try? JSONDecoder().decode(ConversionOptions.self, from: data) {
            options = decoded
        }
        if let data = UserDefaults.standard.data(forKey: prefsDefaultsKey),
           let prefs = try? JSONDecoder().decode(PersistedDragPrefs.self, from: data) {
            enableModifierDragWheel = prefs.enableModifierDragWheel
            convertModifier = prefs.convertModifier
            toolsModifier = prefs.toolsModifier
            actionsModifier = prefs.actionsModifier
            if let savedScale = prefs.wheelScale {
                wheelScale = Double(RadialGeometry.clampedScale(CGFloat(savedScale)))
            }
        }
        launchAtLogin = (SMAppService.mainApp.status == .enabled)
        hasCompletedOnboarding = Self.loadOnboardingCompleted(from: .standard)
        didFinishInit = true
    }

    static func loadOnboardingCompleted(from defaults: UserDefaults) -> Bool {
        defaults.bool(forKey: onboardingDefaultsKey)
    }

    static func saveOnboardingCompleted(_ completed: Bool, to defaults: UserDefaults) {
        defaults.set(completed, forKey: onboardingDefaultsKey)
    }

    func showOnboarding(startingAt step: OnboardingStep = .intro) {
        onboardingStep = step
        isOnboardingVisible = true
        if onboardingController == nil {
            onboardingController = OnboardingWindowController(appState: self)
        }
        onboardingController?.showCentered()
    }

    func completeOnboarding(openCircle: Bool = true) {
        hasCompletedOnboarding = true
        Self.saveOnboardingCompleted(true, to: .standard)
        isOnboardingVisible = false
        onboardingController?.closePanel()
        if openCircle {
            showRadialWheelCenteredOnScreen(mode: .convert)
        }
    }

    private func savePreferencesIfReady() {
        guard didFinishInit else { return }
        if let data = try? JSONEncoder().encode(options) {
            UserDefaults.standard.set(data, forKey: optionsDefaultsKey)
        }
        let prefs = PersistedDragPrefs(
            enableModifierDragWheel: enableModifierDragWheel,
            convertModifier: convertModifier,
            toolsModifier: toolsModifier,
            actionsModifier: actionsModifier,
            wheelScale: wheelScale
        )
        if let data = try? JSONEncoder().encode(prefs) {
            UserDefaults.standard.set(data, forKey: prefsDefaultsKey)
        }
    }

    func runCustomAction(
        urls: [URL],
        label: String,
        operation: @escaping @Sendable (URL, URL) async throws -> URL
    ) {
        guard !urls.isEmpty, !isConverting else { return }
        isConverting = true
        quickErrorMessage = nil
        quickStatusMessage = "\(label) (\(urls.count))..."
        showResultToast()

        Task {
            var outputs: [URL] = []
            var firstErr: String?
            for url in urls {
                let outDir = ExternalTools.resolveOutputDirectory(for: url, options: options)
                do {
                    let out = try await operation(url, outDir)
                    try await OutputVerifier.verify(url: out)
                    outputs.append(out)
                } catch {
                    if firstErr == nil { firstErr = error.localizedDescription }
                }
            }
            isConverting = false
            if !outputs.isEmpty {
                recentQuickOutputs = outputs
                quickStatusMessage = "Ready: \(outputs[0].lastPathComponent)"
                statusBanner = quickStatusMessage
                NSSound(named: "Glass")?.play()
                jobHistory = JobHistoryStore.shared.append(JobHistoryEntry(
                    id: UUID(), timestamp: Date(), operation: label,
                    fileExtension: urls[0].pathExtension.lowercased(),
                    itemCount: outputs.count, originalBytes: 0, outputBytes: 0, succeeded: true
                ))
                showResultToast()
                if options.revealInFinderOnFinish {
                    NSWorkspace.shared.activateFileViewerSelecting(outputs)
                }
            } else {
                let err = firstErr ?? "\(label) failed"
                quickErrorMessage = err
                quickStatusMessage = err
                statusBanner = err
                showResultToast()
                NSSound.beep()
            }
        }
    }

    func runBatchCustomAction(
        urls: [URL],
        label: String,
        operation: @escaping @Sendable ([URL], URL) async throws -> URL
    ) {
        guard !urls.isEmpty, !isConverting else { return }
        isConverting = true
        quickErrorMessage = nil
        quickStatusMessage = "\(label) (\(urls.count) items)..."
        showResultToast()

        Task {
            let outDir = ExternalTools.resolveOutputDirectory(for: urls[0], options: options)
            do {
                let out = try await operation(urls, outDir)
                try await OutputVerifier.verify(url: out)
                isConverting = false
                recentQuickOutputs = [out]
                quickStatusMessage = "Ready: \(out.lastPathComponent)"
                statusBanner = quickStatusMessage
                NSSound(named: "Glass")?.play()
                jobHistory = JobHistoryStore.shared.append(JobHistoryEntry(
                    id: UUID(), timestamp: Date(), operation: label,
                    fileExtension: urls[0].pathExtension.lowercased(),
                    itemCount: urls.count, originalBytes: 0, outputBytes: 0, succeeded: true
                ))
                showResultToast()
                if options.revealInFinderOnFinish {
                    NSWorkspace.shared.activateFileViewerSelecting([out])
                }
            } catch {
                isConverting = false
                let err = error.localizedDescription
                quickErrorMessage = err
                quickStatusMessage = err
                statusBanner = err
                showResultToast()
                NSSound.beep()
            }
        }
    }

    func setGlobalHotkey(_ preset: GlobalHotkeyPreset) {
        globalHotkeyPreset = preset
        UserDefaults.standard.set(preset.rawValue, forKey: hotkeyDefaultsKey)
        registerInstantHotkey()
    }

    func registerInstantHotkey() {
        GlobalHotkeyManager.shared.register(preset: globalHotkeyPreset) { [weak self] in
            Task { @MainActor in
                self?.toggleRadialWheelFromHotkey()
            }
        }
    }

    func toggleRadialWheelFromHotkey() {
        if isRadialWheelVisible {
            dismissRadialWheel()
        } else {
            // Check Finder drag/selection or just open Circle right at cursor!
            let dragPB = NSPasteboard(name: .drag)
            let dragURLs = Self.extractFileURLs(from: dragPB)
            showRadialWheel(mode: radialMode, urls: dragURLs.isEmpty ? radialPreviewURLs : dragURLs)
        }
    }

    func setLaunchAtLogin(_ enabled: Bool) {
        do {
            if enabled {
                try SMAppService.mainApp.register()
            } else {
                try SMAppService.mainApp.unregister()
            }
            launchAtLogin = (SMAppService.mainApp.status == .enabled)
        } catch {
            launchAtLogin = (SMAppService.mainApp.status == .enabled)
        }
    }

    func refreshOptionalTools() {
        ExternalTools.shared.refreshCache()
        optionalTools = ExternalTools.shared.allOptionalToolStatuses()
    }

    func showMainWindow() {
        NSApp.activate(ignoringOtherApps: true)
        if let existing = NSApp.windows.first(where: {
            !($0 is NSPanel) && $0.canBecomeMain && $0.title == "Lemonn"
        }) {
            existing.makeKeyAndOrderFront(nil)
        } else {
            openMainWindowAction?()
        }
    }

    func showStudioWindow() {
        NSApp.activate(ignoringOtherApps: true)
        if let existing = NSApp.windows.first(where: {
            !($0 is NSPanel) && $0.canBecomeMain && $0.title == "Lemonn Batch & Editors"
        }) {
            existing.makeKeyAndOrderFront(nil)
        } else {
            openStudioWindowAction?()
        }
    }

    func addFiles(_ urls: [URL], autoConvertFromShelf: Bool = false) {
        guard !urls.isEmpty else { return }
        var addedIDs: [UUID] = []
        for url in urls {
            if jobs.contains(where: { $0.inputURL == url && !$0.status.isCompleted }) {
                continue
            }
            let job = ConversionJob(inputURL: url)
            jobs.append(job)
            addedIDs.append(job.id)
        }

        radialPreviewURLs = urls
        draggedPreviewURLs = urls
        quickErrorMessage = nil

        if let firstNewID = addedIDs.first {
            selectedJobID = firstNewID
            if let firstJob = jobs.first(where: { $0.id == firstNewID }) {
                autoSelectRelevantMode(for: firstJob.category)
                Task {
                    await inspectMetadata(for: firstJob.inputURL)
                }
            }
        }

        if autoConvertFromShelf && !addedIDs.isEmpty {
            Task {
                await runConversion()
            }
        }
    }

    private func autoSelectRelevantMode(for category: FileCategory) {
        guard selectedMode == .convert else { return }
        if category == .archive {
            options.archiveAction = .extract
        }
    }

    func openFilePicker() {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = true
        panel.canChooseFiles = true
        panel.canChooseDirectories = true
        panel.prompt = "Add Files"
        NSApp.activate(ignoringOtherApps: true)
        if panel.runModal() == .OK, !panel.urls.isEmpty {
            addFiles(panel.urls)
        }
    }

    func chooseCustomOutputFolder() {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = false
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.canCreateDirectories = true
        panel.prompt = "Select Output Folder"
        if panel.runModal() == .OK, let url = panel.url {
            options.customOutputFolderPath = url.path
            options.outputDestination = .custom
        }
    }

    func removeJob(id: UUID) {
        jobs.removeAll { $0.id == id }
        if selectedJobID == id {
            selectedJobID = jobs.first?.id
        }
        radialPreviewURLs = jobs.filter { !$0.status.isCompleted }.map(\.inputURL)
    }

    func clearAllJobs() {
        jobs.removeAll()
        selectedJobID = nil
        inspectedMetadata = []
        radialPreviewURLs = []
        draggedPreviewURLs = []
        recentQuickOutputs = []
        quickStatusMessage = nil
        quickErrorMessage = nil
        statusBanner = nil
    }

    func clearCompletedJobs() {
        jobs.removeAll { $0.status.isCompleted }
        if let sel = selectedJobID, !jobs.contains(where: { $0.id == sel }) {
            selectedJobID = jobs.first?.id
        }
    }

    func inspectMetadata(for url: URL) async {
        isInspectingMetadata = true
        let entries = await MetadataEngine.inspect(url: url)
        inspectedMetadata = entries
        isInspectingMetadata = false
    }

    func runConversion() async {
        let pendingJobs = jobs.filter { !$0.status.isCompleted }
        let targetJobs = pendingJobs.isEmpty ? jobs : pendingJobs
        guard !targetJobs.isEmpty, !isConverting else { return }

        isConverting = true
        statusBanner = nil
        quickErrorMessage = nil

        await ConversionCoordinator.processBatch(
            jobs: targetJobs,
            toolMode: selectedMode,
            options: options
        ) { [weak self] id, status, outputURLs, note in
            guard let self else { return }
            guard let idx = self.jobs.firstIndex(where: { $0.id == id }) else { return }
            self.jobs[idx].status = status
            self.jobs[idx].outputURLs = outputURLs
            self.jobs[idx].note = note
            let totalOutSize: Int64 = outputURLs.reduce(0) { sum, url in
                let attrs = try? FileManager.default.attributesOfItem(atPath: url.path)
                return sum + ((attrs?[.size] as? Int64) ?? 0)
            }
            self.jobs[idx].outputSize = totalOutSize
        }

        isConverting = false

        let completed = jobs.filter { $0.status.isCompleted }
        let failed = jobs.filter {
            if case .failed = $0.status { return true }
            return false
        }
        if failed.isEmpty && !completed.isEmpty {
            statusBanner = "Finished \(completed.count) file(s) locally at zero cost."
            let allOutputs = completed.flatMap(\.outputURLs)
            if !allOutputs.isEmpty {
                recentQuickOutputs = allOutputs
            }
            let totalIn = completed.reduce(0) { $0 + $1.originalSize }
            let totalOut = completed.reduce(0) { $0 + $1.outputSize }
            let ext = completed.first?.inputURL.pathExtension.lowercased() ?? "file"
            jobHistory = JobHistoryStore.shared.append(JobHistoryEntry(
                id: UUID(),
                timestamp: Date(),
                operation: selectedMode.rawValue,
                fileExtension: ext,
                itemCount: completed.count,
                originalBytes: totalIn,
                outputBytes: totalOut,
                succeeded: true
            ))
            if options.revealInFinderOnFinish, let firstOut = completed.last?.outputURLs.first {
                NSWorkspace.shared.activateFileViewerSelecting([firstOut])
            }
        } else if !failed.isEmpty {
            if case .failed(let firstErr) = failed[0].status {
                statusBanner = "Failed: \(firstErr)"
                quickErrorMessage = firstErr
            } else {
                statusBanner = "Completed \(completed.count), \(failed.count) failed."
            }
        }
    }

    /// Starts global Finder drag + modifier monitoring and instant hotkey WITHOUT showing any sidebar tab!
    func startDragMonitor() {
        installGlobalDragMonitor()
        registerInstantHotkey()
    }

    func toggleFloatingShelf() {
        if shelfController == nil {
            shelfController = FloatingShelfWindowController(appState: self)
        }
        if floatingShelfVisible {
            shelfController?.close()
            floatingShelfVisible = false
        } else {
            floatingShelfVisible = true
            shelfController?.showWindow(nil)
            shelfController?.repositionWindow()
        }
    }

    func setFloatingTabEdge(_ edge: FloatingTabEdge) {
        floatingTabEdge = edge
        shelfController?.repositionWindow()
    }

    func quickConvertDroppedFiles(
        _ urls: [URL],
        target: QuickDropTarget,
        showToast: Bool = false
    ) {
        guard !urls.isEmpty, !isConverting else { return }
        isConverting = true
        isGlobalDragActive = false
        hoveredTargetID = nil
        quickErrorMessage = nil
        quickStatusMessage = "Converting \(urls.count) file(s) → \(target.title)..."
        if showToast {
            showResultToast()
        }

        Task {
            let result = await ConversionCoordinator.quickConvert(
                urls: urls,
                target: target,
                baseOptions: options
            )

            for job in result.jobs {
                if let idx = jobs.firstIndex(where: { $0.inputURL == job.inputURL && !$0.status.isCompleted }) {
                    jobs[idx] = job
                } else {
                    jobs.append(job)
                }
            }
            if let firstJob = result.jobs.first {
                selectedJobID = firstJob.id
            }

            isConverting = false
            if result.errors.isEmpty && !result.outputs.isEmpty {
                recentQuickOutputs = result.outputs
                quickStatusMessage = "Ready: \(result.outputs.first?.lastPathComponent ?? "Converted")"
                statusBanner = quickStatusMessage
                NSSound(named: "Glass")?.play()
                let totalIn = result.jobs.reduce(0) { $0 + $1.originalSize }
                let totalOut = result.jobs.reduce(0) { $0 + $1.outputSize }
                let ext = urls.first?.pathExtension.lowercased() ?? "file"
                jobHistory = JobHistoryStore.shared.append(JobHistoryEntry(
                    id: UUID(),
                    timestamp: Date(),
                    operation: target.title,
                    fileExtension: ext,
                    itemCount: urls.count,
                    originalBytes: totalIn,
                    outputBytes: totalOut,
                    succeeded: true
                ))
                if showToast {
                    showResultToast()
                }
                if options.revealInFinderOnFinish {
                    NSWorkspace.shared.activateFileViewerSelecting(result.outputs)
                }
            } else {
                let errMsg = result.errors.first ?? "Conversion failed"
                quickErrorMessage = errMsg
                quickStatusMessage = errMsg
                statusBanner = errMsg
                if showToast {
                    showResultToast()
                }
                NSSound.beep()
            }
        }
    }

    func addFilesToFloatShelf(_ urls: [URL]) {
        addFiles(urls)
        // Only show floating card temporarily when explicitly invoked via Actions -> Float
        if shelfController == nil {
            shelfController = FloatingShelfWindowController(appState: self)
        }
        floatingShelfVisible = true
        shelfController?.showWindow(nil)
        shelfController?.repositionWindow()
    }

    func pickFilesAndQuickConvert(target: QuickDropTarget, showToast: Bool = true) {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = true
        panel.canChooseFiles = true
        panel.canChooseDirectories = true
        panel.prompt = "Convert → \(target.title)"
        NSApp.activate(ignoringOtherApps: true)
        if panel.runModal() == .OK, !panel.urls.isEmpty {
            addFiles(panel.urls)
            quickConvertDroppedFiles(panel.urls, target: target, showToast: showToast)
        }
    }

    func showRadialWheel(mode: RadialMode, urls: [URL]) {
        dismissResultToast()
        if radialController == nil {
            radialController = RadialOverlayController(appState: self)
        }
        radialMode = mode
        radialPage = 0
        radialFolder = nil
        if !urls.isEmpty {
            radialPreviewURLs = urls
        }
        lastCircleAnchorPoint = NSEvent.mouseLocation
        radialSelectedIndex = nil
        isRadialWheelVisible = true
        radialController?.showCenteredAtCursor()
    }

    func showRadialWheelNearEdge(mode: RadialMode, urls: [URL]) {
        showRadialWheel(mode: mode, urls: urls)
    }

    func showRadialWheelCenteredOnScreen(mode: RadialMode = .convert, urls: [URL] = []) {
        dismissResultToast()
        if radialController == nil {
            radialController = RadialOverlayController(appState: self)
        }
        radialMode = mode
        radialPage = 0
        radialFolder = nil
        radialPreviewURLs = urls
        let mouse = NSEvent.mouseLocation
        let screen = (NSScreen.screens.first(where: { $0.frame.contains(mouse) }) ?? NSScreen.main)?.visibleFrame
            ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        lastCircleAnchorPoint = NSPoint(x: screen.midX, y: screen.midY)
        radialSelectedIndex = nil
        isRadialWheelVisible = true
        radialController?.showCenteredOnScreen()
    }

    func showResultToast() {
        if resultToastController == nil {
            resultToastController = ResultToastWindowController(appState: self)
        }
        resultToastController?.show(near: lastCircleAnchorPoint ?? NSEvent.mouseLocation)
    }

    func dismissResultToast() {
        resultToastController?.hide()
    }

    func dismissRadialWheel() {
        isRadialWheelVisible = false
        radialSelectedIndex = nil
        radialController?.hide()
    }

    func executeRadialRecipe(_ recipe: ConversionRecipe, urls: [URL], showToast: Bool = true) {
        if recipe.engineID == "page_nav" {
            let nextIdx = Int(recipe.id.replacingOccurrences(of: "nav_page_", with: "")) ?? (radialPage + 1)
            radialPage = nextIdx
            radialSelectedIndex = nil
            return
        }

        if recipe.engineID == "folder_back" {
            radialFolder = nil
            radialPage = 0
            radialSelectedIndex = nil
            return
        }

        if recipe.engineID == "folder_enter" {
            // If user dropped concrete files onto a folder slice, convert immediately with its primary format if available
            if !urls.isEmpty, let fastTarget = recipe.quickTarget {
                dismissRadialWheel()
                quickConvertDroppedFiles(urls, target: fastTarget, showToast: showToast)
                return
            }
            // Otherwise drill right into that category folder to see every conversion/tool inside!
            if let cat = recipe.sourceCategories.first {
                radialFolder = cat
                radialPage = 0
                radialSelectedIndex = nil
            }
            return
        }

        dismissRadialWheel()
        let targetURLs = urls.isEmpty ? radialPreviewURLs : urls
        guard !targetURLs.isEmpty else {
            // User clicked an exact conversion slice (e.g., HEIC or To DOCX) with no file yet ->
            // open file picker and immediately run that exact conversion!
            if let target = recipe.quickTarget {
                pickFilesAndQuickConvert(target: target, showToast: showToast)
            } else {
                openFilePicker()
            }
            return
        }

        if let actionKind = recipe.actionKind {
            let msg = FileActionsEngine.perform(action: actionKind, urls: targetURLs, appState: self)
            statusBanner = msg
            quickStatusMessage = msg
            quickErrorMessage = msg.lowercased().contains("failed") ? msg : nil
            // Async custom actions (.removeBG, .ocrToText, .collage) log their final result once finished.
            let isAsyncCustomAction = (actionKind == .removeBG || actionKind == .ocrToText || actionKind == .collage)
            if !isAsyncCustomAction {
                jobHistory = JobHistoryStore.shared.append(JobHistoryEntry(
                    id: UUID(),
                    timestamp: Date(),
                    operation: actionKind.rawValue,
                    fileExtension: targetURLs.first?.pathExtension.lowercased() ?? "item",
                    itemCount: targetURLs.count,
                    originalBytes: 0,
                    outputBytes: 0,
                    succeeded: !msg.lowercased().contains("failed")
                ))
            }
            return
        }

        if recipe.requiresEditor {
            addFiles(targetURLs)
            activeWorkspaceTab = .studio
            if recipe.id == "tool_inspect_meta" {
                selectedMode = .privacy
            }
            showStudioWindow()
            return
        }

        if let target = recipe.quickTarget {
            quickConvertDroppedFiles(targetURLs, target: target, showToast: showToast)
        }
    }

    func modifierLabel(for mode: RadialMode) -> String {
        switch mode {
        case .convert: return convertModifier.rawValue
        case .tools: return toolsModifier.rawValue
        case .actions: return actionsModifier.rawValue
        }
    }

    private func installGlobalDragMonitor() {
        guard globalDragMonitor == nil else { return }
        globalDragMonitor = NSEvent.addGlobalMonitorForEvents(matching: .leftMouseDragged) { [weak self] event in
            Task { @MainActor in
                self?.handleGlobalMouseDragged(modifierFlags: event.modifierFlags)
            }
        }
        globalFlagsMonitor = NSEvent.addGlobalMonitorForEvents(matching: .flagsChanged) { [weak self] event in
            Task { @MainActor in
                self?.handleGlobalFlagsChanged(modifierFlags: event.modifierFlags)
            }
        }
        globalMouseUpMonitor = NSEvent.addGlobalMonitorForEvents(matching: .leftMouseUp) { [weak self] _ in
            Task { @MainActor in
                self?.handleGlobalMouseUp()
            }
        }
        globalKeyMonitor = NSEvent.addGlobalMonitorForEvents(matching: .keyDown) { [weak self] event in
            if event.keyCode == 53 { // Escape
                Task { @MainActor in
                    self?.dismissRadialWheel()
                }
            }
        }
    }

    private static let dragFilePasteboardTypes: Set<String> = [
        NSPasteboard.PasteboardType.fileURL.rawValue,
        "NSFilenamesPboardType",
        "public.file-url",
        "com.apple.finder.node",
        "com.apple.pasteboard.promised-file-url",
        "com.apple.NSFilePromiseItemMetaData"
    ]

    private func pasteboardHasFileDrag(_ pb: NSPasteboard) -> Bool {
        if !Self.extractFileURLs(from: pb).isEmpty { return true }
        guard let types = pb.types else { return false }
        return types.contains { Self.dragFilePasteboardTypes.contains($0.rawValue) }
    }

    private func handleGlobalMouseDragged(modifierFlags: NSEvent.ModifierFlags) {
        let dragPB = NSPasteboard(name: .drag)
        let currentChange = dragPB.changeCount
        if currentChange != lastDragChangeCount {
            lastDragChangeCount = currentChange
            let extracted = Self.extractFileURLs(from: dragPB)
            lastCheckedDragURLs = extracted
            lastCheckedDragHasFiles = !extracted.isEmpty || pasteboardHasFileDrag(dragPB)
        }

        guard lastCheckedDragHasFiles else { return }
        let urls = lastCheckedDragURLs

        if !urls.isEmpty && radialPreviewURLs != urls {
            draggedPreviewURLs = urls
            radialPreviewURLs = urls
        }
        isGlobalDragActive = true

        // Drag-to-open Circle triggers ONLY when Shift is held (prevents accidental triggers on Cmd-move / Opt-copy in Finder)
        if enableModifierDragWheel && !isRadialWheelVisible && modifierFlags.contains(.shift) {
            showRadialWheel(mode: .convert, urls: urls)
        }
    }

    func cycleRadialMode() {
        let all = RadialMode.allCases
        if let pos = all.firstIndex(of: radialMode) {
            radialMode = all[(pos + 1) % all.count]
            radialPage = 0
            radialFolder = nil
            radialSelectedIndex = nil
        }
    }

    /// Handles Shift + Command (Convert), Shift + Option (Tools), and Shift + Control (Actions) while the Circle is visible.
    /// Requiring Shift prevents accidental switches during normal macOS shortcuts (Cmd+C, Opt+key, Ctrl+key).
    func applyModifierSectionSwitch(_ flags: NSEvent.ModifierFlags) {
        guard flags.contains(.shift) else {
            wasShiftControlDown = false
            return
        }
        if let mode = radialModeForModifiers(flags), radialMode != mode {
            radialMode = mode
            radialPage = 0
            radialFolder = nil
            radialSelectedIndex = nil
        }
    }

    private func handleGlobalFlagsChanged(modifierFlags: NSEvent.ModifierFlags) {
        guard enableModifierDragWheel else { return }

        // If the Circle is already visible, allow Shift+Control (cycle) or Command/Option/Control to shift sections live!
        if isRadialWheelVisible {
            applyModifierSectionSwitch(modifierFlags)
            return
        }
        wasShiftControlDown = false

        let leftMouseHeld = (NSEvent.pressedMouseButtons & 1) != 0
        guard isGlobalDragActive || leftMouseHeld else { return }

        if !isGlobalDragActive {
            let dragPB = NSPasteboard(name: .drag)
            if dragPB.changeCount != lastDragChangeCount {
                lastDragChangeCount = dragPB.changeCount
                let extracted = Self.extractFileURLs(from: dragPB)
                lastCheckedDragURLs = extracted
                lastCheckedDragHasFiles = !extracted.isEmpty || pasteboardHasFileDrag(dragPB)
            }
            guard lastCheckedDragHasFiles else { return }
            isGlobalDragActive = true
        }

        // Open the Circle during a Finder drag ONLY when Shift is pressed
        if modifierFlags.contains(.shift) {
            showRadialWheel(mode: .convert, urls: lastCheckedDragURLs)
        }
    }

    func radialModeForModifiers(_ flags: NSEvent.ModifierFlags) -> RadialMode? {
        guard flags.contains(.shift) else { return nil }
        if convertModifier != .shift && flags.contains(convertModifier.eventFlag) { return .convert }
        if toolsModifier != .shift && flags.contains(toolsModifier.eventFlag) { return .tools }
        if actionsModifier != .shift && flags.contains(actionsModifier.eventFlag) { return .actions }
        return nil
    }

    private func handleGlobalMouseUp() {
        let wasDragging = isGlobalDragActive
        isGlobalDragActive = false
        hoveredTargetID = nil
        if wasDragging && isRadialWheelVisible {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.14) { [weak self] in
                self?.dismissRadialWheel()
            }
        }
    }

    nonisolated static func extractFileURLs(from pasteboard: NSPasteboard) -> [URL] {
        let options: [NSPasteboard.ReadingOptionKey: Any] = [
            .urlReadingFileURLsOnly: true
        ]
        if let urls = pasteboard.readObjects(forClasses: [NSURL.self], options: options) as? [URL], !urls.isEmpty {
            return urls
        }
        if let paths = pasteboard.propertyList(forType: NSPasteboard.PasteboardType("NSFilenamesPboardType")) as? [String], !paths.isEmpty {
            return paths.map { URL(fileURLWithPath: $0) }
        }
        return []
    }

    var activeCategoriesInQueue: Set<FileCategory> {
        Set(jobs.map(\.category))
    }

    var selectedJob: ConversionJob? {
        jobs.first { $0.id == selectedJobID } ?? jobs.first
    }
}
