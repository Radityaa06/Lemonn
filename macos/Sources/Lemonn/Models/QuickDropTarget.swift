// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Foundation
import SwiftUI

struct QuickDropTarget: Identifiable, Equatable {
    let id: String
    let title: String
    let subtitle: String
    let systemImage: String
    let toolMode: ToolMode
    let configure: @Sendable (inout ConversionOptions, Int) -> Void

    static func == (lhs: QuickDropTarget, rhs: QuickDropTarget) -> Bool {
        lhs.id == rhs.id
    }

    static func targets(for urls: [URL]) -> [QuickDropTarget] {
        guard !urls.isEmpty else {
            return defaultTargets()
        }

        let categories = Set(urls.map { FileCategory.detect(for: $0) })
        let hasFFmpeg = ExternalTools.shared.ffmpegPath != nil
        let hasWebP = ExternalTools.shared.cwebpPath != nil || hasFFmpeg

        if categories.count == 1, let only = categories.first {
            switch only {
            case .image:
                var list: [QuickDropTarget] = [
                    QuickDropTarget(
                        id: "img_png", title: "PNG", subtitle: "Lossless",
                        systemImage: "photo", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .png },
                    QuickDropTarget(
                        id: "img_jpg", title: "JPEG", subtitle: "Compact",
                        systemImage: "photo.fill", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .jpeg; opts.imageQuality = 0.85 },
                    QuickDropTarget(
                        id: "img_heic", title: "HEIC", subtitle: "Apple Tiny",
                        systemImage: "sparkles", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .heic; opts.imageQuality = 0.82 },
                    QuickDropTarget(
                        id: "img_avif", title: "AVIF", subtitle: "Next-Gen",
                        systemImage: "bolt.fill", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .avif; opts.imageQuality = 0.78 },
                    QuickDropTarget(
                        id: "img_pdf", title: urls.count > 1 ? "1 PDF" : "PDF",
                        subtitle: urls.count > 1 ? "Combine" : "Page",
                        systemImage: "doc.richtext", toolMode: .convert
                    ) { opts, count in
                        opts.imageFormat = .pdf
                        opts.imageCombineToSinglePDF = count > 1
                    },
                    QuickDropTarget(
                        id: "img_tiff", title: "TIFF", subtitle: "Print",
                        systemImage: "printer", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .tiff },
                    QuickDropTarget(
                        id: "img_bmp", title: "BMP", subtitle: "Bitmap",
                        systemImage: "square.grid.3x3", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .bmp },
                    QuickDropTarget(
                        id: "img_gif", title: "GIF", subtitle: "Static GIF",
                        systemImage: "photo.stack", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .gif },
                    QuickDropTarget(
                        id: "img_jp2", title: "JP2", subtitle: "JPEG 2000",
                        systemImage: "camera.aperture", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .jp2; opts.imageQuality = 0.85 },
                    QuickDropTarget(
                        id: "img_icns", title: "ICNS", subtitle: "Mac Icon",
                        systemImage: "app.dashed", toolMode: .convert
                    ) { opts, _ in opts.imageFormat = .icns },
                    QuickDropTarget(
                        id: "img_privacy", title: "Strip EXIF", subtitle: "No GPS",
                        systemImage: "lock.shield.fill", toolMode: .privacy
                    ) { _, _ in }
                ]
                if hasWebP {
                    list.insert(
                        QuickDropTarget(
                            id: "img_webp", title: "WebP", subtitle: "Web Small",
                            systemImage: "globe", toolMode: .convert
                        ) { opts, _ in opts.imageFormat = .webp },
                        at: 3
                    )
                }
                return list

            case .pdf:
                var list: [QuickDropTarget] = [
                    QuickDropTarget(
                        id: "pdf_png", title: "To PNG", subtitle: "Pages",
                        systemImage: "photo.on.rectangle", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toImages; opts.pdfImageFormat = .png },
                    QuickDropTarget(
                        id: "pdf_jpg", title: "To JPEG", subtitle: "Pages",
                        systemImage: "photo", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toImages; opts.pdfImageFormat = .jpeg },
                    QuickDropTarget(
                        id: "pdf_heic", title: "To HEIC", subtitle: "Pages",
                        systemImage: "sparkles", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toImages; opts.pdfImageFormat = .heic },
                    QuickDropTarget(
                        id: "pdf_tiff", title: "To TIFF", subtitle: "Print Pages",
                        systemImage: "printer", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toImages; opts.pdfImageFormat = .tiff },
                    QuickDropTarget(
                        id: "pdf_bmp", title: "To BMP", subtitle: "Bitmap",
                        systemImage: "square.grid.3x3", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toImages; opts.pdfImageFormat = .bmp },
                    QuickDropTarget(
                        id: "pdf_txt", title: "To TXT", subtitle: "Extract Text",
                        systemImage: "text.alignleft", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toTXT },
                    QuickDropTarget(
                        id: "pdf_md", title: "To MD", subtitle: "Markdown",
                        systemImage: "doc.plaintext", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toMarkdown },
                    QuickDropTarget(
                        id: "pdf_html", title: "To HTML", subtitle: "Web Page",
                        systemImage: "chevron.left.forwardslash.chevron.right", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toHTML },
                    QuickDropTarget(
                        id: "pdf_rtf", title: "To RTF", subtitle: "Rich Text",
                        systemImage: "doc.text", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toRTF },
                    QuickDropTarget(
                        id: "pdf_docx", title: "To DOCX", subtitle: "Word Doc",
                        systemImage: "doc.text.fill", toolMode: .pdfTools
                    ) { opts, _ in opts.pdfAction = .toDOCX }
                ]
                if urls.count > 1 {
                    list.insert(
                        QuickDropTarget(
                            id: "pdf_merge", title: "Merge PDF", subtitle: "\(urls.count) files",
                            systemImage: "doc.on.doc.fill", toolMode: .pdfTools
                        ) { opts, _ in opts.pdfAction = .merge },
                        at: 0
                    )
                }
                return list

            case .document:
                let isPresentation = urls.contains { PresentationEngine.isPresentation($0) }
                if isPresentation {
                    return [
                        QuickDropTarget(
                            id: "ppt_pdf", title: "PDF", subtitle: "Slide Deck",
                            systemImage: "doc.richtext", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .pdf },
                        QuickDropTarget(
                            id: "ppt_png", title: "PNG Slides", subtitle: "HD Images ZIP",
                            systemImage: "photo.stack", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .slidesToPNG },
                        QuickDropTarget(
                            id: "ppt_docx", title: "DOCX", subtitle: "Word Doc",
                            systemImage: "doc.text.fill", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .docx },
                        QuickDropTarget(
                            id: "ppt_html", title: "HTML", subtitle: "Web Slides",
                            systemImage: "chevron.left.forwardslash.chevron.right", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .html },
                        QuickDropTarget(
                            id: "ppt_txt", title: "TXT", subtitle: "All Text",
                            systemImage: "text.alignleft", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .txt },
                        QuickDropTarget(
                            id: "ppt_notes", title: "Notes", subtitle: "Speaker MD",
                            systemImage: "note.text", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .speakerNotes },
                        QuickDropTarget(
                            id: "ppt_media", title: "Media ZIP", subtitle: "Extract Pics",
                            systemImage: "photo.on.rectangle.angled", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .extractMedia },
                        QuickDropTarget(
                            id: "ppt_rtf", title: "RTF", subtitle: "Rich Text",
                            systemImage: "doc.plaintext", toolMode: .convert
                        ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .rtf }
                    ]
                }
                return [
                    QuickDropTarget(
                        id: "doc_pdf", title: "PDF", subtitle: "Print Ready",
                        systemImage: "doc.richtext", toolMode: .convert
                    ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .pdf },
                    QuickDropTarget(
                        id: "doc_docx", title: "DOCX", subtitle: "Word",
                        systemImage: "doc.text.fill", toolMode: .convert
                    ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .docx },
                    QuickDropTarget(
                        id: "doc_html", title: "HTML", subtitle: "Web Page",
                        systemImage: "chevron.left.forwardslash.chevron.right", toolMode: .convert
                    ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .html },
                    QuickDropTarget(
                        id: "doc_rtf", title: "RTF", subtitle: "Rich Text",
                        systemImage: "doc.plaintext", toolMode: .convert
                    ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .rtf },
                    QuickDropTarget(
                        id: "doc_txt", title: "TXT", subtitle: "Plain Text",
                        systemImage: "text.alignleft", toolMode: .convert
                    ) { opts, _ in opts.slidesAction = .convert; opts.documentFormat = .txt }
                ]

            case .video:
                var list: [QuickDropTarget] = [
                    QuickDropTarget(
                        id: "vid_mp4", title: "MP4", subtitle: "H.264",
                        systemImage: "film", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .mp4H264 },
                    QuickDropTarget(
                        id: "vid_hevc", title: "HEVC", subtitle: "Smaller MP4",
                        systemImage: "film.stack", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .mp4HEVC },
                    QuickDropTarget(
                        id: "vid_1080p", title: "1080p", subtitle: "Full HD MP4",
                        systemImage: "tv", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .mp4_1080p },
                    QuickDropTarget(
                        id: "vid_720p", title: "720p", subtitle: "Compact MP4",
                        systemImage: "rectangle.compress.vertical", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .mp4_720p },
                    QuickDropTarget(
                        id: "vid_gif", title: "GIF", subtitle: "Animated",
                        systemImage: "photo.stack", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .gif },
                    QuickDropTarget(
                        id: "vid_mov", title: "MOV", subtitle: "QuickTime",
                        systemImage: "video", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .mov },
                    QuickDropTarget(
                        id: "vid_m4a", title: "Audio M4A", subtitle: "Extract",
                        systemImage: "waveform", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .extractM4A },
                    QuickDropTarget(
                        id: "vid_wav", title: "Audio WAV", subtitle: "Uncompressed",
                        systemImage: "waveform.path", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .extractWAV },
                    QuickDropTarget(
                        id: "vid_snap", title: "Snapshot", subtitle: "Frame PNG",
                        systemImage: "camera", toolMode: .convert
                    ) { opts, _ in opts.videoFormat = .snapshotPNG }
                ]
                if hasFFmpeg {
                    list.append(
                        QuickDropTarget(
                            id: "vid_webm", title: "WebM", subtitle: "Web Video",
                            systemImage: "globe", toolMode: .convert
                        ) { opts, _ in opts.videoFormat = .webm }
                    )
                }
                return list

            case .audio:
                var list: [QuickDropTarget] = [
                    QuickDropTarget(
                        id: "aud_m4a", title: "M4A", subtitle: "AAC",
                        systemImage: "waveform", toolMode: .convert
                    ) { opts, _ in opts.audioFormat = .m4a },
                    QuickDropTarget(
                        id: "aud_wav", title: "WAV", subtitle: "Lossless",
                        systemImage: "waveform.path", toolMode: .convert
                    ) { opts, _ in opts.audioFormat = .wav },
                    QuickDropTarget(
                        id: "aud_aiff", title: "AIFF", subtitle: "Apple PCM",
                        systemImage: "hifispeaker", toolMode: .convert
                    ) { opts, _ in opts.audioFormat = .aiff },
                    QuickDropTarget(
                        id: "aud_caf", title: "CAF", subtitle: "Core Audio",
                        systemImage: "music.note", toolMode: .convert
                    ) { opts, _ in opts.audioFormat = .caf }
                ]
                if hasFFmpeg {
                    list.insert(
                        QuickDropTarget(
                            id: "aud_mp3", title: "MP3", subtitle: "Universal",
                            systemImage: "headphones", toolMode: .convert
                        ) { opts, _ in opts.audioFormat = .mp3 },
                        at: 1
                    )
                    list.append(
                        QuickDropTarget(
                            id: "aud_flac", title: "FLAC", subtitle: "Hi-Res",
                            systemImage: "opticaldisc", toolMode: .convert
                        ) { opts, _ in opts.audioFormat = .flac }
                    )
                }
                return list

            case .archive:
                return [
                    QuickDropTarget(
                        id: "arc_extract", title: "Extract", subtitle: "Unpack Here",
                        systemImage: "archivebox.fill", toolMode: .archive
                    ) { opts, _ in opts.archiveAction = .extract },
                    QuickDropTarget(
                        id: "arc_zip", title: "ZIP", subtitle: "Re-pack",
                        systemImage: "doc.zipper", toolMode: .archive
                    ) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .zip }
                ]

            case .other:
                break
            }
        }

