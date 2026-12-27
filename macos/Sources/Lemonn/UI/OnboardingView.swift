// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

enum OnboardingStep: Int, CaseIterable {
    case intro = 0
    case instructions = 1

    var title: String {
        switch self {
        case .intro: return "Introduction"
        case .instructions: return "Instructions"
        }
    }
}

enum IntroDemoPhase {
    case idle
    case dragging
    case hovering
    case converted
}

@MainActor
final class OnboardingAnimationState: ObservableObject {
    @Published var appeared: Bool = false
    @Published var introPhase: IntroDemoPhase = .idle
    @Published var introHoveredSlice: Int? = nil
    @Published var activeInstruction: Int = 0
    @Published var userLockedInstruction: Bool = false
    @Published var previewModeIndex: Int = 0 // 0 = Convert, 1 = Tools, 2 = Actions
    @Published var keyDepressed: Bool = false

    private var introTask: Task<Void, Never>?
    private var instructionTask: Task<Void, Never>?

    func triggerPageEntrance() {
        appeared = false
        introHoveredSlice = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.04) { [weak self] in
            withAnimation(.spring(response: 0.62, dampingFraction: 0.82)) {
                self?.appeared = true
            }
        }
    }

    func startIntroDemo() {
        stopIntroDemo()
        introPhase = .idle
        introTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 900_000_000)
            while !Task.isCancelled {
                guard let self else { break }
                // Drag file chip toward PNG wedge (index 0)
                withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.85)) {
                    self.introPhase = .dragging
                }
                try? await Task.sleep(nanoseconds: 850_000_000)
                if Task.isCancelled { break }

                // Lock onto wedge smoothly
                withAnimation(.spring(response: 0.28, dampingFraction: 0.78)) {
                    self.introPhase = .hovering
                }
                try? await Task.sleep(nanoseconds: 700_000_000)
                if Task.isCancelled { break }

                // Convert feedback
                withAnimation(.spring(response: 0.36, dampingFraction: 0.74)) {
                    self.introPhase = .converted
                }
                try? await Task.sleep(nanoseconds: 1_850_000_000)
                if Task.isCancelled { break }

                // Reset quietly
                withAnimation(.easeInOut(duration: 0.35)) {
                    self.introPhase = .idle
                }
                try? await Task.sleep(nanoseconds: 650_000_000)
            }
        }
    }

    func stopIntroDemo() {
        introTask?.cancel()
        introTask = nil
    }

    func startInstructionLoop() {
        stopInstructionLoop()
        instructionTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                guard let self else { break }
                // Subtle mechanical keycap press
                withAnimation(.easeOut(duration: 0.14)) {
                    self.keyDepressed = true
                }
                try? await Task.sleep(nanoseconds: 320_000_000)
                if Task.isCancelled { break }
                withAnimation(.spring(response: 0.25, dampingFraction: 0.7)) {
                    self.keyDepressed = false
                }

                // Cycle Convert / Tools / Actions when on step 2 (Switch modes)
                if self.activeInstruction == 2 {
                    try? await Task.sleep(nanoseconds: 550_000_000)
                    if Task.isCancelled { break }
                    withAnimation(.spring(response: 0.34, dampingFraction: 0.80)) {
                        self.previewModeIndex = (self.previewModeIndex + 1) % 3
                    }
                    try? await Task.sleep(nanoseconds: 900_000_000)
                } else {
                    try? await Task.sleep(nanoseconds: 2_300_000_000)
                }
                if Task.isCancelled { break }

                if !self.userLockedInstruction {
                    withAnimation(.spring(response: 0.42, dampingFraction: 0.84)) {
                        self.activeInstruction = (self.activeInstruction + 1) % 4
                    }
                }
            }
        }
    }

    func stopInstructionLoop() {
        instructionTask?.cancel()
        instructionTask = nil
    }

    func stopAll() {
        stopIntroDemo()
        stopInstructionLoop()
    }
}

@MainActor
final class OnboardingWindowController: NSWindowController, NSWindowDelegate {
    private unowned let appState: AppState
    private let animState = OnboardingAnimationState()
    private var localKeyMonitor: Any?

    static let windowSize = NSSize(width: 680, height: 530)

