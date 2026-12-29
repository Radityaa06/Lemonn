// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation

enum RadialMode: String, CaseIterable, Identifiable {
    case convert = "Convert"
    case tools = "Tools"
    case actions = "Actions"

    var id: String { rawValue }

    var shortcutLabel: String {
        switch self {
        case .convert: return "⇧ ⌘ (Shift + Command)"
        case .tools: return "⇧ ⌥ (Shift + Option)"
        case .actions: return "⇧ ⌃ (Shift + Control)"
        }
    }

    var systemImage: String {
        switch self {
        case .convert: return "arrow.triangle.2.circlepath"
        case .tools: return "wrench.and.screwdriver"
        case .actions: return "bolt.circle"
        }
    }
}

struct ConversionRecipe: Identifiable {
    let id: String
    let title: String
    let subtitle: String
    let systemImage: String
    let sourceCategories: Set<FileCategory>
    let engineID: String
    let toolMode: ToolMode
    let isLossy: Bool
    let supportsBatch: Bool
    let requiresEditor: Bool
    let disabledReason: String?
    let quickTarget: QuickDropTarget?
    let actionKind: FileActionKind?

    var isEnabled: Bool { disabledReason == nil }
}

enum FileActionKind: String, CaseIterable {
    case airdrop = "AirDrop"
    case shareMenu = "Share..."
    case float = "Float"
    case copyFiles = "Copy Files"
    case copyPath = "Copy Path"
    case copyName = "Copy Name"
    case copyFolder = "Folder Path"
    case copySHA256 = "SHA-256"
    case copyBase64 = "Base64"
    case move = "Move..."
    case duplicate = "Duplicate"
    case reveal = "Reveal"
    case trash = "Move to Trash"
    case terminal = "Terminal"
    case quickLook = "Quick Look"
    case getInfo = "Metadata"
    case removeBG = "Remove BG"
    case ocrToText = "OCR Text"
    case readQR = "Read QR"
    case collage = "Collage"
}

struct CapabilityResolver {
    static let pageSize = 7

    static func resolveAllWheelItems(
        for urls: [URL],
        mode: RadialMode,
        folder: FileCategory? = nil
    ) -> [ConversionRecipe] {
        switch mode {
        case .convert:
            return resolveConvertRecipes(for: urls, folder: folder)
        case .tools:
            return resolveToolRecipes(for: urls, folder: folder)
        case .actions:
            return resolveActionRecipes(for: urls, folder: folder)
        }
    }

    static func resolveWheelItems(
        for urls: [URL],
        mode: RadialMode,
        page: Int = 0,
        folder: FileCategory? = nil
    ) -> [ConversionRecipe] {
        let all = resolveAllWheelItems(for: urls, mode: mode, folder: folder)
        if all.count <= 8 {
            if folder != nil {
                var withBack = all
                withBack.append(backToFoldersRecipe())
                return withBack
            }
            return all
        }
        let slotsPerPage = folder != nil ? 6 : pageSize
        let totalPages = Int(ceil(Double(all.count) / Double(slotsPerPage)))
        let safePage = ((page % totalPages) + totalPages) % totalPages
        let start = safePage * slotsPerPage
        let end = min(all.count, start + slotsPerPage)
        var slice = Array(all[start..<end])
        let nextPage = (safePage + 1) % totalPages
        let label = nextPage == 0 ? "Page 1" : "More ▸"
        slice.append(ConversionRecipe(
            id: "nav_page_\(nextPage)",
            title: label,
            subtitle: "Page \(nextPage + 1)/\(totalPages)",
            systemImage: nextPage == 0 ? "arrow.uturn.backward.circle" : "ellipsis.circle.fill",
            sourceCategories: [],
            engineID: "page_nav",
            toolMode: .convert,
            isLossy: false,
            supportsBatch: false,
            requiresEditor: false,
            disabledReason: nil,
            quickTarget: nil,
            actionKind: nil
        ))
        if folder != nil {
            slice.append(backToFoldersRecipe())
        }
        return slice
    }

