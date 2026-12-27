// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI
import UniformTypeIdentifiers

extension Color {
    // Primary Lemonn citrus brand accent
    static let lemonAccent = Color(red: 0.98, green: 0.80, blue: 0.12)
    static let lemonDeep = Color(red: 0.86, green: 0.64, blue: 0.02)
}

struct DropZoneView: View {
    @ObservedObject var appState: AppState

    var body: some View {
        VStack(spacing: 0) {
            // Tool mode switcher pills + Actions/Add Files
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(ToolMode.allCases) { mode in
                        Button {
                            appState.selectedMode = mode
                        } label: {
                            Label(mode.rawValue, systemImage: mode.systemImage)
                                .font(.subheadline.weight(.medium))
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(
                                    appState.selectedMode == mode
                                    ? Color.lemonAccent.opacity(0.18)
                                    : Color.secondary.opacity(0.1)
                                )
                                .foregroundStyle(appState.selectedMode == mode ? Color.lemonAccent : .primary)
                                .clipShape(Capsule())
                                .overlay(
                                    Capsule().stroke(
                                        appState.selectedMode == mode ? Color.lemonAccent : Color.clear,
                                        lineWidth: 1
                                    )
                                )
                        }
                        .buttonStyle(.plain)
                    }

                    Spacer(minLength: 12)

                    if !appState.jobs.isEmpty {
                        Menu {
                            ForEach(FileActionKind.allCases, id: \.rawValue) { action in
                                Button(action.rawValue) {
                                    let urls = appState.jobs.map(\.inputURL)
                                    appState.statusBanner = FileActionsEngine.perform(action: action, urls: urls, appState: appState)
                                }
                            }
                        } label: {
                            Label("Actions", systemImage: "bolt.circle")
                        }
                        .menuStyle(.borderlessButton)
                        .fixedSize()
                    }

                    Button {
                        appState.openFilePicker()
                    } label: {
                        Label("Add Files", systemImage: "plus")
                    }
                    .buttonStyle(.bordered)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }

            Divider()

            // Queue or Empty Drop Zone
            if appState.jobs.isEmpty {
                emptyDropArea
            } else {
                quickConvertStrip
                Divider()
                queueListView
            }

            // Bottom Action Bar
            Divider()
            HStack(spacing: 12) {
                if let err = appState.quickErrorMessage {
                    Text(err)
                        .font(.caption)
                        .foregroundStyle(.red)
                        .lineLimit(2)
                        .textSelection(.enabled)
                } else if let banner = appState.statusBanner {
                    Text(banner)
                        .font(.caption)
                        .foregroundStyle(banner.lowercased().contains("fail") ? .red : .green)
                        .lineLimit(1)
                } else {
                    Text("\(appState.jobs.count) item(s) in queue • 100% offline")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Spacer()

                if !appState.jobs.isEmpty {
                    Button("Clear Done") {
                        appState.clearCompletedJobs()
                    }
                    .buttonStyle(.bordered)

                    Button("Clear All") {
                        appState.clearAllJobs()
                    }
                    .buttonStyle(.bordered)
                }

                Button {
                    Task { await appState.runConversion() }
                } label: {
                    HStack(spacing: 6) {
                        if appState.isConverting {
                            ProgressView()
                                .controlSize(.small)
                        } else {
                            Image(systemName: "bolt.fill")
                        }
                        Text(primaryActionLabel)
                            .fontWeight(.semibold)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Color.lemonAccent)
                .disabled(appState.jobs.isEmpty || appState.isConverting)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(.bar)
        }
        .onDrop(of: [.fileURL], isTargeted: $appState.isMainDropTargeted) { providers in
            handleDrop(providers: providers)
        }
    }

    private var primaryActionLabel: String {
        if appState.isConverting { return "Processing..." }
        switch appState.selectedMode {
        case .convert: return "Convert All"
        case .pdfTools: return "Run PDF Tool"
        case .mediaTools: return "Process Media"
        case .archive: return appState.options.archiveAction == .compress ? "Create Archive" : "Extract Archive"
        case .privacy: return "Strip Metadata"
        }
    }

    private var emptyDropArea: some View {
        VStack(spacing: 14) {
            Spacer()
            ZStack {
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(
                        appState.isMainDropTargeted ? Color.lemonAccent : Color.secondary.opacity(0.35),
                        style: StrokeStyle(lineWidth: 2, dash: [8, 6])
                    )
                    .background(
                        RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .fill(appState.isMainDropTargeted ? Color.lemonAccent.opacity(0.08) : Color.secondary.opacity(0.04))
                    )
                    .frame(maxWidth: 480, maxHeight: 280)

                VStack(spacing: 12) {
                    Image(systemName: "tray.and.arrow.down.fill")
                        .font(.system(size: 44))
                        .foregroundStyle(Color.lemonAccent)

                    Text("Drop files or folders here")
                        .font(.title3.weight(.semibold))

                    Text("Drop files onto a format below, or anywhere to queue")
                        .font(.callout)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)

                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 112), spacing: 8)], spacing: 8) {
                        ForEach(QuickDropTarget.targets(for: appState.draggedPreviewURLs)) { target in
                            FanFormatDropTile(
                                target: target,
                                isHovered: appState.hoveredTargetID == "main_\(target.id)",
                                hasQueuedInput: false,
                                onHoverChanged: { hovering in
                                    let key = "main_\(target.id)"
                                    appState.hoveredTargetID = hovering ? key : (appState.hoveredTargetID == key ? nil : appState.hoveredTargetID)
                                },
                                onDropURLs: { urls in
                                    appState.quickConvertDroppedFiles(urls, target: target)
                                },
                                onClickConvert: {
                                    appState.openFilePicker()
                                }
                            )
                        }
                    }
                    .frame(maxWidth: 440)
                    .padding(.top, 4)

                    Button("Choose Files...") {
                        appState.openFilePicker()
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Color.lemonAccent)
                    .padding(.top, 4)
                }
                .padding(24)
            }
            Spacer()
        }
        .padding(20)
    }

    private var quickConvertStrip: some View {
        let pendingURLs = appState.jobs.filter { !$0.status.isCompleted }.map(\.inputURL)
        let previewURLs = pendingURLs.isEmpty ? appState.jobs.map(\.inputURL) : pendingURLs
        let targets = QuickDropTarget.targets(for: previewURLs)

        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Text("One-Click / Drop:")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)

                ForEach(targets) { target in
                    FanFormatDropTile(
                        target: target,
                        isHovered: appState.hoveredTargetID == "strip_\(target.id)",
                        hasQueuedInput: !previewURLs.isEmpty,
                        onHoverChanged: { hovering in
                            let key = "strip_\(target.id)"
                            appState.hoveredTargetID = hovering ? key : (appState.hoveredTargetID == key ? nil : appState.hoveredTargetID)
                        },
                        onDropURLs: { urls in
                            appState.quickConvertDroppedFiles(urls, target: target)
                        },
                        onClickConvert: {
                            appState.quickConvertDroppedFiles(previewURLs, target: target)
                        }
                    )
                    .frame(width: 118)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
        .background(Color.secondary.opacity(0.04))
    }

    private var queueListView: some View {
        List(selection: $appState.selectedJobID) {
            ForEach(appState.jobs) { job in
                JobRowView(job: job, appState: appState)
                    .tag(job.id)
            }
        }
        .listStyle(.inset)
        .overlay {
            if appState.isMainDropTargeted {
                RoundedRectangle(cornerRadius: 12)
                    .stroke(Color.lemonAccent, lineWidth: 3)
                    .background(Color.lemonAccent.opacity(0.06))
                    .padding(6)
            }
        }
        .onChange(of: appState.selectedJobID) { _, newID in
            if let id = newID, let job = appState.jobs.first(where: { $0.id == id }) {
                Task {
                    await appState.inspectMetadata(for: job.inputURL)
                }
            }
        }
    }

    private func handleDrop(providers: [NSItemProvider]) -> Bool {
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
                    lock.lock()
                    collected.append(url)
                    lock.unlock()
                } else if let url = item as? URL {
                    lock.lock()
                    collected.append(url)
                    lock.unlock()
                }
            }
        }

        group.notify(queue: .main) {
            if !collected.isEmpty {
                appState.addFiles(collected)
            }
        }
        return true
    }
}

