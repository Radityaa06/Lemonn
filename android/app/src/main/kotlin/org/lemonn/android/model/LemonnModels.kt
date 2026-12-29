// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.model

import android.net.Uri
import kotlinx.serialization.Serializable

enum class CircleMode(val label: String) {
    CONVERT("Convert"),
    TOOLS("Tools"),
    ACTIONS("Actions"),
}

enum class BottomTab(val label: String) {
    CIRCLE("Circle"),
    HISTORY("History"),
    SETTINGS("Settings"),
}

enum class FileCategory(val label: String) {
    IMAGE("Image"),
    PDF("PDF"),
    AUDIO("Audio"),
    VIDEO("Video"),
    ARCHIVE("Archive"),
    DOCUMENT("Document"),
    OTHER("File"),
}

enum class SliceAction {
    // Convert
    TO_PNG,
    TO_JPG,
    TO_WEBP,
    TO_PDF,
    TO_ZIP,
    TO_MP4,
    TO_MP4_480P,
    TO_MP4_720P,
    TO_MP4_1080P,
    TO_M4A,
    TO_WAV,
    PDF_TO_PNG,
    PDF_TO_JPG,
    PDF_COMPRESS,
    PDF_ROTATE_90,
    DOC_TO_PDF,
    DOC_TO_TXT,
    DOC_TO_HTML,

    // Tools
    STRIP_METADATA,
    READ_QR,
    OCR_TEXT,
    IMAGE_GRAYSCALE,
    IMAGE_ROTATE_90,
    IMAGE_COMPRESS_200KB,
    VIDEO_MUTE,
    VIDEO_SNAPSHOT,
    VIDEO_TRIM_15S,
    AUDIO_TRIM_30S,
    PDF_TO_GRAY_PDF,
    DOC_COPY_TEXT,
    DOC_STATS,
    ZIP_LIST,
    ZIP_EXTRACT,

    // Actions
    SHA256,
    COPY_BASE64,
    COPY_NAME,
    FILE_INFO,
    DIRECT_SHARE,
    DIRECT_OPEN,
}

enum class SliceSubfolder(val label: String) {
    IMAGES("Images"),
    PDF("PDF"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCS("Docs"),
    ARCHIVE("Archive"),
}

data class SliceSpec(
    val id: String,
    val label: String,
    val actionLabel: String = "",
    val enabled: Boolean = false,
    val action: SliceAction? = null,
    val subfolder: SliceSubfolder? = null,
)

data class PickedFileInfo(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: FileCategory,
) {
    val typeBadge: String
        get() {
            val ext = displayName.substringAfterLast('.', "").uppercase()
            return if (ext.isNotEmpty() && ext.length <= 5) "$ext ${category.label.lowercase()}" else category.label
        }

    val formattedSize: String
        get() = formatFileSize(sizeBytes)
}

data class ResultInfo(
    val outputName: String,
    val outputSizeBytes: Long,
    val savedLocation: String,
    val checkPassed: Boolean,
    val checkLabel: String,
    val outputUri: Uri? = null,
    val outputMimeType: String? = null,
    val textPayload: String? = null,
    val textPayloadLabel: String? = null,
    val errorMessage: String? = null,
) {
    val formattedSize: String
        get() = formatFileSize(outputSizeBytes)
}

@Serializable
data class HistoryEntry(
    val id: String,
    val outputName: String,
    val summary: String,
    val timestampMillis: Long,
    val outputUriString: String? = null,
    val outputMimeType: String? = null,
    val sizeBytes: Long = 0L,
    val checkPassed: Boolean = true,
    val savedLocation: String = "Downloads/Lemonn",
)

data class LemonnSettings(
    val hasCompletedIntro: Boolean = false,
    val hasCompletedTour: Boolean = false,
    val hasSentWelcomeNotification: Boolean = false,
    val lastSeenVersionCode: Long = -1L,
    val lastSeenUpdateTimeMs: Long = 0L,
    val outputTreeUri: String? = null,
    val outputFolderLabel: String = "Downloads/Lemonn",
    val replaceOriginal: Boolean = false,
    val keepHistory: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
)

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return if (unitIdx == 0) "${value.toInt()} ${units[unitIdx]}"
    else String.format(java.util.Locale.US, "%.1f %s", value, units[unitIdx])
}