    private static func backToFoldersRecipe() -> ConversionRecipe {
        ConversionRecipe(
            id: "nav_back_root",
            title: "◂ All",
            subtitle: "Main Menu",
            systemImage: "chevron.left.circle.fill",
            sourceCategories: [],
            engineID: "folder_back",
            toolMode: .convert,
            isLossy: false,
            supportsBatch: false,
            requiresEditor: false,
            disabledReason: nil,
            quickTarget: nil,
            actionKind: nil
        )
    }

    private static func folderRecipe(
        category: FileCategory,
        title: String,
        subtitle: String,
        symbol: String,
        quickFallback: QuickDropTarget?
    ) -> ConversionRecipe {
        ConversionRecipe(
            id: "folder_\(category.rawValue.lowercased())",
            title: title,
            subtitle: subtitle,
            systemImage: symbol,
            sourceCategories: [category],
            engineID: "folder_enter",
            toolMode: .convert,
            isLossy: false,
            supportsBatch: true,
            requiresEditor: false,
            disabledReason: nil,
            quickTarget: quickFallback,
            actionKind: nil
        )
    }

    private static func resolveConvertRecipes(for urls: [URL], folder: FileCategory? = nil) -> [ConversionRecipe] {
        // When inside a specific category folder OR when concrete files are already loaded, show that category's full targets
        if let folder {
            return targetsToRecipes(for: [dummyURL(for: folder)], categoryHint: folder)
        }

        if urls.isEmpty {
            // Main page folder hub — click any folder to open all its conversions, or drop files directly for its default action!
            return [
                folderRecipe(category: .image, title: "Images", subtitle: "PNG, JPG, HEIC...", symbol: "photo.on.rectangle.angled",
                             quickFallback: QuickDropTarget(id: "fast_png", title: "PNG", subtitle: "Images", systemImage: "photo", toolMode: .convert) { opts, _ in opts.imageFormat = .png }),
                folderRecipe(category: .pdf, title: "PDF", subtitle: "IMG, TXT, DOCX...", symbol: "doc.richtext",
                             quickFallback: QuickDropTarget(id: "fast_pdf", title: "PDF", subtitle: "To PDF", systemImage: "doc.richtext", toolMode: .convert) { opts, count in opts.imageFormat = .pdf; opts.imageCombineToSinglePDF = count > 1; opts.documentFormat = .pdf }),
                folderRecipe(category: .document, title: "Docs & PPT", subtitle: "PPTX, PDF, DOCX...", symbol: "doc.text",
                             quickFallback: QuickDropTarget(id: "fast_docx", title: "DOCX", subtitle: "Word Doc", systemImage: "doc.text", toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .docx }),
                folderRecipe(category: .video, title: "Video", subtitle: "MP4, MOV, Audio...", symbol: "film",
                             quickFallback: QuickDropTarget(id: "fast_mp4", title: "MP4", subtitle: "H.264", systemImage: "film", toolMode: .convert) { opts, _ in opts.videoFormat = .mp4H264 }),
                folderRecipe(category: .audio, title: "Audio", subtitle: "M4A, WAV, AIFF...", symbol: "waveform",
                             quickFallback: QuickDropTarget(id: "fast_m4a", title: "M4A", subtitle: "AAC", systemImage: "waveform", toolMode: .convert) { opts, _ in opts.audioFormat = .m4a }),
                folderRecipe(category: .archive, title: "Archive", subtitle: "ZIP, TAR.GZ...", symbol: "archivebox",
                             quickFallback: QuickDropTarget(id: "fast_zip", title: "ZIP", subtitle: "Compress", systemImage: "doc.zipper", toolMode: .archive) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .zip }),
                ConversionRecipe(
                    id: "fast_privacy", title: "Strip Meta", subtitle: "Remove EXIF",
                    systemImage: "lock.shield.fill", sourceCategories: [],
                    engineID: "quick_target", toolMode: .privacy,
                    isLossy: false, supportsBatch: true, requiresEditor: false,
                    disabledReason: nil,
                    quickTarget: QuickDropTarget(id: "fast_privacy_t", title: "Strip Meta", subtitle: "Privacy", systemImage: "lock.shield.fill", toolMode: .privacy) { _, _ in },
                    actionKind: nil
                )
            ]
        }