struct JobRowView: View {
    let job: ConversionJob
    @ObservedObject var appState: AppState

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: job.category.systemImage)
                .font(.title3)
                .foregroundStyle(Color.lemonAccent)
                .frame(width: 28)

            VStack(alignment: .leading, spacing: 3) {
                Text(job.inputURL.lastPathComponent)
                    .font(.body.weight(.medium))
                    .lineLimit(1)

                HStack(spacing: 8) {
                    Text(job.category.rawValue)
                        .font(.caption2.weight(.semibold))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Color.secondary.opacity(0.15))
                        .clipShape(Capsule())

                    Text(job.formattedOriginalSize)
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    if job.outputSize > 0 {
                        Image(systemName: "arrow.right")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        Text(job.formattedOutputSize)
                            .font(.caption.weight(.medium))
                        if let savings = job.savingsDescription {
                            Text(savings)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(savings.hasPrefix("-") ? .green : .orange)
                        }
                    }

                    if !job.note.isEmpty {
                        Text("• \(job.note)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }

                if case .failed(let errorMsg) = job.status {
                    Text(errorMsg)
                        .font(.caption)
                        .foregroundStyle(.red)
                        .lineLimit(2)
                        .textSelection(.enabled)
                }
            }

            Spacer()

            statusView

            if !job.outputURLs.isEmpty {
                DragOutFileView(
                    urls: job.outputURLs,
                    label: job.outputURLs.count == 1 ? job.outputURLs[0].lastPathComponent : "\(job.outputURLs.count) files",
                    subtitle: "Drag out"
                )
                .frame(width: 155, height: 34)

                Button {
                    NSWorkspace.shared.activateFileViewerSelecting(job.outputURLs)
                } label: {
                    Image(systemName: "folder")
                }
                .buttonStyle(.borderless)
                .help("Reveal \(job.outputURLs[0].lastPathComponent) in Finder")
            }

            Button {
                appState.selectedJobID = job.id
                appState.selectedMode = .privacy
                Task { await appState.inspectMetadata(for: job.inputURL) }
            } label: {
                Image(systemName: "info.circle")
                    .foregroundStyle(.secondary)
            }
            .buttonStyle(.borderless)
            .help("Inspect metadata for \(job.inputURL.lastPathComponent)")

            Button {
                appState.removeJob(id: job.id)
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .foregroundStyle(.secondary)
            }
            .buttonStyle(.borderless)
            .help("Remove from queue")
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private var statusView: some View {
        switch job.status {
        case .pending:
            Text("Ready")
                .font(.caption)
                .foregroundStyle(.secondary)
        case .running:
            ProgressView()
                .controlSize(.small)
        case .completed:
            Label("Done", systemImage: "checkmark.circle.fill")
                .font(.caption.weight(.medium))
                .foregroundStyle(.green)
        case .failed(let message):
            Label("Failed", systemImage: "exclamationmark.triangle.fill")
                .font(.caption.weight(.medium))
                .foregroundStyle(.red)
                .help(message)
        }
    }
}