/**
 * Full 6-slice catalog tailored for Android mobile.
 * Every enabled slice corresponds to a real, implemented, offline-verified engine.
 */
object SliceCatalog {
    private fun emptySlot(mode: CircleMode, idx: Int) = SliceSpec(
        id = "${mode.name.lowercase()}_slot_$idx",
        label = "—",
        actionLabel = "",
        enabled = false,
        action = null,
    )

    fun slicesFor(
        mode: CircleMode,
        file: PickedFileInfo?,
        subfolder: SliceSubfolder? = null,
    ): List<SliceSpec> = slicesForCategory(mode, file?.category, subfolder)

    fun slicesForCategory(
        mode: CircleMode,
        cat: FileCategory?,
        subfolder: SliceSubfolder? = null,
    ): List<SliceSpec> {
        return when (mode) {
            CircleMode.CONVERT -> when {
                subfolder == SliceSubfolder.IMAGES -> listOf(
                    SliceSpec("img_png", "PNG", "Convert to PNG", true, SliceAction.TO_PNG),
                    SliceSpec("img_jpg", "JPG", "Convert to JPG", true, SliceAction.TO_JPG),
                    SliceSpec("img_webp", "WebP", "Convert to WebP", true, SliceAction.TO_WEBP),
                    SliceSpec("img_pdf", "PDF", "Convert to PDF", true, SliceAction.TO_PDF),
                    SliceSpec("img_200kb", "≤200KB", "Compress JPG ≤200KB", true, SliceAction.IMAGE_COMPRESS_200KB),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.PDF -> listOf(
                    SliceSpec("pdf_png", "To PNG", "Render PDF pages (PNG)", true, SliceAction.PDF_TO_PNG),
                    SliceSpec("pdf_jpg", "To JPG", "Render PDF pages (JPG)", true, SliceAction.PDF_TO_JPG),
                    SliceSpec("pdf_gray", "B&W PDF", "Grayscale PDF", true, SliceAction.PDF_TO_GRAY_PDF),
                    SliceSpec("pdf_cmp", "Compress", "Smaller PDF", true, SliceAction.PDF_COMPRESS),
                    SliceSpec("pdf_rot", "Rotate", "Rotate PDF 90°", true, SliceAction.PDF_ROTATE_90),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.VIDEO -> listOf(
                    SliceSpec("vid_mp4", "MP4", "Convert to MP4", true, SliceAction.TO_MP4),
                    SliceSpec("vid_720p", "720p", "Shrink to 720p MP4", true, SliceAction.TO_MP4_720P),
                    SliceSpec("vid_1080p", "1080p", "Convert to 1080p MP4", true, SliceAction.TO_MP4_1080P),
                    SliceSpec("aud_m4a", "M4A", "Extract audio (M4A)", true, SliceAction.TO_M4A),
                    SliceSpec("vid_mute", "Mute", "Remove audio track", true, SliceAction.VIDEO_MUTE),
                    SliceSpec("vid_snap", "Snap", "Extract frame PNG", true, SliceAction.VIDEO_SNAPSHOT),
                )
                subfolder == SliceSubfolder.AUDIO -> listOf(
                    SliceSpec("aud_m4a", "M4A", "Convert to M4A", true, SliceAction.TO_M4A),
                    SliceSpec("aud_wav", "WAV", "Lossless PCM WAV", true, SliceAction.TO_WAV),
                    SliceSpec("aud_trim", "Trim 30s", "First 30s clip (M4A)", true, SliceAction.AUDIO_TRIM_30S),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("aud_info", "Info", "Inspect audio details", true, SliceAction.FILE_INFO),
                    SliceSpec("aud_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                )
                subfolder == SliceSubfolder.DOCS -> listOf(
                    SliceSpec("doc_pdf", "To PDF", "Convert text to PDF", true, SliceAction.DOC_TO_PDF),
                    SliceSpec("doc_txt", "To TXT", "Clean plain text", true, SliceAction.DOC_TO_TXT),
                    SliceSpec("doc_html", "To HTML", "Styled web page", true, SliceAction.DOC_TO_HTML),
                    SliceSpec("doc_copy", "Text", "Extract readable text", true, SliceAction.DOC_COPY_TEXT),
                    SliceSpec("doc_stats", "Stats", "Word & line count", true, SliceAction.DOC_STATS),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.ARCHIVE -> listOf(
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("zip_ext", "Unzip", "Extract ZIP safely", true, SliceAction.ZIP_EXTRACT),
                    SliceSpec("zip_list", "List ZIP", "Inspect archive files", true, SliceAction.ZIP_LIST),
                    SliceSpec("zip_info", "Info", "Inspect archive details", true, SliceAction.FILE_INFO),
                    SliceSpec("zip_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                    SliceSpec("zip_share", "Share", "Share via Android", true, SliceAction.DIRECT_SHARE),
                )
                cat == null -> listOf(
                    SliceSpec("fld_images", "Images", "PNG, JPG, WebP, PDF", true, subfolder = SliceSubfolder.IMAGES),
                    SliceSpec("fld_pdf", "PDF", "PNG, JPG, B&W, Shrink", true, subfolder = SliceSubfolder.PDF),
                    SliceSpec("fld_video", "Video", "MP4, 720p, 1080p", true, subfolder = SliceSubfolder.VIDEO),
                    SliceSpec("fld_audio", "Audio", "M4A, WAV, Trim 30s", true, subfolder = SliceSubfolder.AUDIO),
                    SliceSpec("fld_docs", "Docs", "PDF, TXT, HTML, Stats", true, subfolder = SliceSubfolder.DOCS),
                    SliceSpec("fld_archive", "ZIP", "ZIP, Unzip, List ZIP", true, subfolder = SliceSubfolder.ARCHIVE),
                )
                cat == FileCategory.IMAGE -> listOf(
                    SliceSpec("img_png", "PNG", "Convert to PNG", true, SliceAction.TO_PNG),
                    SliceSpec("img_jpg", "JPG", "Convert to JPG", true, SliceAction.TO_JPG),
                    SliceSpec("img_webp", "WebP", "Convert to WebP", true, SliceAction.TO_WEBP),
                    SliceSpec("img_pdf", "PDF", "Convert to PDF", true, SliceAction.TO_PDF),
                    SliceSpec("img_200kb", "≤200KB", "Compress JPG ≤200KB", true, SliceAction.IMAGE_COMPRESS_200KB),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                cat == FileCategory.PDF -> listOf(
                    SliceSpec("pdf_png", "To PNG", "Render PDF pages (PNG)", true, SliceAction.PDF_TO_PNG),
                    SliceSpec("pdf_jpg", "To JPG", "Render PDF pages (JPG)", true, SliceAction.PDF_TO_JPG),
                    SliceSpec("pdf_gray", "B&W PDF", "Grayscale PDF", true, SliceAction.PDF_TO_GRAY_PDF),
                    SliceSpec("pdf_cmp", "Compress", "Smaller PDF", true, SliceAction.PDF_COMPRESS),
                    SliceSpec("pdf_rot", "Rotate", "Rotate PDF 90°", true, SliceAction.PDF_ROTATE_90),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                cat == FileCategory.VIDEO -> listOf(
                    SliceSpec("vid_mp4", "MP4", "Convert to MP4", true, SliceAction.TO_MP4),
                    SliceSpec("vid_720p", "720p", "Shrink to 720p MP4", true, SliceAction.TO_MP4_720P),
                    SliceSpec("vid_1080p", "1080p", "Convert to 1080p MP4", true, SliceAction.TO_MP4_1080P),
                    SliceSpec("aud_m4a", "M4A", "Extract audio (M4A)", true, SliceAction.TO_M4A),
                    SliceSpec("vid_mute", "Mute", "Remove audio track", true, SliceAction.VIDEO_MUTE),
                    SliceSpec("vid_snap", "Snap", "Extract frame PNG", true, SliceAction.VIDEO_SNAPSHOT),
                )
                cat == FileCategory.AUDIO -> listOf(
                    SliceSpec("aud_m4a", "M4A", "Convert to M4A", true, SliceAction.TO_M4A),
                    SliceSpec("aud_wav", "WAV", "Lossless PCM WAV", true, SliceAction.TO_WAV),
                    SliceSpec("aud_trim", "Trim 30s", "First 30s clip (M4A)", true, SliceAction.AUDIO_TRIM_30S),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("aud_info", "Info", "Inspect audio details", true, SliceAction.FILE_INFO),
                    SliceSpec("aud_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                )
                cat == FileCategory.DOCUMENT -> listOf(
                    SliceSpec("doc_pdf", "To PDF", "Convert text to PDF", true, SliceAction.DOC_TO_PDF),
                    SliceSpec("doc_txt", "To TXT", "Clean plain text", true, SliceAction.DOC_TO_TXT),
                    SliceSpec("doc_html", "To HTML", "Styled web page", true, SliceAction.DOC_TO_HTML),
                    SliceSpec("doc_copy", "Text", "Extract readable text", true, SliceAction.DOC_COPY_TEXT),
                    SliceSpec("doc_stats", "Stats", "Word & line count", true, SliceAction.DOC_STATS),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                cat == FileCategory.ARCHIVE -> listOf(
                    SliceSpec("zip_ext", "Unzip", "Extract ZIP safely", true, SliceAction.ZIP_EXTRACT),
                    SliceSpec("zip_list", "List ZIP", "Inspect archive files", true, SliceAction.ZIP_LIST),
                    SliceSpec("any_zip", "ZIP", "Re-zip archive", true, SliceAction.TO_ZIP),
                    SliceSpec("zip_info", "Info", "Inspect archive details", true, SliceAction.FILE_INFO),
                    SliceSpec("zip_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                    SliceSpec("zip_share", "Share", "Share via Android", true, SliceAction.DIRECT_SHARE),
                )
                else -> listOf(
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("oth_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                    SliceSpec("oth_info", "Info", "Inspect file details", true, SliceAction.FILE_INFO),
                    SliceSpec("oth_share", "Share", "Share via Android", true, SliceAction.DIRECT_SHARE),
                    SliceSpec("oth_open", "Open", "Open with app", true, SliceAction.DIRECT_OPEN),
                    SliceSpec("oth_name", "Name", "Copy file name", true, SliceAction.COPY_NAME),
                )
            }

            CircleMode.TOOLS -> when {
                subfolder == SliceSubfolder.IMAGES || cat == FileCategory.IMAGE -> listOf(
                    SliceSpec("tool_strip", "Strip", "Strip EXIF metadata", true, SliceAction.STRIP_METADATA),
                    SliceSpec("tool_qr", "QR", "Read QR code", true, SliceAction.READ_QR),
                    SliceSpec("tool_ocr", "OCR", "Recognize text", true, SliceAction.OCR_TEXT),
                    SliceSpec("tool_gray", "Gray", "Convert to Grayscale", true, SliceAction.IMAGE_GRAYSCALE),
                    SliceSpec("tool_rot", "Rotate", "Rotate 90° clockwise", true, SliceAction.IMAGE_ROTATE_90),
                    SliceSpec("tool_cmp", "≤200KB", "Compress JPG ≤200KB", true, SliceAction.IMAGE_COMPRESS_200KB),
                )
                subfolder == SliceSubfolder.VIDEO || cat == FileCategory.VIDEO -> listOf(
                    SliceSpec("tool_mute", "Mute", "Remove video audio", true, SliceAction.VIDEO_MUTE),
                    SliceSpec("tool_snap", "Snap", "Extract frame PNG", true, SliceAction.VIDEO_SNAPSHOT),
                    SliceSpec("tool_720p", "720p", "Shrink to 720p", true, SliceAction.TO_MP4_720P),
                    SliceSpec("tool_480p", "480p", "Compact 480p MP4", true, SliceAction.TO_MP4_480P),
                    SliceSpec("tool_trim15", "Trim 15s", "First 15s clip", true, SliceAction.VIDEO_TRIM_15S),
                    SliceSpec("tool_m4a", "Audio", "Extract audio M4A", true, SliceAction.TO_M4A),
                )
                subfolder == SliceSubfolder.PDF || cat == FileCategory.PDF -> listOf(
                    SliceSpec("tool_pdf_png", "To PNG", "Export pages as PNG", true, SliceAction.PDF_TO_PNG),
                    SliceSpec("tool_pdf_jpg", "To JPG", "Export pages as JPG", true, SliceAction.PDF_TO_JPG),
                    SliceSpec("tool_pdf_gray", "B&W PDF", "Grayscale PDF", true, SliceAction.PDF_TO_GRAY_PDF),
                    SliceSpec("tool_pdf_cmp", "Compress", "Smaller PDF", true, SliceAction.PDF_COMPRESS),
                    SliceSpec("tool_pdf_rot", "Rotate", "Rotate PDF 90°", true, SliceAction.PDF_ROTATE_90),
                    SliceSpec("tool_pdf_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.AUDIO || cat == FileCategory.AUDIO -> listOf(
                    SliceSpec("tool_aud_m4a", "M4A", "Convert to M4A", true, SliceAction.TO_M4A),
                    SliceSpec("tool_aud_wav", "WAV", "Lossless PCM WAV", true, SliceAction.TO_WAV),
                    SliceSpec("tool_aud_trim", "Trim 30s", "First 30s clip", true, SliceAction.AUDIO_TRIM_30S),
                    SliceSpec("tool_aud_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("tool_aud_info", "Info", "Inspect audio details", true, SliceAction.FILE_INFO),
                    SliceSpec("tool_aud_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                )
                subfolder == SliceSubfolder.DOCS || cat == FileCategory.DOCUMENT -> listOf(
                    SliceSpec("tool_doc_pdf", "To PDF", "Convert text to PDF", true, SliceAction.DOC_TO_PDF),
                    SliceSpec("tool_doc_txt", "To TXT", "Clean plain text", true, SliceAction.DOC_TO_TXT),
                    SliceSpec("tool_doc_html", "To HTML", "Styled web page", true, SliceAction.DOC_TO_HTML),
                    SliceSpec("tool_doc_copy", "Text", "Extract readable text", true, SliceAction.DOC_COPY_TEXT),
                    SliceSpec("tool_doc_stats", "Stats", "Word & line count", true, SliceAction.DOC_STATS),
                    SliceSpec("tool_doc_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.ARCHIVE || cat == FileCategory.ARCHIVE -> listOf(
                    SliceSpec("tool_zip_ext", "Unzip", "Extract ZIP safely", true, SliceAction.ZIP_EXTRACT),
                    SliceSpec("tool_zip_list", "List ZIP", "Inspect archive files", true, SliceAction.ZIP_LIST),
                    SliceSpec("tool_zip_new", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("tool_zip_info", "Info", "Inspect archive details", true, SliceAction.FILE_INFO),
                    SliceSpec("tool_zip_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                    SliceSpec("tool_zip_share", "Share", "Share via Android", true, SliceAction.DIRECT_SHARE),
                )
                cat == null -> listOf(
                    SliceSpec("tfld_images", "Images", "Strip, QR, OCR, Gray", true, subfolder = SliceSubfolder.IMAGES),
                    SliceSpec("tfld_video", "Video", "Mute, Snap, 480p, Trim", true, subfolder = SliceSubfolder.VIDEO),
                    SliceSpec("tfld_pdf", "PDF", "PNG, JPG, Compress", true, subfolder = SliceSubfolder.PDF),
                    SliceSpec("tfld_audio", "Audio", "M4A, WAV, Trim 30s", true, subfolder = SliceSubfolder.AUDIO),
                    SliceSpec("tfld_docs", "Docs", "PDF, TXT, HTML, Stats", true, subfolder = SliceSubfolder.DOCS),
                    SliceSpec("tfld_zip", "ZIP", "Unzip, List, Hash", true, subfolder = SliceSubfolder.ARCHIVE),
                )
                else -> List(6) { idx -> emptySlot(mode, idx) }
            }

            CircleMode.ACTIONS -> listOf(
                SliceSpec("act_sha256", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                SliceSpec("act_info", "Info", "Inspect file details", true, SliceAction.FILE_INFO),
                SliceSpec("act_name", "Name", "Copy file name", true, SliceAction.COPY_NAME),
                SliceSpec("act_b64", "Base64", "Copy Base64 (≤512KB)", true, SliceAction.COPY_BASE64),
                SliceSpec("act_share", "Share", "Share via Android", true, SliceAction.DIRECT_SHARE),
                SliceSpec("act_open", "Open", "Open with app", true, SliceAction.DIRECT_OPEN),
            )
        }
    }

    fun emptyHintFor(mode: CircleMode): String = when (mode) {
        CircleMode.CONVERT -> "Tap a category to see all formats, or choose a file."
        CircleMode.TOOLS -> "Open any tool category — or choose a file."
        CircleMode.ACTIONS -> "Hash, inspect, copy, share, or open locally."
    }

    fun mimeFilterFor(mode: CircleMode, action: SliceAction?): Array<String> = when (action) {
        SliceAction.TO_PNG,
        SliceAction.TO_JPG,
        SliceAction.TO_WEBP,
        SliceAction.TO_PDF,
        SliceAction.STRIP_METADATA,
        SliceAction.READ_QR,
        SliceAction.OCR_TEXT,
        SliceAction.IMAGE_GRAYSCALE,
        SliceAction.IMAGE_ROTATE_90,
        SliceAction.IMAGE_COMPRESS_200KB -> arrayOf("image/*")
        SliceAction.PDF_TO_PNG,
        SliceAction.PDF_TO_JPG,
        SliceAction.PDF_TO_GRAY_PDF,
        SliceAction.PDF_COMPRESS,
        SliceAction.PDF_ROTATE_90 -> arrayOf("application/pdf")
        SliceAction.TO_MP4,
        SliceAction.TO_MP4_480P,
        SliceAction.TO_MP4_720P,
        SliceAction.TO_MP4_1080P,
        SliceAction.VIDEO_MUTE,
        SliceAction.VIDEO_SNAPSHOT,
        SliceAction.VIDEO_TRIM_15S -> arrayOf("video/*")
        SliceAction.TO_M4A,
        SliceAction.TO_WAV,
        SliceAction.AUDIO_TRIM_30S -> arrayOf("audio/*", "video/*")
        SliceAction.DOC_TO_PDF,
        SliceAction.DOC_TO_TXT,
        SliceAction.DOC_TO_HTML,
        SliceAction.DOC_COPY_TEXT,
        SliceAction.DOC_STATS -> arrayOf("text/*")
        SliceAction.ZIP_LIST,
        SliceAction.ZIP_EXTRACT -> arrayOf("application/zip", "application/x-zip-compressed")
        else -> arrayOf("*/*")
    }
}
