// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import SwiftUI

struct OptionsPanelView: View {
    @ObservedObject var appState: AppState

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                switch appState.selectedMode {
                case .convert:
                    convertInspector
                case .pdfTools:
                    pdfToolsSection
                case .mediaTools:
                    mediaToolsSection
                case .archive:
                    archiveSection
                case .privacy:
                    MetadataInspectorView(appState: appState)
                }

                if appState.selectedMode != .privacy {
                    Divider()
                    outputDestinationSection
                }
            }
            .padding(16)
        }
        .frame(minWidth: 320)
    }

    @ViewBuilder
    private var convertInspector: some View {
        let categories = appState.activeCategoriesInQueue

        if categories.isEmpty || categories.contains(.image) {
            imageSection
        }
        if categories.contains(.pdf) {
            Divider()
            pdfToolsSection
        }
        if categories.contains(.document) {
            Divider()
            documentSection
        }
        if categories.contains(.video) {
            Divider()
            videoSection
        }
        if categories.contains(.audio) {
            Divider()
            audioSection
        }
        if categories.contains(.archive) {
            Divider()
            archiveSection
        }
    }

    private var imageSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Image Conversion & Compression", systemImage: "photo")
                .font(.headline)

            Picker("Format", selection: $appState.options.imageFormat) {
                ForEach(ImageOutputFormat.allCases) { fmt in
                    Text(fmt.rawValue).tag(fmt)
                }
            }

            if appState.options.imageFormat == .webp && ExternalTools.shared.cwebpPath == nil && ExternalTools.shared.ffmpegPath == nil {
                missingToolHint(tool: "webp", formula: "webp")
            }

            if appState.options.imageFormat == .pdf {
                Toggle("Combine all queued images into 1 PDF", isOn: $appState.options.imageCombineToSinglePDF)
            }

            if appState.options.imageFormat.supportsLossyQuality {
                Toggle("Compress to target file size (KB)", isOn: $appState.options.useTargetSizeKB)

                if appState.options.useTargetSizeKB {
                    HStack {
                        Text("Max KB:")
                        TextField("500", value: $appState.options.targetSizeKB, format: .number)
                            .textFieldStyle(.roundedBorder)
                            .frame(width: 90)
                        Stepper("", value: $appState.options.targetSizeKB, in: 20...50000, step: 50)
                            .labelsHidden()
                    }
                } else {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("Quality")
                            Spacer()
                            Text("\(Int(appState.options.imageQuality * 100))%")
                                .foregroundStyle(.secondary)
                        }
                        Slider(value: $appState.options.imageQuality, in: 0.1...1.0)
                            .tint(Color.lemonAccent)
                    }
                }
            }

            Picker("Resize", selection: $appState.options.imageResizeMode) {
                ForEach(ImageResizeMode.allCases) { mode in
                    Text(mode.rawValue).tag(mode)
                }
            }

            if appState.options.imageResizeMode == .maxDimension {
                HStack {
                    TextField("Max W", value: $appState.options.maxWidth, format: .number)
                        .textFieldStyle(.roundedBorder)
                    Text("×")
                    TextField("Max H", value: $appState.options.maxHeight, format: .number)
                        .textFieldStyle(.roundedBorder)
                    Text("px")
                        .foregroundStyle(.secondary)
                }
            } else if appState.options.imageResizeMode == .percentage {
                HStack {
                    Text("Scale:")
                    Slider(value: $appState.options.scalePercentage, in: 10...200, step: 5)
                        .tint(Color.lemonAccent)
                    Text("\(Int(appState.options.scalePercentage))%")
                        .frame(width: 44, alignment: .trailing)
                }
            }

            Toggle("Grayscale (Black & White)", isOn: $appState.options.imageGrayscale)
            Picker("Rotate", selection: $appState.options.imageRotateDegrees) {
                Text("0°").tag(0)
                Text("90°").tag(90)
                Text("180°").tag(180)
                Text("270°").tag(270)
            }
            .pickerStyle(.segmented)

            Toggle("Strip EXIF / GPS privacy metadata", isOn: $appState.options.imageStripMetadata)

            DisclosureGroup("Watermark & Color Adjustments") {
                VStack(alignment: .leading, spacing: 8) {
                    Toggle("Add Text Watermark", isOn: $appState.options.imageWatermarkEnabled)
                    if appState.options.imageWatermarkEnabled {
                        TextField("Watermark text", text: $appState.options.imageWatermarkText)
                            .textFieldStyle(.roundedBorder)
                        HStack {
                            Text("Opacity")
                            Slider(value: $appState.options.imageWatermarkOpacity, in: 0.1...1.0)
                        }
                    }
                    HStack {
                        Text("Brightness")
                        Slider(value: $appState.options.imageBrightness, in: -0.5...0.5)
                    }
                    HStack {
                        Text("Contrast")
                        Slider(value: $appState.options.imageContrast, in: 0.5...1.5)
                    }
                    HStack {
                        Text("Saturation")
                        Slider(value: $appState.options.imageSaturation, in: 0.0...2.0)
                    }
                    Button("Reset Adjustments") {
                        appState.options.imageBrightness = 0
                        appState.options.imageContrast = 1
                        appState.options.imageSaturation = 1
                    }
                    .font(.caption)
                }
                .padding(.top, 6)
            }
        }
    }

    private var pdfToolsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("PDF Toolkit", systemImage: "doc.richtext")
                .font(.headline)

            Picker("Action", selection: $appState.options.pdfAction) {
                ForEach(PDFActionMode.allCases) { action in
                    Text(action.rawValue).tag(action)
                }
            }

            switch appState.options.pdfAction {
            case .toImages:
                Picker("Image Format", selection: $appState.options.pdfImageFormat) {
                    Text("PNG").tag(ImageOutputFormat.png)
                    Text("JPEG").tag(ImageOutputFormat.jpeg)
                    Text("HEIC").tag(ImageOutputFormat.heic)
                    Text("TIFF").tag(ImageOutputFormat.tiff)
                    Text("BMP").tag(ImageOutputFormat.bmp)
                }
                HStack {
                    Text("DPI: \(Int(appState.options.pdfRenderDPI))")
                    Slider(value: $appState.options.pdfRenderDPI, in: 72...300, step: 18)
                        .tint(Color.lemonAccent)
                }

            case .grayscale:
                HStack {
                    Text("DPI: \(Int(appState.options.pdfRenderDPI))")
                    Slider(value: $appState.options.pdfRenderDPI, in: 72...200, step: 12)
                        .tint(Color.lemonAccent)
                }

            case .extractRange:
                TextField("Pages (e.g. 1-3, 5)", text: $appState.options.pdfPageRange)
                    .textFieldStyle(.roundedBorder)

            case .compress:
                HStack {
                    Text("DPI: \(Int(appState.options.pdfRenderDPI))")
                    Slider(value: $appState.options.pdfRenderDPI, in: 72...200, step: 12)
                        .tint(Color.lemonAccent)
                }
                HStack {
                    Text("Quality: \(Int(appState.options.pdfCompressionQuality * 100))%")
                    Slider(value: $appState.options.pdfCompressionQuality, in: 0.2...0.95)
                        .tint(Color.lemonAccent)
                }

            case .rotate:
                Picker("Rotate", selection: $appState.options.pdfRotationDegrees) {
                    Text("90° Clockwise").tag(90)
                    Text("180°").tag(180)
                    Text("270° (90° CCW)").tag(270)
                }

            case .watermark:
                TextField("Watermark text", text: $appState.options.pdfWatermarkText)
                    .textFieldStyle(.roundedBorder)

            case .merge:
                Text("Queues 2+ PDFs and merges them in order into one PDF.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

            case .splitAll, .stripMetadata, .reversePages, .toTXT, .toMarkdown, .toHTML, .toRTF, .toDOCX:
                EmptyView()
            }
        }
    }

    private var documentSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Document Conversion", systemImage: "doc.text")
                .font(.headline)

            Picker("Action", selection: $appState.options.slidesAction) {
                ForEach(SlidesActionMode.allCases) { mode in
                    Text(mode.rawValue).tag(mode)
                }
            }

            if appState.options.slidesAction == .convert {
                Picker("Convert To", selection: $appState.options.documentFormat) {
                    ForEach(DocumentOutputFormat.allCases) { fmt in
                        Text(fmt.rawValue).tag(fmt)
                    }
                }
            }

            Text("Supports TXT, RTF, HTML, DOC, DOCX, ODT, Markdown, PPT & PPTX natively. PPTX power tools include Slides→PNG ZIP, Compress Deck, Extract Media, Speaker Notes & Strip Metadata.")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }

    private var mediaToolsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            videoSection
            Divider()
            audioSection
        }
    }

    private var videoSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Video Conversion & Tools", systemImage: "film")
                .font(.headline)

            Picker("Output", selection: $appState.options.videoFormat) {
                ForEach(VideoOutputFormat.allCases) { fmt in
                    Text(fmt.rawValue).tag(fmt)
                }
            }

            if appState.options.videoFormat.requiresFFmpeg && ExternalTools.shared.ffmpegPath == nil {
                missingToolHint(tool: "ffmpeg", formula: "ffmpeg")
            }

            if appState.options.videoFormat == .snapshotPNG {
                HStack {
                    Text("Frame at (sec):")
                    TextField("1.0", value: $appState.options.videoSnapshotTimeSeconds, format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 80)
                }
            } else {
                mediaTrimAndSpeedControls
            }
        }
    }

    private var audioSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Audio Conversion", systemImage: "waveform")
                .font(.headline)

            Picker("Output", selection: $appState.options.audioFormat) {
                ForEach(AudioOutputFormat.allCases) { fmt in
                    Text(fmt.rawValue).tag(fmt)
                }
            }

            if appState.options.audioFormat.requiresFFmpeg && ExternalTools.shared.ffmpegPath == nil {
                missingToolHint(tool: "ffmpeg", formula: "ffmpeg")
            }

            if appState.selectedMode == .convert {
                mediaTrimAndSpeedControls
            }
        }
    }

    private var mediaTrimAndSpeedControls: some View {
        VStack(alignment: .leading, spacing: 8) {
            Toggle("Trim Start / End", isOn: $appState.options.mediaTrimEnabled)
            if appState.options.mediaTrimEnabled {
                HStack {
                    Text("Start (s)")
                    TextField("0", value: $appState.options.mediaTrimStartSeconds, format: .number)
                        .textFieldStyle(.roundedBorder)
                    Text("End (s)")
                    TextField("15", value: $appState.options.mediaTrimEndSeconds, format: .number)
                        .textFieldStyle(.roundedBorder)
                }
            }

            HStack {
                Text("Speed: \(String(format: "%.2fx", appState.options.mediaSpeedMultiplier))")
                Slider(value: $appState.options.mediaSpeedMultiplier, in: 0.25...4.0, step: 0.25)
                    .tint(Color.lemonAccent)
            }

            Toggle("Strip Media Metadata", isOn: $appState.options.mediaStripMetadata)
        }
    }

    private var archiveSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Archive Toolkit", systemImage: "archivebox")
                .font(.headline)

            Picker("Action", selection: $appState.options.archiveAction) {
                ForEach(ArchiveAction.allCases) { act in
                    Text(act.rawValue).tag(act)
                }
            }
            .pickerStyle(.segmented)

            if appState.options.archiveAction == .compress {
                Picker("Format", selection: $appState.options.archiveFormat) {
                    ForEach(ArchiveFormat.allCases) { fmt in
                        Text(fmt.rawValue).tag(fmt)
                    }
                }
                TextField("Archive name", text: $appState.options.archiveBundleName)
                    .textFieldStyle(.roundedBorder)
            } else {
                Text("Extracts ZIP, TAR, TAR.GZ, TAR.BZ2, and TAR.XZ into a clean subfolder.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var outputDestinationSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Output Destination", systemImage: "folder")
                .font(.headline)

            Picker("Save To", selection: $appState.options.outputDestination) {
                ForEach(OutputDestination.allCases) { dest in
                    Text(dest.rawValue).tag(dest)
                }
            }

            if appState.options.outputDestination == .custom {
                HStack {
                    Text(appState.options.customOutputFolderPath.isEmpty ? "No folder chosen" : appState.options.customOutputFolderPath)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                    Spacer()
                    Button("Choose...") {
                        appState.chooseCustomOutputFolder()
                    }
                }
            }

            HStack {
                Text("Suffix:")
                TextField("_converted", text: $appState.options.filenameSuffix)
                    .textFieldStyle(.roundedBorder)
            }

            Toggle("Reveal output in Finder when done", isOn: $appState.options.revealInFinderOnFinish)
        }
    }

    private func missingToolHint(tool: String, formula: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "info.circle.fill")
                .foregroundStyle(.orange)
            Text("Requires free '\(tool)': brew install \(formula)")
                .font(.caption)
                .foregroundStyle(.secondary)
            Spacer()
            Button("Copy") {
                NSPasteboard.general.clearContents()
                NSPasteboard.general.setString("brew install \(formula)", forType: .string)
            }
            .font(.caption)
            .buttonStyle(.bordered)
        }
        .padding(8)
        .background(Color.orange.opacity(0.1))
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }
}