        // Mixed or folder or unknown files
        var mixed: [QuickDropTarget] = [
            QuickDropTarget(
                id: "mix_zip", title: "ZIP", subtitle: "Compress",
                systemImage: "doc.zipper", toolMode: .archive
            ) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .zip },
            QuickDropTarget(
                id: "mix_targz", title: "TAR.GZ", subtitle: "Gzip Tar",
                systemImage: "archivebox", toolMode: .archive
            ) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .tarGz },
            QuickDropTarget(
                id: "mix_privacy", title: "Strip Meta", subtitle: "Clean Privacy",
                systemImage: "lock.shield.fill", toolMode: .privacy
            ) { _, _ in }
        ]
        if urls.allSatisfy({ FileCategory.detect(for: $0) == .image || FileCategory.detect(for: $0) == .pdf }) {
            mixed.insert(
                QuickDropTarget(
                    id: "mix_pdf", title: "To PDF", subtitle: "Convert",
                    systemImage: "doc.richtext", toolMode: .convert
                ) { opts, count in
                    opts.imageFormat = .pdf
                    opts.imageCombineToSinglePDF = count > 1
                },
                at: 0
            )
        }
        return mixed
    }

    static func defaultTargets() -> [QuickDropTarget] {
        [
            QuickDropTarget(
                id: "def_png", title: "PNG", subtitle: "Images",
                systemImage: "photo", toolMode: .convert
            ) { opts, _ in opts.imageFormat = .png },
            QuickDropTarget(
                id: "def_jpg", title: "JPEG", subtitle: "Images",
                systemImage: "photo.fill", toolMode: .convert
            ) { opts, _ in opts.imageFormat = .jpeg },
            QuickDropTarget(
                id: "def_pdf", title: "PDF", subtitle: "Docs/Images",
                systemImage: "doc.richtext", toolMode: .convert
            ) { opts, count in
                opts.imageFormat = .pdf
                opts.imageCombineToSinglePDF = count > 1
                opts.documentFormat = .pdf
            },
            QuickDropTarget(
                id: "def_mp4", title: "MP4", subtitle: "Video",
                systemImage: "film", toolMode: .convert
            ) { opts, _ in opts.videoFormat = .mp4H264 },
            QuickDropTarget(
                id: "def_zip", title: "ZIP", subtitle: "Archive",
                systemImage: "doc.zipper", toolMode: .archive
            ) { opts, _ in opts.archiveAction = .compress; opts.archiveFormat = .zip },
            QuickDropTarget(
                id: "def_privacy", title: "Strip Meta", subtitle: "Privacy",
                systemImage: "lock.shield.fill", toolMode: .privacy
            ) { _, _ in }
        ]
    }
}