    init(appState: AppState) {
        self.appState = appState
        let rect = NSRect(origin: .zero, size: Self.windowSize)
        let window = NSWindow(
            contentRect: rect,
            styleMask: [.titled, .closable, .fullSizeContentView],
            backing: .buffered,
            defer: false
        )
        window.title = "Welcome to Lemonn"
        window.titleVisibility = .hidden
        window.titlebarAppearsTransparent = true
        window.isMovableByWindowBackground = true
        window.isOpaque = false
        window.backgroundColor = .clear
        window.hasShadow = true
        window.isReleasedWhenClosed = false
        window.appearance = NSAppearance(named: .darkAqua)
        window.minSize = Self.windowSize
        window.maxSize = Self.windowSize
        window.standardWindowButton(.miniaturizeButton)?.isHidden = true
        window.standardWindowButton(.zoomButton)?.isHidden = true

        let hosting = NSHostingView(rootView: OnboardingView(appState: appState, animState: animState))
        hosting.frame = rect
        hosting.autoresizingMask = [.width, .height]
        window.contentView = hosting
        window.setContentSize(Self.windowSize)

        super.init(window: window)
        window.delegate = self
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func showCentered() {
        guard let window else { return }
        window.setContentSize(Self.windowSize)
        window.center()
        NSApp.activate(ignoringOtherApps: true)
        window.makeKeyAndOrderFront(nil)
        animState.triggerPageEntrance()
        if appState.onboardingStep == .intro {
            animState.startIntroDemo()
        } else {
            animState.startInstructionLoop()
        }
        installKeyMonitor()
    }

    func closePanel() {
        animState.stopAll()
        removeKeyMonitor()
        window?.orderOut(nil)
    }

    func windowWillClose(_ notification: Notification) {
        animState.stopAll()
        removeKeyMonitor()
        if !appState.hasCompletedOnboarding {
            appState.completeOnboarding(openCircle: true)
        }
    }

    private func installKeyMonitor() {
        guard localKeyMonitor == nil else { return }
        localKeyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { [weak self] event in
            guard let self, let win = self.window, win.isKeyWindow else { return event }
            switch event.keyCode {
            case 53: // Esc
                self.appState.completeOnboarding(openCircle: true)
                return nil
            case 36, 76: // Return
                if self.appState.onboardingStep == .intro {
                    self.switchStep(to: .instructions)
                } else {
                    self.appState.completeOnboarding(openCircle: true)
                }
                return nil
            case 123: // Left arrow
                if self.appState.onboardingStep == .instructions {
                    self.switchStep(to: .intro)
                    return nil
                }
            case 124: // Right arrow
                if self.appState.onboardingStep == .intro {
                    self.switchStep(to: .instructions)
                    return nil
                }
            default:
                break
            }
            return event
        }
    }

    private func switchStep(to step: OnboardingStep) {
        withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.42)) {
            appState.onboardingStep = step
        }
        animState.triggerPageEntrance()
        if step == .intro {
            animState.stopInstructionLoop()
            animState.startIntroDemo()
        } else {
            animState.stopIntroDemo()
            animState.startInstructionLoop()
        }
    }

    private func removeKeyMonitor() {
        if let localKeyMonitor {
            NSEvent.removeMonitor(localKeyMonitor)
            self.localKeyMonitor = nil
        }
    }
}

private struct MiniSlice: Identifiable {
    let id: String
    let label: String
    let icon: String
}

struct OnboardingView: View {
    @ObservedObject var appState: AppState
    @ObservedObject var animState: OnboardingAnimationState

    static let introIconNames = [
        "photo",
        "doc.richtext",
        "film",
        "waveform",
        "doc.zipper",
        "checkmark"
    ]

    static let instructionIconNames = [
        "keyboard",
        "arrow.up.and.down.and.arrow.left.and.right",
        "square.stack.3d.up",
        "folder"
    ]

    private let introSlices: [MiniSlice] = [
        MiniSlice(id: "png", label: "PNG", icon: "photo"),
        MiniSlice(id: "pdf", label: "PDF", icon: "doc.richtext"),
        MiniSlice(id: "mp4", label: "MP4", icon: "film"),
        MiniSlice(id: "mp3", label: "MP3", icon: "waveform"),
        MiniSlice(id: "zip", label: "ZIP", icon: "doc.zipper"),
        MiniSlice(id: "gif", label: "GIF", icon: "sparkles")
    ]

