// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

struct RadialWedgeShape: Shape {
    let innerRadius: CGFloat
    let outerRadius: CGFloat
    let startAngle: Angle
    let endAngle: Angle

    func path(in rect: CGRect) -> Path {
        let center = CGPoint(x: rect.midX, y: rect.midY)
        var path = Path()
        path.addArc(center: center, radius: outerRadius, startAngle: startAngle, endAngle: endAngle, clockwise: false)
        path.addArc(center: center, radius: innerRadius, startAngle: endAngle, endAngle: startAngle, clockwise: true)
        path.closeSubpath()
        return path
    }
}

struct RadialWheelView: View {
    @ObservedObject var appState: AppState
    let onSelectRecipe: (ConversionRecipe) -> Void
    let onCancel: () -> Void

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

    private var recipes: [ConversionRecipe] {
        let urls = appState.radialPreviewURLs
        return CapabilityResolver.resolveWheelItems(
            for: urls,
            mode: appState.radialMode,
            page: appState.radialPage,
            folder: appState.radialFolder
        )
    }

    private var selectedRecipe: ConversionRecipe? {
        guard let idx = appState.radialSelectedIndex, recipes.indices.contains(idx) else { return nil }
        return recipes[idx]
    }

    private var modeAccent: Color {
        switch appState.radialMode {
        case .convert: return Color.lemonAccent
        case .tools: return Color(red: 0.25, green: 0.85, blue: 0.96)
        case .actions: return Color(red: 0.34, green: 0.88, blue: 0.52)
        }
    }

    var body: some View {
        let scale = wheelScale
        let size = wheelSize
        let outerR = outerRadius
        let innerR = innerRadius
        let wedgePad = max(2, 4 * scale)
        let selectedPop = max(3, 6 * scale)
        ZStack {
            // Frosted circular glass backing
            VisualEffectBlur(material: .hudWindow, blendingMode: .behindWindow)
                .frame(width: outerR * 2 + round(16 * scale), height: outerR * 2 + round(16 * scale))
                .clipShape(Circle())
                .overlay(
                    Circle()
                        .fill(Color.black.opacity(0.46))
                )
                .overlay(
                    Circle()
                        .strokeBorder(
                            LinearGradient(
                                colors: [Color.white.opacity(0.32), modeAccent.opacity(0.40), Color.white.opacity(0.10)],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            ),
                            lineWidth: 1.5
                        )
                )
                .shadow(color: .black.opacity(0.42), radius: 26 * scale, y: 10 * scale)

            // Wedge slices
            ForEach(Array(recipes.enumerated()), id: \.element.id) { idx, recipe in
                let angles = RadialGeometry.angleRange(for: idx, count: recipes.count)
                let isSelected = appState.radialSelectedIndex == idx
                let mid = RadialGeometry.midpoint(
                    for: idx,
                    count: recipes.count,
                    radius: (innerR + outerR) / 2.0 + 1,
                    center: CGPoint(x: size / 2, y: size / 2)
                )

                ZStack {
                    RadialWedgeShape(
                        innerRadius: innerR + wedgePad,
                        outerRadius: isSelected && recipe.isEnabled ? outerR + selectedPop : outerR,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                    .fill(wedgeFill(isSelected: isSelected, enabled: recipe.isEnabled))
                    .overlay(
                        RadialWedgeShape(
                            innerRadius: innerR + wedgePad,
                            outerRadius: isSelected && recipe.isEnabled ? outerR + selectedPop : outerR,
                            startAngle: .degrees(angles.startDeg),
                            endAngle: .degrees(angles.endDeg)
                        )
                        .stroke(
                            isSelected && recipe.isEnabled ? Color.white.opacity(0.85) : Color.white.opacity(0.12),
                            lineWidth: isSelected ? 1.8 : 0.8
                        )
                    )
                    .animation(.easeOut(duration: 0.10), value: isSelected)

                    VStack(spacing: max(2, 4 * scale)) {
                        Image(systemName: recipe.systemImage)
                            .font(.system(size: max(14, 22 * scale), weight: .semibold))
                            .foregroundStyle(iconColor(isSelected: isSelected, enabled: recipe.isEnabled))
                        Text(recipe.title)
                            .font(.system(size: max(9.5, 13 * scale), weight: .bold))
                            .foregroundStyle(labelColor(isSelected: isSelected, enabled: recipe.isEnabled))
                            .lineLimit(1)
                    }
                    .frame(width: round(96 * scale))
                    .position(mid)
                }
                .contentShape(
                    RadialWedgeShape(
                        innerRadius: innerR + wedgePad,
                        outerRadius: outerR + selectedPop,
                        startAngle: .degrees(angles.startDeg),
                        endAngle: .degrees(angles.endDeg)
                    )
                )
                .onTapGesture {
                    if recipe.isEnabled {
                        onSelectRecipe(recipe)
                    }
                }
                .accessibilityLabel(Text("\(recipe.title), \(recipe.subtitle)"))
            }

            // Center Hub
            centerHub
        }
        .frame(width: size, height: size)
    }

    private var centerHub: some View {
        let scale = wheelScale
        let innerR = innerRadius
        return VStack(spacing: max(2, 5 * scale)) {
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
                    .foregroundStyle(selected.isEnabled ? Color.white.opacity(0.78) : Color.lemonAccent)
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
                Text(centerSummary)
                    .font(.system(size: max(8.5, 10.5 * scale)))
                    .foregroundStyle(.white.opacity(0.72))
                    .lineLimit(1)
                    .frame(width: round(114 * scale))
            }
        }
        .frame(width: innerR * 2 - 4, height: innerR * 2 - 4)
        .background(
            Circle()
                .fill(Color(white: 0.11).opacity(0.92))
                .overlay(Circle().strokeBorder(modeAccent.opacity(0.78), lineWidth: 1.5))
        )
        .onTapGesture {
            if appState.radialFolder != nil {
                appState.radialFolder = nil
                appState.radialPage = 0
                appState.radialSelectedIndex = nil
            } else if appState.radialPreviewURLs.isEmpty {
                appState.openFilePicker()
            } else {
                onCancel()
            }
        }
        .help("Click center to go back / pick file. Press ⇧⌘ / ⇧⌥ / ⇧⌃ to switch sections, Esc to close.")
    }