        return targetsToRecipes(for: urls, categoryHint: Set(urls.map { FileCategory.detect(for: $0) }).count == 1 ? FileCategory.detect(for: urls[0]) : nil)
    }

    private static func dummyURL(for category: FileCategory) -> URL {
        switch category {
        case .image: return URL(fileURLWithPath: "/tmp/_preview.png")
        case .pdf: return URL(fileURLWithPath: "/tmp/_preview.pdf")
        case .document: return URL(fileURLWithPath: "/tmp/_preview.md")
        case .video: return URL(fileURLWithPath: "/tmp/_preview.mp4")
        case .audio: return URL(fileURLWithPath: "/tmp/_preview.m4a")
        case .archive: return URL(fileURLWithPath: "/tmp/_preview.zip")
        case .other: return URL(fileURLWithPath: "/tmp/_preview.bin")
        }
    }

    private static func targetsToRecipes(for urls: [URL], categoryHint: FileCategory?) -> [ConversionRecipe] {
        let targets = QuickDropTarget.targets(for: urls)
        var recipes: [ConversionRecipe] = targets.map { target in
            ConversionRecipe(
                id: target.id,
                title: target.title,
                subtitle: target.subtitle,
                systemImage: target.systemImage,
                sourceCategories: categoryHint.map { [$0] } ?? Set(urls.map { FileCategory.detect(for: $0) }),
                engineID: "quick_target",
                toolMode: target.toolMode,
                isLossy: target.id.contains("jpg") || target.id.contains("heic") || target.id.contains("compress"),
                supportsBatch: true,
                requiresEditor: false,
                disabledReason: nil,
                quickTarget: target,
                actionKind: nil
            )
        }

        // Explicitly surface disabled WebP for images when optional tools aren't installed (spec 3.6)
        let categories = categoryHint.map { Set([$0]) } ?? Set(urls.map { FileCategory.detect(for: $0) })
        if categories == [.image] && ExternalTools.shared.cwebpPath == nil && ExternalTools.shared.ffmpegPath == nil {
            if !recipes.contains(where: { $0.id == "img_webp" }) {
                recipes.append(ConversionRecipe(
                    id: "img_webp_disabled",
                    title: "WebP",
                    subtitle: "Needs webp",
                    systemImage: "globe",
                    sourceCategories: [.image],
                    engineID: "webp",
                    toolMode: .convert,
                    isLossy: true,
                    supportsBatch: true,
                    requiresEditor: false,
                    disabledReason: "Install free 'webp' (brew install webp) to enable WebP.",
                    quickTarget: nil,
                    actionKind: nil
                ))
            }
        }
        return recipes
    }

    private static func resolveToolRecipes(for urls: [URL], folder: FileCategory? = nil) -> [ConversionRecipe] {
        let categories: Set<FileCategory>
        if let folder {
            categories = [folder]
        } else {
            categories = Set(urls.map { FileCategory.detect(for: $0) })
        }
        var items: [ConversionRecipe] = []

        if categories.isEmpty {
            // Root Tools folder selector
            return [
                folderRecipe(category: .image, title: "Image Tools", subtitle: "Resize, B&W, KB", symbol: "photo.badge.plus", quickFallback: nil),
                folderRecipe(category: .pdf, title: "PDF Tools", subtitle: "Compress, Split...", symbol: "doc.viewfinder", quickFallback: nil),
                folderRecipe(category: .document, title: "Doc / PPT", subtitle: "Slides, PDF, Meta", symbol: "rectangle.on.rectangle.angled", quickFallback: nil),
                folderRecipe(category: .video, title: "Video Tools", subtitle: "Trim, Speed, Snap", symbol: "scissors", quickFallback: nil),
                folderRecipe(category: .audio, title: "Audio Tools", subtitle: "Trim, Speed, Clean", symbol: "waveform", quickFallback: nil),
                folderRecipe(category: .archive, title: "Archive Tools", subtitle: "ZIP, TAR, Extract", symbol: "archivebox", quickFallback: nil),
                ConversionRecipe(
                    id: "tool_open_editor", title: "Open Editor", subtitle: "Full Workspace",
                    systemImage: "slider.horizontal.3", sourceCategories: [],
                    engineID: "editor", toolMode: .convert, isLossy: false, supportsBatch: true,
                    requiresEditor: true, disabledReason: nil, quickTarget: nil, actionKind: nil
                ),
                ConversionRecipe(
                    id: "tool_inspect_meta", title: "Metadata", subtitle: "Inspect Tags",
                    systemImage: "info.circle", sourceCategories: [],
                    engineID: "metadata_inspect", toolMode: .privacy, isLossy: false, supportsBatch: false,
                    requiresEditor: true, disabledReason: nil, quickTarget: nil, actionKind: nil
                )
            ]
        }

        if categories == [.document] {
            let isPresentation = urls.isEmpty || urls.contains { PresentationEngine.isPresentation($0) }
            if isPresentation {
                items.append(contentsOf: [
                    makeToolRecipe(id: "tool_ppt_png", title: "Slides PNG", subtitle: "HD Images ZIP", symbol: "photo.stack", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .slidesToPNG },
                    makeToolRecipe(id: "tool_ppt_compress", title: "Compress", subtitle: "Shrink PPTX", symbol: "arrow.down.right.and.arrow.up.left", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .compressDeck },
                    makeToolRecipe(id: "tool_ppt_media", title: "Media ZIP", subtitle: "Extract Pics", symbol: "photo.on.rectangle.angled", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .extractMedia },
                    makeToolRecipe(id: "tool_ppt_notes", title: "Notes MD", subtitle: "Speaker Notes", symbol: "note.text", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .speakerNotes },
                    makeToolRecipe(id: "tool_ppt_meta", title: "Strip Meta", subtitle: "Clean Author", symbol: "lock.shield.fill", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .stripMetadata },
                    makeToolRecipe(id: "tool_doc_pdf", title: "To PDF", subtitle: "Print Ready", symbol: "doc.richtext", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .pdf },
                    makeToolRecipe(id: "tool_doc_docx", title: "To DOCX", subtitle: "Word Doc", symbol: "doc.text.fill", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .docx },
                    makeToolRecipe(id: "tool_doc_html", title: "To HTML", subtitle: "Web Page", symbol: "chevron.left.forwardslash.chevron.right", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .html },
                    makeToolRecipe(id: "tool_doc_txt", title: "To TXT", subtitle: "Plain Text", symbol: "text.alignleft", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .txt }
                ])
            } else {
                items.append(contentsOf: [
                    makeToolRecipe(id: "tool_doc_pdf", title: "To PDF", subtitle: "Print Ready", symbol: "doc.richtext", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .pdf },
                    makeToolRecipe(id: "tool_doc_docx", title: "To DOCX", subtitle: "Word Doc", symbol: "doc.text.fill", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .docx },
                    makeToolRecipe(id: "tool_doc_html", title: "To HTML", subtitle: "Web Page", symbol: "chevron.left.forwardslash.chevron.right", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .html },
                    makeToolRecipe(id: "tool_doc_rtf", title: "To RTF", subtitle: "Rich Text", symbol: "doc.plaintext", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .rtf },
                    makeToolRecipe(id: "tool_doc_txt", title: "To TXT", subtitle: "Plain Text", symbol: "text.alignleft", categories: [.document], toolMode: .convert) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .txt }
                ])
            }
        }

        if categories == [.archive] {
            items.append(contentsOf: [
                makeToolRecipe(id: "tool_arc_extract", title: "Extract", subtitle: "Unpack Safe", symbol: "archivebox.fill", categories: [.archive], toolMode: .archive) { opts, _ in opts.archiveAction = .extract },
                makeToolRecipe(id: "tool_arc_zip", title: "ZIP", subtitle: "Compress", symbol: "doc.zipper", categories: [.archive], toolMode: .archive) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .zip },
                makeToolRecipe(id: "tool_arc_targz", title: "TAR.GZ", subtitle: "Gzip Tar", symbol: "archivebox", categories: [.archive], toolMode: .archive) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .tarGz },
                makeToolRecipe(id: "tool_arc_tarxz", title: "TAR.XZ", subtitle: "Small Tar", symbol: "archivebox", categories: [.archive], toolMode: .archive) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .tarXz }
            ])
        }

        if categories == [.image] {
            items.append(contentsOf: [
                makeActionRecipe(.removeBG, subtitle: "Transparent PNG", symbol: "person.crop.rectangle", cats: [.image]),
                makeActionRecipe(.ocrToText, subtitle: "Extract & Copy", symbol: "text.viewfinder", cats: [.image]),
                makeActionRecipe(.readQR, subtitle: "Copy QR Text", symbol: "qrcode.viewfinder", cats: [.image]),
                makeActionRecipe(.collage, subtitle: "Grid PNG", symbol: "rectangle.grid.2x2", cats: [.image]),
                makeToolRecipe(
                    id: "tool_compress_500", title: "≤ 500 KB", subtitle: "Compress JPG",
                    symbol: "arrow.down.right.and.arrow.up.left", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageFormat = .jpeg; opts.useTargetSizeKB = true; opts.targetSizeKB = 500
                },
                makeToolRecipe(
                    id: "tool_compress_200", title: "≤ 200 KB", subtitle: "Small Web",
                    symbol: "arrow.down.to.line.compact", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageFormat = .jpeg; opts.useTargetSizeKB = true; opts.targetSizeKB = 200
                },
                makeToolRecipe(
                    id: "tool_resize_1080", title: "Resize HD", subtitle: "1920px max",
                    symbol: "arrow.up.left.and.arrow.down.right", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageResizeMode = .preset1080p
                },
                makeToolRecipe(
                    id: "tool_resize_sq", title: "1080 Sq", subtitle: "Social Crop",
                    symbol: "square", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageResizeMode = .presetSocialSquare
                },
                makeToolRecipe(
                    id: "tool_gray_img", title: "Grayscale", subtitle: "Black & White",
                    symbol: "circle.lefthalf.filled", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageGrayscale = true
                },
                makeToolRecipe(
                    id: "tool_rotate_img", title: "Rotate 90°", subtitle: "Clockwise",
                    symbol: "rotate.right", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageRotateDegrees = 90
                },
                makeToolRecipe(
                    id: "tool_watermark_img", title: "Watermark", subtitle: "Text stamp",
                    symbol: "textformat", categories: [.image], toolMode: .convert
                ) { opts, _ in
                    opts.imageWatermarkEnabled = true
                },
                makeToolRecipe(
                    id: "tool_strip_img", title: "Strip EXIF", subtitle: "Remove GPS",
                    symbol: "lock.shield.fill", categories: [.image], toolMode: .privacy
                ) { _, _ in }
            ])
        }

        if categories == [.pdf] {
            items.append(contentsOf: [
                makeActionRecipe(.ocrToText, subtitle: "OCR → TXT+Clip", symbol: "text.viewfinder", cats: [.pdf]),
                makeToolRecipe(
                    id: "tool_compress_pdf", title: "Compress", subtitle: "Smaller PDF",
                    symbol: "arrow.down.right.and.arrow.up.left", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .compress },
                makeToolRecipe(
                    id: "tool_split_pdf", title: "Split Pages", subtitle: "1 per PDF",
                    symbol: "rectangle.split.2x1", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .splitAll },
                makeToolRecipe(
                    id: "tool_gray_pdf", title: "Grayscale", subtitle: "B&W PDF",
                    symbol: "circle.lefthalf.filled", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .grayscale },
                makeToolRecipe(
                    id: "tool_reverse_pdf", title: "Reverse", subtitle: "Flip Order",
                    symbol: "arrow.up.arrow.down", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .reversePages },
                makeToolRecipe(
                    id: "tool_rotate_pdf", title: "Rotate 90°", subtitle: "Clockwise",
                    symbol: "rotate.right", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .rotate; opts.pdfRotationDegrees = 90 },
                makeToolRecipe(
                    id: "tool_watermark_pdf", title: "Watermark", subtitle: "Stamp PDF",
                    symbol: "textformat", categories: [.pdf], toolMode: .pdfTools
                ) { opts, _ in opts.pdfAction = .watermark },
                makeToolRecipe(
                    id: "tool_strip_pdf", title: "Strip Info", subtitle: "Clean PDF",
                    symbol: "lock.shield.fill", categories: [.pdf], toolMode: .privacy
                ) { _, _ in }
            ])
            if urls.count > 1 {
                items.insert(
                    makeToolRecipe(
                        id: "tool_merge_pdf", title: "Merge PDFs", subtitle: "\(urls.count) files",
                        symbol: "doc.on.doc.fill", categories: [.pdf], toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .merge },
                    at: 0
                )
            }
        }

        if categories == [.video] || categories == [.audio] {
            items.append(contentsOf: [
                makeToolRecipe(
                    id: "tool_trim_media", title: "Trim 15s", subtitle: "0–15 sec",
                    symbol: "scissors", categories: [.video, .audio], toolMode: .mediaTools
                ) { opts, _ in
                    opts.mediaTrimEnabled = true; opts.mediaTrimStartSeconds = 0; opts.mediaTrimEndSeconds = 15
                },
                makeToolRecipe(
                    id: "tool_speed_2x", title: "Speed 2x", subtitle: "Double speed",
                    symbol: "gauge.with.needle", categories: [.video, .audio], toolMode: .mediaTools
                ) { opts, _ in opts.mediaSpeedMultiplier = 2.0 },
                makeToolRecipe(
                    id: "tool_strip_media", title: "Strip Meta", subtitle: "Clean tags",
                    symbol: "lock.shield.fill", categories: [.video, .audio], toolMode: .privacy
                ) { _, _ in }
            ])
            if categories == [.video] {
                items.append(makeToolRecipe(
                    id: "tool_vid_gif", title: "To GIF", subtitle: "Native Anim",
                    symbol: "photo.stack", categories: [.video], toolMode: .mediaTools
                ) { opts, _ in opts.videoFormat = .gif })
                items.append(makeToolRecipe(
                    id: "tool_vid_720p", title: "720p MP4", subtitle: "Compact HD",
                    symbol: "rectangle.compress.vertical", categories: [.video], toolMode: .mediaTools
                ) { opts, _ in opts.videoFormat = .mp4_720p })
                items.append(makeToolRecipe(
                    id: "tool_snapshot_vid", title: "Snapshot", subtitle: "Frame PNG",
                    symbol: "camera", categories: [.video], toolMode: .mediaTools
                ) { opts, _ in opts.videoFormat = .snapshotPNG })
            }
        }

        // Universal "Open in Editor" + "Inspect Metadata"
        items.append(ConversionRecipe(
            id: "tool_open_editor",
            title: "Open Editor",
            subtitle: "Full Workspace",
            systemImage: "slider.horizontal.3",
            sourceCategories: categories,
            engineID: "editor",
            toolMode: .convert,
            isLossy: false,
            supportsBatch: true,
            requiresEditor: true,
            disabledReason: nil,
            quickTarget: nil,
            actionKind: nil
        ))
        items.append(ConversionRecipe(
            id: "tool_inspect_meta",
            title: "Metadata",
            subtitle: "Inspect Tags",
            systemImage: "info.circle",
            sourceCategories: categories,
            engineID: "metadata_inspect",
            toolMode: .privacy,
            isLossy: false,
            supportsBatch: false,
            requiresEditor: true,
            disabledReason: nil,
            quickTarget: nil,
            actionKind: nil
        ))

        return items
    }

    private static func resolveActionRecipes(for urls: [URL], folder: FileCategory? = nil) -> [ConversionRecipe] {
        let cats = Set(urls.map { FileCategory.detect(for: $0) })

        // Reuse FileCategory keys for Actions sub-folders:
        // .image -> Share, .pdf -> Copy, .document -> Organize, .video -> System
        if let folder {
            switch folder {
            case .image: // Share folder
                return [
                    makeActionRecipe(.airdrop, subtitle: "Send Wireless", symbol: "antenna.radiowaves.left.and.right", cats: cats),
                    makeActionRecipe(.shareMenu, subtitle: "Share Sheet", symbol: "square.and.arrow.up", cats: cats),
                    makeActionRecipe(.float, subtitle: "Pin to Shelf", symbol: "pin.fill", cats: cats)
                ]
            case .pdf: // Copy folder
                return [
                    makeActionRecipe(.copyFiles, subtitle: "File Reference", symbol: "doc.on.doc", cats: cats),
                    makeActionRecipe(.copyPath, subtitle: "Full Path Text", symbol: "link", cats: cats),
                    makeActionRecipe(.copyName, subtitle: "Filename Only", symbol: "textformat", cats: cats),
                    makeActionRecipe(.copyFolder, subtitle: "Parent Folder", symbol: "folder", cats: cats),
                    makeActionRecipe(.copySHA256, subtitle: "Checksum Hash", symbol: "number.square", cats: cats),
                    makeActionRecipe(.copyBase64, subtitle: "Base64 Text", symbol: "chevron.left.forwardslash.chevron.right", cats: cats)
                ]
            case .document: // Organize folder
                return [
                    makeActionRecipe(.move, subtitle: "Pick Folder", symbol: "folder.badge.plus", cats: cats),
                    makeActionRecipe(.duplicate, subtitle: "Make Copy", symbol: "plus.square.on.square", cats: cats),
                    makeActionRecipe(.reveal, subtitle: "Show in Finder", symbol: "magnifyingglass", cats: cats),
                    makeActionRecipe(.trash, subtitle: "Move to Trash", symbol: "trash", cats: cats)
                ]
            case .video: // System folder
                return [
                    makeActionRecipe(.terminal, subtitle: "Open Folder", symbol: "terminal", cats: cats),
                    makeActionRecipe(.quickLook, subtitle: "Preview File", symbol: "eye", cats: cats),
                    makeActionRecipe(.getInfo, subtitle: "Inspect Tags", symbol: "info.circle", cats: cats)
                ]
            default:
                break
            }
        }

        // Root Actions Circle: 4 organized folders + quick AirDrop & Terminal direct slices
        return [
            folderRecipe(category: .image, title: "Share", subtitle: "AirDrop, Float...", symbol: "square.and.arrow.up", quickFallback: nil),
            folderRecipe(category: .pdf, title: "Copy", subtitle: "File, Path, Name", symbol: "doc.on.doc", quickFallback: nil),
            folderRecipe(category: .document, title: "Organize", subtitle: "Move, Copy, Trash", symbol: "folder.badge.gearshape", quickFallback: nil),
            folderRecipe(category: .video, title: "System", subtitle: "Terminal, Look...", symbol: "terminal", quickFallback: nil),
            makeActionRecipe(.airdrop, subtitle: "Quick Send", symbol: "antenna.radiowaves.left.and.right", cats: cats),
            makeActionRecipe(.terminal, subtitle: "Open Folder", symbol: "apple.terminal", cats: cats)
        ]
    }

    private static func makeActionRecipe(
        _ kind: FileActionKind,
        subtitle: String,
        symbol: String,
        cats: Set<FileCategory>
    ) -> ConversionRecipe {
        ConversionRecipe(
            id: "action_\(kind.rawValue)",
            title: kind.rawValue,
            subtitle: subtitle,
            systemImage: symbol,
            sourceCategories: cats,
            engineID: "file_action",
            toolMode: .convert,
            isLossy: false,
            supportsBatch: true,
            requiresEditor: false,
            disabledReason: nil,
            quickTarget: nil,
            actionKind: kind
        )
    }

    private static func makeToolRecipe(
        id: String,
        title: String,
        subtitle: String,
        symbol: String,
        categories: Set<FileCategory>,
        toolMode: ToolMode,
        configure: @escaping @Sendable (inout ConversionOptions, Int) -> Void
    ) -> ConversionRecipe {
        let target = QuickDropTarget(
            id: id,
            title: title,
            subtitle: subtitle,
            systemImage: symbol,
            toolMode: toolMode,
            configure: configure
        )
        return ConversionRecipe(
            id: id,
            title: title,
            subtitle: subtitle,
            systemImage: symbol,
            sourceCategories: categories,
            engineID: "quick_tool",
            toolMode: toolMode,
            isLossy: false,
            supportsBatch: true,
            requiresEditor: false,
            disabledReason: nil,
            quickTarget: target,
            actionKind: nil
        )
    }
}