    private let surface = Color(red: 0.082, green: 0.082, blue: 0.090)
    private let subtleText = Color(red: 0.62, green: 0.62, blue: 0.66)
    private let toolsBlue = Color(red: 0.44, green: 0.72, blue: 0.96)
    private let actionsGreen = Color(red: 0.42, green: 0.82, blue: 0.56)

    var body: some View {
        ZStack {
            VisualEffectBlur(material: .underWindowBackground, blendingMode: .behindWindow)
                .ignoresSafeArea()
            surface.opacity(0.94)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                ZStack {
                    if appState.onboardingStep == .intro {
                        introStage
                            .transition(.asymmetric(
                                insertion: .opacity.combined(with: .offset(x: -18)),
                                removal: .opacity.combined(with: .offset(x: -18))
                            ))
                    } else {
                        instructionsStage
                            .transition(.asymmetric(
                                insertion: .opacity.combined(with: .offset(x: 18)),
                                removal: .opacity.combined(with: .offset(x: 18))
                            ))
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.horizontal, 44)
                .clipped()

                Rectangle()
                    .fill(Color.white.opacity(0.08))
                    .frame(height: 1)

                footer
                    .padding(.horizontal, 32)
                    .frame(height: 62)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.white.opacity(0.11), lineWidth: 1)
        )
        .environment(\.colorScheme, .dark)
        .onAppear {
            animState.triggerPageEntrance()
            if appState.onboardingStep == .intro {
                animState.startIntroDemo()
            } else {
                animState.startInstructionLoop()
            }
        }
        .onDisappear {
            animState.stopAll()
        }
    }

    // MARK: - Page 1: Introduction (Live Interactive Wheel Stage)