    private var centerSummary: String {
        if let folder = appState.radialFolder {
            if appState.radialMode == .actions {
                switch folder {
                case .image: return "Share"
                case .pdf: return "Copy"
                case .document: return "Organize"
                case .video: return "System"
                default: return folder.rawValue
                }
            }
            return folder.rawValue
        }
        let urls = appState.radialPreviewURLs
        if urls.isEmpty { return "Pick Category" }
        if urls.count == 1 { return urls[0].lastPathComponent }
        return "\(urls.count) files"
    }

    private func wedgeFill(isSelected: Bool, enabled: Bool) -> AnyShapeStyle {
        if !enabled {
            return AnyShapeStyle(Color.white.opacity(0.05))
        }
        if isSelected {
            return AnyShapeStyle(
                LinearGradient(
                    colors: [modeAccent, modeAccent.opacity(0.82)],
                    startPoint: .top,
                    endPoint: .bottom
                )
            )
        }
        return AnyShapeStyle(Color.white.opacity(0.11))
    }

    private func iconColor(isSelected: Bool, enabled: Bool) -> Color {
        if !enabled { return .white.opacity(0.32) }
        return isSelected ? Color.black.opacity(0.88) : modeAccent
    }

    private func labelColor(isSelected: Bool, enabled: Bool) -> Color {
        if !enabled { return .white.opacity(0.42) }
        return isSelected ? Color.black.opacity(0.92) : .white
    }
}

/// Compact floating pill shown after a Circle conversion completes so users can drag out the result immediately.
struct CircleResultToastView: View {
    @ObservedObject var appState: AppState
    let onDismiss: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                if appState.isConverting {
                    ProgressView()
                        .controlSize(.small)
                } else if appState.quickErrorMessage != nil {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundStyle(.red)
                } else {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(Color.lemonAccent)
                }

                Text(toastTitle)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.white)
                    .lineLimit(1)

                Spacer()

                Button {
                    onDismiss()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(.white.opacity(0.65))
                }
                .buttonStyle(.plain)
            }

            if let err = appState.quickErrorMessage {
                Text(err)
                    .font(.caption2)
                    .foregroundStyle(Color.red.opacity(0.95))
                    .lineLimit(3)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else if !appState.isConverting && !appState.recentQuickOutputs.isEmpty {
                DragOutFileView(
                    urls: appState.recentQuickOutputs,
                    label: appState.recentQuickOutputs.count == 1
                        ? appState.recentQuickOutputs[0].lastPathComponent
                        : "\(appState.recentQuickOutputs.count) converted files",
                    subtitle: "Drag out to Finder, Mail, or any app"
                )
                .frame(height: 44)

                HStack {
                    Button {
                        NSWorkspace.shared.activateFileViewerSelecting(appState.recentQuickOutputs)
                    } label: {
                        Label("Reveal in Finder", systemImage: "folder")
                            .font(.caption)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Color.lemonAccent)
                    .foregroundStyle(Color.black)

                    Spacer()

                    Button("Done") {
                        onDismiss()
                    }
                    .font(.caption)
                    .buttonStyle(.bordered)
                }
            }
        }
        .padding(12)
        .frame(width: 286)
        .background(
            VisualEffectBlur(material: .hudWindow, blendingMode: .behindWindow)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .fill(Color.black.opacity(0.55))
                )
        )
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(
                    appState.quickErrorMessage != nil ? Color.red.opacity(0.6) : Color.lemonAccent.opacity(0.65),
                    lineWidth: 1.4
                )
        )
        .shadow(color: .black.opacity(0.4), radius: 18, y: 8)
    }

    private var toastTitle: String {
        if appState.isConverting {
            return appState.quickStatusMessage ?? "Converting..."
        }
        if appState.quickErrorMessage != nil {
            return "Conversion failed"
        }
        return "Converted with Lemonn"
    }
}