    private var introStage: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 8)

            interactiveIntroWheel
                .frame(width: 240, height: 224)
                .scaleEffect(animState.appeared ? 1.0 : 0.84)
                .opacity(animState.appeared ? 1.0 : 0.0)
                .animation(.spring(response: 0.68, dampingFraction: 0.78), value: animState.appeared)

            Spacer(minLength: 16).frame(maxHeight: 24)

            VStack(spacing: 10) {
                Text("Meet Lemonn")
                    .font(.system(size: 32, weight: .semibold, design: .default))
                    .tracking(-0.6)
                    .foregroundStyle(Color.white.opacity(0.96))
                    .offset(y: animState.appeared ? 0 : 10)
                    .opacity(animState.appeared ? 1 : 0)
                    .animation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.52).delay(0.08), value: animState.appeared)

                Text("A quiet radial converter that lives under your cursor.\nDrop a file onto the Circle to convert, edit, or share it instantly.")
                    .font(.system(size: 13.5, weight: .regular))
                    .lineSpacing(3)
                    .foregroundStyle(subtleText)
                    .multilineTextAlignment(.center)
                    .offset(y: animState.appeared ? 0 : 8)
                    .opacity(animState.appeared ? 1 : 0)
                    .animation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.52).delay(0.14), value: animState.appeared)
            }

            Spacer(minLength: 18).frame(maxHeight: 24)

            // Understated typographic spec line & creator copyright — no card boxes
            VStack(spacing: 6) {
                HStack(spacing: 10) {
                    Text("On-device")
                    Text("·").foregroundStyle(Color.white.opacity(0.25))
                    Text("Zero uploads")
                    Text("·").foregroundStyle(Color.white.opacity(0.25))
                    Text("Remove BG, OCR & GIF")
                }
                .font(.system(size: 11.5, weight: .medium))
                .foregroundStyle(Color.white.opacity(0.48))

                Text("Developed by Jyothi Raditya C  ·  © 2026 All rights reserved.")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(Color.white.opacity(0.62))
            }
            .opacity(animState.appeared ? 1 : 0)
            .animation(.easeOut(duration: 0.45).delay(0.24), value: animState.appeared)

            Spacer(minLength: 8)
        }
    }

    private var interactiveIntroWheel: some View {
        let wheelSize: CGFloat = 210
        let outerR: CGFloat = 94
        let innerR: CGFloat = 38
        let center = CGPoint(x: 120, y: 112)
        let activeIdx: Int? = animState.introHoveredSlice
            ?? ((animState.introPhase == .hovering || animState.introPhase == .converted) ? 0 : nil)
        let isConverted = animState.introPhase == .converted

        return ZStack {
            // Precision dial base
            Circle()
                .fill(Color(red: 0.115, green: 0.115, blue: 0.125))
                .frame(width: outerR * 2 + 16, height: outerR * 2 + 16)
                .overlay(
                    Circle()
                        .strokeBorder(Color.white.opacity(0.11), lineWidth: 1)
                )
                .shadow(color: Color.black.opacity(0.45), radius: 22, y: 10)
                .position(center)

            // Real Lemonn wedges (bloom open subtly on appear)
            ForEach(Array(introSlices.enumerated()), id: \.element.id) { idx, slice in
                let isSelected = activeIdx == idx
                let angles = RadialGeometry.angleRange(for: idx, count: introSlices.count)
                let mid = RadialGeometry.midpoint(for: idx, count: introSlices.count, radius: (innerR + outerR) / 2 + 1, center: center)
                let fillColor: Color = isSelected ? Color.lemonAccent : Color.white.opacity(0.055)
                let strokeColor: Color = isSelected ? Color.lemonAccent : Color.white.opacity(0.09)
                let fgColor: Color = isSelected ? Color.black : Color.white.opacity(0.72)

                ZStack {
                    RadialWedgeShape(
                        innerRadius: innerR + 3,
                        outerRadius: isSelected ? outerR + 3 : outerR,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                    .fill(fillColor)
                    .frame(width: 240, height: 224)
                    .position(center)
                    .overlay(
                        RadialWedgeShape(
                            innerRadius: innerR + 3,
                            outerRadius: isSelected ? outerR + 3 : outerR,
                            startAngle: .degrees(angles.startDeg),
                            endAngle: .degrees(angles.endDeg)
                        )
                        .stroke(strokeColor, lineWidth: 0.7)
                        .frame(width: 240, height: 224)
                        .position(center)
                    )

                    VStack(spacing: 2) {
                        Image(systemName: slice.icon)
                            .font(.system(size: 11.5, weight: .semibold))
                        Text(slice.label)
                            .font(.system(size: 9, weight: .semibold))
                    }
                    .foregroundStyle(fgColor)
                    .position(mid)
                }
                .contentShape(
                    RadialWedgeShape(
                        innerRadius: innerR + 3,
                        outerRadius: outerR + 4,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                )
                .onHover { hovering in
                    withAnimation(.spring(response: 0.24, dampingFraction: 0.8)) {
                        if hovering {
                            animState.introHoveredSlice = idx
                        } else if animState.introHoveredSlice == idx {
                            animState.introHoveredSlice = nil
                        }
                    }
                }
            }

            // Center hub
            ZStack {
                Circle()
                    .fill(Color(red: 0.09, green: 0.09, blue: 0.10))
                    .frame(width: innerR * 2, height: innerR * 2)
                    .overlay(
                        Circle()
                            .strokeBorder(
                                isConverted ? Color.lemonAccent.opacity(0.9) : Color.white.opacity(0.14),
                                lineWidth: 1.2
                            )
                    )

                if let hovered = animState.introHoveredSlice {
                    Text(introSlices[hovered].label)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(Color.lemonAccent)
                } else if isConverted {
                    VStack(spacing: 2) {
                        Image(systemName: "checkmark")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(Color.lemonAccent)
                        Text("photo.png")
                            .font(.system(size: 8.5, weight: .medium))
                            .foregroundStyle(Color.white.opacity(0.75))
                    }
                    .transition(.scale(scale: 0.75).combined(with: .opacity))
                } else {
                    Text("Convert")
                        .font(.system(size: 10.5, weight: .medium))
                        .foregroundStyle(Color.white.opacity(0.70))
                }
            }
            .position(center)

            // Subtle animated dragged file chip (hidden if user is hovering manually)
            if animState.introHoveredSlice == nil && animState.introPhase != .idle {
                introFileChip(center: center)
            }
        }
        .frame(width: wheelSize + 30, height: 224)
        .rotationEffect(.degrees(animState.appeared ? 0 : -14))
    }

    private func introFileChip(center: CGPoint) -> some View {
        let isConverted = animState.introPhase == .converted
        let isHovering = animState.introPhase == .hovering
        let pos: CGPoint = {
            switch animState.introPhase {
            case .idle:
                return CGPoint(x: 204, y: 184)
            case .dragging, .hovering:
                return CGPoint(x: center.x, y: center.y - 68)
            case .converted:
                return CGPoint(x: center.x, y: center.y - 68)
            }
        }()

        return HStack(spacing: 4) {
            Image(systemName: isConverted ? "checkmark.circle.fill" : "photo.fill")
                .font(.system(size: 9.5, weight: .semibold))
                .foregroundStyle(isConverted ? Color.black : Color.lemonAccent)
            Text(isConverted ? "photo.png" : "photo.heic")
                .font(.system(size: 9.5, weight: .semibold, design: .rounded))
                .foregroundStyle(isConverted ? Color.black : Color.white)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(isConverted ? Color.lemonAccent : Color(red: 0.17, green: 0.17, blue: 0.19))
        .clipShape(Capsule())
        .overlay(
            Capsule()
                .strokeBorder(isConverted ? Color.lemonAccent : Color.white.opacity(0.24), lineWidth: 0.8)
        )
        .shadow(color: Color.black.opacity(0.45), radius: 8, y: 4)
        .scaleEffect(isHovering ? 0.90 : (isConverted ? 1.04 : 1.0))
        .opacity(isConverted ? 0.0 : 1.0)
        .position(pos)
        .allowsHitTesting(false)
    }

    // MARK: - Page 2: Instructions (Editorial Split Layout + Live Preview)

    private var instructionsStage: some View {
        VStack(alignment: .leading, spacing: 20) {
            Spacer(minLength: 4)

            VStack(alignment: .leading, spacing: 5) {
                Text("How it works")
                    .font(.system(size: 26, weight: .semibold))
                    .tracking(-0.5)
                    .foregroundStyle(Color.white.opacity(0.96))
                Text("Hover any step to preview it on the right.")
                    .font(.system(size: 13))
                    .foregroundStyle(subtleText)
            }
            .offset(y: animState.appeared ? 0 : 8)
            .opacity(animState.appeared ? 1 : 0)
            .animation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.44), value: animState.appeared)

            HStack(alignment: .center, spacing: 36) {
                // Left: hairline-divided minimal steps (no boxes)
                VStack(spacing: 0) {
                    instructionLine(
                        index: 0,
                        title: "Open anywhere",
                        keys: appState.globalHotkeyPreset.shortBadge,
                        detail: "Summons the Circle from any app."
                    )
                    hairlineDivider
                    instructionLine(
                        index: 1,
                        title: "Drag from Finder",
                        keys: "⇧ + Drag",
                        detail: "Drop straight onto a conversion slice."
                    )
                    hairlineDivider
                    instructionLine(
                        index: 2,
                        title: "Switch sections",
                        keys: "⇧⌘ · ⇧⌥ · ⇧⌃",
                        detail: "Convert, Tools, or Actions. Shift avoids mistypes."
                    )
                    hairlineDivider
                    instructionLine(
                        index: 3,
                        title: "Browse folders",
                        keys: "Space · Esc",
                        detail: "Click Images, PDF, or Video for every option."
                    )
                }
                .frame(maxWidth: .infinity)

                // Right: live minimalist visual preview
                liveInstructionPreview
                    .frame(width: 224, height: 260)
                    .opacity(animState.appeared ? 1 : 0)
                    .scaleEffect(animState.appeared ? 1 : 0.94)
                    .animation(.spring(response: 0.52, dampingFraction: 0.82).delay(0.10), value: animState.appeared)
            }

            Spacer(minLength: 4)
        }
    }

    private var hairlineDivider: some View {
        Rectangle()
            .fill(Color.white.opacity(0.08))
            .frame(height: 1)
    }

    private func instructionLine(index: Int, title: String, keys: String, detail: String) -> some View {
        let isActive = animState.activeInstruction == index
        let numberColor: Color = isActive ? Color.lemonAccent : Color.white.opacity(0.32)
        let titleColor: Color = isActive ? Color.white : Color.white.opacity(0.72)
        let keyBg: Color = isActive ? Color.lemonAccent.opacity(0.16) : Color.white.opacity(0.06)
        let keyFg: Color = isActive ? Color.lemonAccent : Color.white.opacity(0.72)

        return HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text("0\(index + 1)")
                .font(.system(size: 11, weight: .semibold, design: .monospaced))
                .foregroundStyle(numberColor)
                .frame(width: 20, alignment: .leading)

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 8) {
                    Text(title)
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(titleColor)
                    Spacer()
                    Text(keys)
                        .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                        .foregroundStyle(keyFg)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2.5)
                        .background(keyBg)
                        .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
                }
                Text(detail)
                    .font(.system(size: 12))
                    .foregroundStyle(isActive ? subtleText : Color.white.opacity(0.42))
                    .lineLimit(2)
            }
        }
        .padding(.vertical, 13)
        .padding(.horizontal, 6)
        .contentShape(Rectangle())
        .opacity(animState.appeared ? 1 : 0)
        .offset(y: animState.appeared ? 0 : 10)
        .animation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.44).delay(0.05 * Double(index)), value: animState.appeared)
        .animation(.easeOut(duration: 0.2), value: isActive)
        .onHover { hovering in
            if hovering {
                animState.userLockedInstruction = true
                withAnimation(.spring(response: 0.35, dampingFraction: 0.82)) {
                    animState.activeInstruction = index
                }
            } else {
                animState.userLockedInstruction = false
            }
        }
    }

    private var liveInstructionPreview: some View {
        let step = animState.activeInstruction
        let modeAccent: Color = {
            if step == 2 {
                switch animState.previewModeIndex {
                case 1: return toolsBlue
                case 2: return actionsGreen
                default: return Color.lemonAccent
                }
            }
            return Color.lemonAccent
        }()
        let centerLabel: String = {
            switch step {
            case 2:
                return ["Convert", "Tools", "Actions"][animState.previewModeIndex]
            case 3:
                return "Images"
            default:
                return "Convert"
            }
        }()
        let slices: [String] = {
            switch step {
            case 2:
                switch animState.previewModeIndex {
                case 1: return ["BG", "OCR", "QR", "Size", "Meta", "Zip"]
                case 2: return ["Drop", "Copy", "SHA", "Move", "Open", "Pin"]
                default: return ["PNG", "PDF", "MP4", "MP3", "ZIP", "GIF"]
                }
            case 3:
                return ["PNG", "JPG", "HEIC", "AVIF", "WebP", "PDF"]
            default:
                return ["PNG", "PDF", "MP4", "MP3", "ZIP", "GIF"]
            }
        }()

        let activeKeycaps: [String] = {
            switch step {
            case 0:
                return appState.globalHotkeyPreset == .controlSpace ? ["⌃", "Space"] : [appState.globalHotkeyPreset.shortBadge]
            case 1:
                return ["⇧", "Drag"]
            case 2:
                let mod = [
                    appState.convertModifier.shortSymbol,
                    appState.toolsModifier.shortSymbol,
                    appState.actionsModifier.shortSymbol
                ][animState.previewModeIndex]
                return ["⇧", mod]
            default:
                return ["Space", "Esc"]
            }
        }()

        return VStack(spacing: 18) {
            ZStack {
                Circle()
                    .fill(Color(red: 0.11, green: 0.11, blue: 0.12))
                    .frame(width: 170, height: 170)
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.10), lineWidth: 1))
                    .shadow(color: Color.black.opacity(0.35), radius: 16, y: 8)

                ForEach(Array(slices.enumerated()), id: \.offset) { idx, label in
                    let isHighlighted = (step == 1 && idx == 1) || (step == 3 && idx == 0) || (step == 2 && idx == 0)
                    let angles = RadialGeometry.angleRange(for: idx, count: slices.count)
                    let mid = RadialGeometry.midpoint(for: idx, count: slices.count, radius: 57, center: CGPoint(x: 90, y: 90))
                    let fill: Color = isHighlighted ? modeAccent : Color.white.opacity(0.05)
                    let textCol: Color = isHighlighted ? Color.black : Color.white.opacity(0.70)

                    RadialWedgeShape(
                        innerRadius: 34,
                        outerRadius: 79,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                    .fill(fill)
                    .frame(width: 180, height: 180)
                    .position(x: 90, y: 90)

                    Text(label)
                        .font(.system(size: 9.5, weight: .semibold))
                        .foregroundStyle(textCol)
                        .position(mid)
                }

                Circle()
                    .fill(Color(red: 0.085, green: 0.085, blue: 0.095))
                    .frame(width: 62, height: 62)
                    .overlay(Circle().strokeBorder(modeAccent.opacity(0.55), lineWidth: 1.1))
                    .position(x: 90, y: 90)

                Text(centerLabel)
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundStyle(modeAccent)
                    .position(x: 90, y: 90)
            }
            .frame(width: 180, height: 180)
            .scaleEffect(step == 0 && animState.keyDepressed ? 0.95 : 1.0)
            .animation(.spring(response: 0.34, dampingFraction: 0.78), value: step)
            .animation(.spring(response: 0.30, dampingFraction: 0.78), value: animState.previewModeIndex)

            // Crisp mechanical keycaps
            HStack(spacing: 6) {
                ForEach(Array(activeKeycaps.enumerated()), id: \.offset) { idx, key in
                    keycapView(key, accent: modeAccent, pressed: animState.keyDepressed)
                    if idx < activeKeycaps.count - 1 && step != 3 {
                        Text("+")
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(Color.white.opacity(0.32))
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(Color.white.opacity(0.03))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.white.opacity(0.07), lineWidth: 1)
        )
    }

    private func keycapView(_ text: String, accent: Color, pressed: Bool) -> some View {
        Text(text)
            .font(.system(size: 11.5, weight: .semibold, design: .rounded))
            .foregroundStyle(pressed ? accent : Color.white.opacity(0.90))
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(pressed ? accent.opacity(0.16) : Color(red: 0.16, green: 0.16, blue: 0.18))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .strokeBorder(pressed ? accent.opacity(0.65) : Color.white.opacity(0.18), lineWidth: 1)
            )
            .offset(y: pressed ? 1.5 : 0)
            .shadow(color: Color.black.opacity(pressed ? 0.0 : 0.45), radius: 0, y: pressed ? 0 : 2)
    }

    // MARK: - Footer

    private var footer: some View {
        ZStack {
            HStack {
                if appState.onboardingStep == .intro {
                    Button("Skip") {
                        appState.completeOnboarding(openCircle: true)
                    }
                    .buttonStyle(.borderless)
                    .font(.system(size: 12.5))
                    .foregroundStyle(Color.white.opacity(0.45))
                } else {
                    HStack(spacing: 16) {
                        Button("Back") {
                            selectStep(.intro)
                        }
                        .buttonStyle(.borderless)
                        .font(.system(size: 12.5, weight: .medium))
                        .foregroundStyle(Color.white.opacity(0.75))

                        Toggle("Launch at login", isOn: Binding(
                            get: { appState.launchAtLogin },
                            set: { appState.setLaunchAtLogin($0) }
                        ))
                        .toggleStyle(.checkbox)
                        .font(.system(size: 11.5))
                        .foregroundStyle(Color.white.opacity(0.50))
                    }
                }

                Spacer()

                Button {
                    if appState.onboardingStep == .intro {
                        selectStep(.instructions)
                    } else {
                        appState.completeOnboarding(openCircle: true)
                    }
                } label: {
                    Text(appState.onboardingStep == .intro ? "Continue" : "Open Lemonn")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(Color.black)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 7)
                        .background(Color.lemonAccent)
                        .clipShape(RoundedRectangle(cornerRadius: 7, style: .continuous))
                }
                .buttonStyle(.plain)
            }

            HStack(spacing: 6) {
                ForEach(OnboardingStep.allCases, id: \.rawValue) { step in
                    let isActive = appState.onboardingStep == step
                    Capsule()
                        .fill(isActive ? Color.lemonAccent : Color.white.opacity(0.22))
                        .frame(width: isActive ? 18 : 6, height: 6)
                        .animation(.spring(response: 0.32, dampingFraction: 0.78), value: isActive)
                        .onTapGesture {
                            selectStep(step)
                        }
                }
            }
        }
    }

    private func selectStep(_ step: OnboardingStep) {
        guard appState.onboardingStep != step else { return }
        withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.42)) {
            appState.onboardingStep = step
        }
        animState.triggerPageEntrance()
        if step == .intro {
            animState.stopInstructionLoop()
            animState.startIntroDemo()
        } else {
            animState.stopIntroDemo()
            animState.startInstructionLoop()
        }
    }
}
