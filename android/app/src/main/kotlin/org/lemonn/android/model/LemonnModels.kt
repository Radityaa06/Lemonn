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
    // Convert (pure format / resolution / container changes)
    TO_PNG,
    TO_JPG,
    TO_WEBP,
    TO_WEBP_LOSSLESS,
    TO_BMP,
    TO_PDF,
    VIDEO_TO_GIF,
    TO_ZIP,
    TO_GZIP,
    GUNZIP,
    TO_TAR,
    TO_TGZ,
    TO_MP4,
    TO_MP4_480P,
    TO_MP4_720P,
    TO_MP4_1080P,
    TO_M4A,
    TO_WAV,
    TO_WAV_MONO,
    TO_AIFF,
    TO_PCM,
    PDF_TO_PNG,
    PDF_TO_JPG,
    PDF_TO_WEBP,
    PDF_TO_LONG_PNG,
    PDF_TO_GRAY_PDF,
    DOC_TO_PDF,
    DOC_TO_TXT,
    DOC_TO_HTML,
    DOC_TO_MD,
    DOC_TO_CSV,

    // Tools (clean, enhance, edit, scan, shrink, inspect, audit)
    STRIP_METADATA,
    IMAGE_REMOVE_BG,
    IMAGE_EDIT,
    READ_QR,
    QR_GENERATE,
    OCR_TEXT,
    OCR_TO_PDF,
    OCR_TO_DOCX,
    PDF_TO_DOCX,
    ID_CARD_PDF,
    DOC_SCAN,
    IMAGE_GRAYSCALE,
    IMAGE_ROTATE_90,
    IMAGE_COMPRESS_200KB,
    VIDEO_COMPRESS_MB,
    VIDEO_MUTE,
    VIDEO_SNAPSHOT,
    VIDEO_TRIM_CUSTOM,
    VIDEO_TRIM_15S,
    VIDEO_TRIM_30S,
    VIDEO_ROTATE_90,
    VIDEO_GRAYSCALE,
    VIDEO_SPEED_2X,
    AUDIO_STUDIO,
    AUDIO_TRIM_CUSTOM,
    AUDIO_TRIM_15S,
    AUDIO_TRIM_30S,
    AUDIO_TRIM_60S,
    AUDIO_REVERSE,
    PDF_COMPRESS,
    PDF_ROTATE_90,
    PDF_INVERT,
    PDF_MANAGE_PAGES,
    PDF_MERGE,
    PDF_WATERMARK,
    PDF_ESIGN,
    PDF_FIRST_PAGE,
    PDF_REVERSE,
    PDF_OCR_TEXT,
    DOC_COPY_TEXT,
    DOC_STATS,
    DOC_CLEAN_SPACES,
    DOC_SORT_LINES,
    DOC_DEDUP_LINES,
    DOC_UPPERCASE,
    JSON_PRETTY,
    JSON_MINIFY,
    JSON_TO_CSV,
    CSV_TO_JSON,
    JSON_TO_YAML,
    VAULT,
    FIND_DUPLICATES,
    ZIP_EXTRACT,
    ZIP_LIST,
    ZIP_AUDIT,
    ZIP_ENCRYPT,
    ZIP_DECRYPT,
    TAR_LIST,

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
    val inputSizeBytes: Long? = null,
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
    val actionName: String? = null,
)

@Serializable
data class LemonnPreset(
    val id: String,
    val label: String,
    val actionName: String,
    val targetBytes: Long? = null,
)

data class BatchProgress(
    val current: Int,
    val total: Int,
    val currentName: String,
)

object PresetDefaults {
    val initial: List<LemonnPreset> = listOf(
        LemonnPreset("preset_jpg_200kb", "JPG ≤200KB", SliceAction.IMAGE_COMPRESS_200KB.name, 200L * 1024L),
        LemonnPreset("preset_strip", "Strip EXIF", SliceAction.STRIP_METADATA.name, null),
        LemonnPreset("preset_png", "To PNG", SliceAction.TO_PNG.name, null),
        LemonnPreset("preset_pdf_png", "PDF → PNG", SliceAction.PDF_TO_PNG.name, null),
    )
}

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
    val languageCode: String = "en",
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
                subfolder == SliceSubfolder.IMAGES || cat == FileCategory.IMAGE -> listOf(
                    SliceSpec("img_png", "PNG", "Convert to PNG", true, SliceAction.TO_PNG),
                    SliceSpec("img_jpg", "JPG", "Convert to JPG", true, SliceAction.TO_JPG),
                    SliceSpec("img_webp", "WebP", "Convert to WebP", true, SliceAction.TO_WEBP),
                    SliceSpec("img_webpl", "WebP HQ", "Lossless WebP", true, SliceAction.TO_WEBP_LOSSLESS),
                    SliceSpec("img_bmp", "BMP", "Uncompressed BMP", true, SliceAction.TO_BMP),
                    SliceSpec("img_pdf", "PDF", "Convert to PDF", true, SliceAction.TO_PDF),
                )
                subfolder == SliceSubfolder.PDF || cat == FileCategory.PDF -> listOf(
                    SliceSpec("pdf_png", "To PNG", "Render pages (PNG)", true, SliceAction.PDF_TO_PNG),
                    SliceSpec("pdf_jpg", "To JPG", "Render pages (JPG)", true, SliceAction.PDF_TO_JPG),
                    SliceSpec("pdf_webp", "To WebP", "Render pages (WebP)", true, SliceAction.PDF_TO_WEBP),
                    SliceSpec("pdf_long", "Long PNG", "Stitch pages tall", true, SliceAction.PDF_TO_LONG_PNG),
                    SliceSpec("pdf_gray", "B&W PDF", "Grayscale PDF", true, SliceAction.PDF_TO_GRAY_PDF),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.VIDEO || cat == FileCategory.VIDEO -> listOf(
                    SliceSpec("vid_mp4", "MP4", "Standard MP4", true, SliceAction.TO_MP4),
                    SliceSpec("vid_1080p", "1080p", "Full HD 1080p MP4", true, SliceAction.TO_MP4_1080P),
                    SliceSpec("vid_720p", "720p", "HD 720p MP4", true, SliceAction.TO_MP4_720P),
                    SliceSpec("vid_gif", "To GIF", "Animated looping GIF", true, SliceAction.VIDEO_TO_GIF),
                    SliceSpec("vid_m4a", "To M4A", "Extract audio (M4A)", true, SliceAction.TO_M4A),
                    SliceSpec("vid_wav", "To WAV", "Extract audio (WAV)", true, SliceAction.TO_WAV),
                )
                subfolder == SliceSubfolder.AUDIO || cat == FileCategory.AUDIO -> listOf(
                    SliceSpec("aud_m4a", "M4A", "AAC in M4A", true, SliceAction.TO_M4A),
                    SliceSpec("aud_wav", "WAV", "Lossless PCM WAV", true, SliceAction.TO_WAV),
                    SliceSpec("aud_aiff", "AIFF", "Studio lossless AIFF", true, SliceAction.TO_AIFF),
                    SliceSpec("aud_mono", "Mono", "Compact mono WAV", true, SliceAction.TO_WAV_MONO),
                    SliceSpec("aud_pcm", "PCM", "Raw 16-bit PCM", true, SliceAction.TO_PCM),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.DOCS || cat == FileCategory.DOCUMENT -> listOf(
                    SliceSpec("doc_pdf", "To PDF", "Styled A4 PDF", true, SliceAction.DOC_TO_PDF),
                    SliceSpec("doc_txt", "To TXT", "Clean plain text", true, SliceAction.DOC_TO_TXT),
                    SliceSpec("doc_html", "To HTML", "Styled web page", true, SliceAction.DOC_TO_HTML),
                    SliceSpec("doc_md", "To MD", "Convert to Markdown", true, SliceAction.DOC_TO_MD),
                    SliceSpec("doc_csv", "To CSV", "Table to CSV", true, SliceAction.DOC_TO_CSV),
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                )
                subfolder == SliceSubfolder.ARCHIVE || cat == FileCategory.ARCHIVE -> listOf(
                    SliceSpec("any_zip", "ZIP", "Pack into ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("zip_ext", "Unzip", "Extract ZIP safely", true, SliceAction.ZIP_EXTRACT),
                    SliceSpec("arc_gz", "GZIP", "Compress to .gz", true, SliceAction.TO_GZIP),
                    SliceSpec("arc_ungz", "Gunzip", "Decompress .gz", true, SliceAction.GUNZIP),
                    SliceSpec("arc_tar", "TAR", "Pack POSIX .tar", true, SliceAction.TO_TAR),
                    SliceSpec("arc_tgz", "TAR.GZ", "Pack .tar.gz", true, SliceAction.TO_TGZ),
                )
                cat == null -> listOf(
                    SliceSpec("fld_images", "Images", "PNG, JPG, WebP, BMP", true, subfolder = SliceSubfolder.IMAGES),
                    SliceSpec("fld_pdf", "PDF", "PNG, JPG, WebP, Long", true, subfolder = SliceSubfolder.PDF),
                    SliceSpec("fld_video", "Video", "MP4, 1080p, 720p, WAV", true, subfolder = SliceSubfolder.VIDEO),
                    SliceSpec("fld_audio", "Audio", "M4A, WAV, AIFF, Mono", true, subfolder = SliceSubfolder.AUDIO),
                    SliceSpec("fld_docs", "Docs", "PDF, TXT, HTML, MD", true, subfolder = SliceSubfolder.DOCS),
                    SliceSpec("fld_archive", "ZIP", "ZIP, Unzip, GZ, TAR", true, subfolder = SliceSubfolder.ARCHIVE),
                )
                else -> listOf(
                    SliceSpec("any_zip", "ZIP", "Compress to ZIP", true, SliceAction.TO_ZIP),
                    SliceSpec("arc_gz", "GZIP", "Compress to .gz", true, SliceAction.TO_GZIP),
                    SliceSpec("arc_tar", "TAR", "Pack POSIX .tar", true, SliceAction.TO_TAR),
                    SliceSpec("arc_tgz", "TAR.GZ", "Pack .tar.gz", true, SliceAction.TO_TGZ),
                    SliceSpec("oth_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                    SliceSpec("oth_info", "Info", "Inspect file details", true, SliceAction.FILE_INFO),
                )
            }

            CircleMode.TOOLS -> when {
                subfolder == SliceSubfolder.IMAGES || cat == FileCategory.IMAGE -> listOf(
                    SliceSpec("tool_edit", "Edit", "Resize, crop, passport, mark", true, SliceAction.IMAGE_EDIT),
                    SliceSpec("tool_nobg", "No BG", "Remove background (PNG)", true, SliceAction.IMAGE_REMOVE_BG),
                    SliceSpec("tool_ocr", "OCR", "Scan text → PDF / DOCX", true, SliceAction.OCR_TEXT),
                    SliceSpec("tool_strip", "Strip", "Strip EXIF metadata", true, SliceAction.STRIP_METADATA),
                    SliceSpec("tool_qr", "QR", "Scan QR code", true, SliceAction.READ_QR),
                    SliceSpec("tool_cmp", "≤Size", "Compress to target KB/MB", true, SliceAction.IMAGE_COMPRESS_200KB),
                )
                subfolder == SliceSubfolder.VIDEO || cat == FileCategory.VIDEO -> listOf(
                    SliceSpec("tool_trim", "Trim", "Exact timeline & presets", true, SliceAction.VIDEO_TRIM_CUSTOM),
                    SliceSpec("tool_speed", "2× Speed", "Fast-forward 2× MP4", true, SliceAction.VIDEO_SPEED_2X),
                    SliceSpec("tool_mute", "Mute", "Remove video audio", true, SliceAction.VIDEO_MUTE),
                    SliceSpec("tool_snap", "Snap", "Extract frame PNG", true, SliceAction.VIDEO_SNAPSHOT),
                    SliceSpec("tool_vrot", "Rotate", "Rotate video 90°", true, SliceAction.VIDEO_ROTATE_90),
                    SliceSpec("tool_vgray", "B&W", "Grayscale video", true, SliceAction.VIDEO_GRAYSCALE),
                )
                subfolder == SliceSubfolder.PDF || cat == FileCategory.PDF -> listOf(
                    SliceSpec("tool_pdf_cmp", "≤Size", "Compress to target KB/MB", true, SliceAction.PDF_COMPRESS),
                    SliceSpec("tool_pdf_pg", "Pages", "Reorder, split, delete", true, SliceAction.PDF_MANAGE_PAGES),
                    SliceSpec("tool_pdf_sign", "E-Sign", "Sign & watermark PDF", true, SliceAction.PDF_ESIGN),
                    SliceSpec("tool_pdf_mrg", "Merge", "Combine multiple PDFs", true, SliceAction.PDF_MERGE),
                    SliceSpec("tool_pdf_scan", "Scan", "Camera → clean PDF", true, SliceAction.DOC_SCAN),
                    SliceSpec("tool_pdf_ocr", "OCR", "Scan text → PDF / DOCX", true, SliceAction.PDF_OCR_TEXT),
                )
                subfolder == SliceSubfolder.AUDIO || cat == FileCategory.AUDIO -> listOf(
                    SliceSpec("tool_aud_trim", "Trim", "Exact timeline (15s/20s/Custom)", true, SliceAction.AUDIO_TRIM_CUSTOM),
                    SliceSpec("tool_aud_t15", "15s Clip", "Short 15s clip", true, SliceAction.AUDIO_TRIM_15S),
                    SliceSpec("tool_aud_t30", "30s Clip", "Ringtone 30s clip", true, SliceAction.AUDIO_TRIM_30S),
                    SliceSpec("tool_aud_rev", "Reverse", "Reverse audio (WAV)", true, SliceAction.AUDIO_REVERSE),
                    SliceSpec("tool_aud_info", "Info", "Inspect audio details", true, SliceAction.FILE_INFO),
                    SliceSpec("tool_aud_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                )
                subfolder == SliceSubfolder.DOCS || cat == FileCategory.DOCUMENT -> listOf(
                    SliceSpec("tool_doc_copy", "Text", "Extract readable text", true, SliceAction.DOC_COPY_TEXT),
                    SliceSpec("tool_doc_stats", "Stats", "Word & line count", true, SliceAction.DOC_STATS),
                    SliceSpec("tool_doc_clean", "Clean", "Trim extra spaces", true, SliceAction.DOC_CLEAN_SPACES),
                    SliceSpec("tool_doc_sort", "Sort A–Z", "Sort lines A to Z", true, SliceAction.DOC_SORT_LINES),
                    SliceSpec("tool_doc_dedup", "Dedup", "Remove duplicate lines", true, SliceAction.DOC_DEDUP_LINES),
                    SliceSpec("tool_doc_qr", "QR Make", "Create PNG QR code", true, SliceAction.QR_GENERATE),
                )
                subfolder == SliceSubfolder.ARCHIVE || cat == FileCategory.ARCHIVE -> listOf(
                    SliceSpec("tool_zip_enc", "Lock ZIP", "AES-256 password ZIP", true, SliceAction.ZIP_ENCRYPT),
                    SliceSpec("tool_zip_dec", "Unlock", "Decrypt password ZIP", true, SliceAction.ZIP_DECRYPT),
                    SliceSpec("tool_zip_list", "List ZIP", "Inspect ZIP files", true, SliceAction.ZIP_LIST),
                    SliceSpec("tool_zip_aud", "Audit ZIP", "Safety & bomb scan", true, SliceAction.ZIP_AUDIT),
                    SliceSpec("tool_tar_list", "List TAR", "Inspect TAR files", true, SliceAction.TAR_LIST),
                    SliceSpec("tool_zip_sha", "SHA-256", "Compute SHA-256", true, SliceAction.SHA256),
                )
                cat == null -> listOf(
                    SliceSpec("tfld_images", "Images", "Strip, QR, OCR, Gray", true, subfolder = SliceSubfolder.IMAGES),
                    SliceSpec("tfld_video", "Video", "Mute, Trim, Rotate, B&W", true, subfolder = SliceSubfolder.VIDEO),
                    SliceSpec("tfld_pdf", "PDF", "Compress, Dark, OCR", true, subfolder = SliceSubfolder.PDF),
                    SliceSpec("tfld_audio", "Audio", "Trim 15–60s, Reverse", true, subfolder = SliceSubfolder.AUDIO),
                    SliceSpec("tfld_docs", "Docs", "Stats, Clean, Sort", true, subfolder = SliceSubfolder.DOCS),
                    SliceSpec("tfld_zip", "ZIP", "List, Audit, TAR", true, subfolder = SliceSubfolder.ARCHIVE),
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
        CircleMode.CONVERT -> "Change formats — pick a category or file."
        CircleMode.TOOLS -> "Edit, clean, trim, scan, or audit locally."
        CircleMode.ACTIONS -> "Hash, inspect, copy, share, or open locally."
    }

    fun mimeFilterFor(mode: CircleMode, action: SliceAction?): Array<String> = when (action) {
        SliceAction.TO_PNG,
        SliceAction.TO_JPG,
        SliceAction.TO_WEBP,
        SliceAction.TO_WEBP_LOSSLESS,
        SliceAction.TO_BMP,
        SliceAction.TO_PDF,
        SliceAction.STRIP_METADATA,
        SliceAction.IMAGE_REMOVE_BG,
        SliceAction.IMAGE_EDIT,
        SliceAction.READ_QR,
        SliceAction.OCR_TEXT,
        SliceAction.IMAGE_GRAYSCALE,
        SliceAction.IMAGE_ROTATE_90,
        SliceAction.IMAGE_COMPRESS_200KB -> arrayOf("image/*")
        SliceAction.PDF_TO_PNG,
        SliceAction.PDF_TO_JPG,
        SliceAction.PDF_TO_WEBP,
        SliceAction.PDF_TO_LONG_PNG,
        SliceAction.PDF_TO_GRAY_PDF,
        SliceAction.PDF_COMPRESS,
        SliceAction.PDF_MANAGE_PAGES,
        SliceAction.PDF_MERGE,
        SliceAction.PDF_WATERMARK,
        SliceAction.PDF_ESIGN,
        SliceAction.PDF_ROTATE_90,
        SliceAction.PDF_INVERT,
        SliceAction.PDF_FIRST_PAGE,
        SliceAction.PDF_REVERSE,
        SliceAction.PDF_OCR_TEXT -> arrayOf("application/pdf")
        SliceAction.TO_MP4,
        SliceAction.TO_MP4_480P,
        SliceAction.TO_MP4_720P,
        SliceAction.TO_MP4_1080P,
        SliceAction.VIDEO_TO_GIF,
        SliceAction.VIDEO_MUTE,
        SliceAction.VIDEO_SNAPSHOT,
        SliceAction.VIDEO_TRIM_CUSTOM,
        SliceAction.VIDEO_TRIM_15S,
        SliceAction.VIDEO_TRIM_30S,
        SliceAction.VIDEO_ROTATE_90,
        SliceAction.VIDEO_GRAYSCALE,
        SliceAction.VIDEO_COMPRESS_MB,
        SliceAction.VIDEO_SPEED_2X -> arrayOf("video/*")
        SliceAction.TO_M4A,
        SliceAction.TO_WAV,
        SliceAction.TO_WAV_MONO,
        SliceAction.TO_AIFF,
        SliceAction.TO_PCM,
        SliceAction.AUDIO_STUDIO,
        SliceAction.AUDIO_TRIM_CUSTOM,
        SliceAction.AUDIO_TRIM_15S,
        SliceAction.AUDIO_TRIM_30S,
        SliceAction.AUDIO_TRIM_60S,
        SliceAction.AUDIO_REVERSE -> arrayOf("audio/*", "video/*")
        SliceAction.DOC_TO_PDF,
        SliceAction.DOC_TO_TXT,
        SliceAction.DOC_TO_HTML,
        SliceAction.DOC_TO_MD,
        SliceAction.DOC_TO_CSV,
        SliceAction.DOC_COPY_TEXT,
        SliceAction.DOC_STATS,
        SliceAction.DOC_CLEAN_SPACES,
        SliceAction.DOC_SORT_LINES,
        SliceAction.DOC_DEDUP_LINES,
        SliceAction.DOC_UPPERCASE,
        SliceAction.JSON_PRETTY,
        SliceAction.JSON_MINIFY,
        SliceAction.JSON_TO_CSV,
        SliceAction.CSV_TO_JSON,
        SliceAction.JSON_TO_YAML -> arrayOf("text/*", "application/json")
        SliceAction.ZIP_LIST,
        SliceAction.ZIP_AUDIT,
        SliceAction.ZIP_DECRYPT,
        SliceAction.ZIP_EXTRACT -> arrayOf("application/zip", "application/x-zip-compressed")
        SliceAction.GUNZIP -> arrayOf("application/gzip", "application/x-gzip", "*/*")
        SliceAction.TAR_LIST -> arrayOf("application/x-tar", "*/*")
        else -> arrayOf("*/*")
    }
}

data class SearchableTool(
    val title: String,
    val subtitle: String,
    val category: String,
    val action: SliceAction,
    val keywords: String = "",
)

object ToolSearchCatalog {
    val all: List<SearchableTool> = listOf(
        // Images
        SearchableTool("Edit Photo", "Resize, crop, passport 35×45mm, watermark", "Image Tools", SliceAction.IMAGE_EDIT, "resize crop passport brightness contrast watermark"),
        SearchableTool("Remove Background", "Upgraded offline cutout → transparent PNG", "Image Tools", SliceAction.IMAGE_REMOVE_BG, "no bg cutout transparent portrait"),
        SearchableTool("Compress to Size", "Any KB or MB target for upload forms", "Image Tools", SliceAction.IMAGE_COMPRESS_200KB, "shrink 50kb 100kb 200kb 500kb 1mb"),
        SearchableTool("Scan OCR → PDF / DOCX", "Extract written/printed text to PDF or Word", "Image Tools", SliceAction.OCR_TEXT, "ocr text handwritten document word pdf docx"),
        SearchableTool("Scan QR Code", "Decode QR/barcode offline", "Image Tools", SliceAction.READ_QR, "barcode qr reader"),
        SearchableTool("Strip EXIF Metadata", "Remove GPS & camera details", "Image Tools", SliceAction.STRIP_METADATA, "privacy exif gps clean"),
        SearchableTool("Image → PNG / JPG / WebP / BMP", "PNG lossless", "Convert", SliceAction.TO_PNG, "png photo"),
        SearchableTool("Image → JPG", "Compact JPEG photo", "Convert", SliceAction.TO_JPG, "jpg jpeg"),
        SearchableTool("Image → WebP", "Modern compact image", "Convert", SliceAction.TO_WEBP, "webp"),
        SearchableTool("Image → WebP HQ", "Lossless WebP", "Convert", SliceAction.TO_WEBP_LOSSLESS, "webp lossless"),
        SearchableTool("Image → BMP", "Uncompressed 24-bit bitmap", "Convert", SliceAction.TO_BMP, "bmp bitmap"),
        SearchableTool("Images → PDF", "Combine photos into PDF", "Convert", SliceAction.TO_PDF, "pdf combine photos"),
        SearchableTool("Grayscale Photo", "Black & white PNG", "Image Tools", SliceAction.IMAGE_GRAYSCALE, "bw black white"),
        SearchableTool("Rotate Image 90°", "Fix sideways photos", "Image Tools", SliceAction.IMAGE_ROTATE_90, "rotate turn"),
        // PDF
        SearchableTool("Camera Document Scanner", "Snap pages → auto-enhance → PDF", "PDF Tools", SliceAction.DOC_SCAN, "camera scan document receipt notes"),
        SearchableTool("PDF Pages", "Reorder, split, delete & extract pages", "PDF Tools", SliceAction.PDF_MANAGE_PAGES, "split reorder delete extract"),
        SearchableTool("Merge PDFs", "Combine multiple PDF files into one", "PDF Tools", SliceAction.PDF_MERGE, "merge join combine pdf"),
        SearchableTool("E-Sign & Watermark PDF", "Draw signature or stamp text watermark", "PDF Tools", SliceAction.PDF_ESIGN, "sign signature watermark pdf"),
        SearchableTool("Compress PDF to Size", "Shrink PDF under any KB/MB", "PDF Tools", SliceAction.PDF_COMPRESS, "shrink size kb mb pdf"),
        SearchableTool("PDF OCR → PDF / DOCX", "Read scanned PDF pages to PDF or Word", "PDF Tools", SliceAction.PDF_OCR_TEXT, "ocr word docx pdf text"),
        SearchableTool("PDF → PNG / JPG / WebP", "Render PDF pages as PNG", "Convert", SliceAction.PDF_TO_PNG, "pdf png image"),
        SearchableTool("PDF → JPG", "Render PDF pages as JPG", "Convert", SliceAction.PDF_TO_JPG, "pdf jpg"),
        SearchableTool("PDF → WebP", "Render PDF pages as WebP", "Convert", SliceAction.PDF_TO_WEBP, "pdf webp"),
        SearchableTool("PDF → Long PNG", "Stitch pages vertically", "Convert", SliceAction.PDF_TO_LONG_PNG, "long scroll stitch"),
        SearchableTool("B&W PDF", "Convert PDF to grayscale", "Convert", SliceAction.PDF_TO_GRAY_PDF, "grayscale print"),
        SearchableTool("Dark Mode PDF", "Invert pages for night reading", "PDF Tools", SliceAction.PDF_INVERT, "dark invert night"),
        SearchableTool("Rotate PDF 90°", "Fix sideways PDFs", "PDF Tools", SliceAction.PDF_ROTATE_90, "rotate"),
        SearchableTool("Reverse PDF Pages", "Last page becomes page 1", "PDF Tools", SliceAction.PDF_REVERSE, "reverse"),
        // Video & Audio
        SearchableTool("Trim Video", "Exact timeline (15s, 20s, Custom) & convert", "Video Tools", SliceAction.VIDEO_TRIM_CUSTOM, "cut clip 15s 20s timeline trim"),
        SearchableTool("Trim Audio", "Exact waveform timeline (15s, 20s, Custom)", "Audio Tools", SliceAction.AUDIO_TRIM_CUSTOM, "cut ringtone 15s 20s audio trim"),
        SearchableTool("Video → Animated GIF", "Looping GIF clip", "Convert", SliceAction.VIDEO_TO_GIF, "gif animation meme"),
        SearchableTool("Video 2× Speed", "Fast-forward MP4", "Video Tools", SliceAction.VIDEO_SPEED_2X, "speed timelapse fast"),
        SearchableTool("Video → MP4 / 1080p / 720p / 480p", "Standard H.264 MP4", "Convert", SliceAction.TO_MP4, "mp4 video"),
        SearchableTool("Video Mute", "Remove audio track", "Video Tools", SliceAction.VIDEO_MUTE, "mute silent"),
        SearchableTool("Video Snapshot", "Capture PNG frame", "Video Tools", SliceAction.VIDEO_SNAPSHOT, "frame screenshot"),
        SearchableTool("Video Rotate 90°", "Fix sideways video", "Video Tools", SliceAction.VIDEO_ROTATE_90, "rotate"),
        SearchableTool("Video B&W", "Grayscale video", "Video Tools", SliceAction.VIDEO_GRAYSCALE, "bw grayscale"),
        SearchableTool("Audio → M4A / WAV / AIFF / Mono / PCM", "AAC M4A", "Convert", SliceAction.TO_M4A, "m4a aac extract"),
        SearchableTool("Audio → WAV", "Lossless PCM WAV", "Convert", SliceAction.TO_WAV, "wav lossless"),
        SearchableTool("Audio → AIFF", "Studio lossless AIFF", "Convert", SliceAction.TO_AIFF, "aiff"),
        SearchableTool("Audio → Mono WAV", "Compact voice WAV", "Convert", SliceAction.TO_WAV_MONO, "mono voice"),
        SearchableTool("Reverse Audio", "Play backwards (WAV)", "Audio Tools", SliceAction.AUDIO_REVERSE, "reverse backwards"),
        // QR, Docs & Archives
        SearchableTool("QR Code Generator", "Create PNG QR for URL, Wi-Fi, UPI or text", "Tools", SliceAction.QR_GENERATE, "make generate create qr wifi upi"),
        SearchableTool("Docs → PDF / TXT / HTML / MD / CSV", "Plain text to A4 PDF", "Convert", SliceAction.DOC_TO_PDF, "pdf text markdown"),
        SearchableTool("Text Clean / Sort / Dedup / UPPER", "Trim extra blank lines", "Doc Tools", SliceAction.DOC_CLEAN_SPACES, "clean whitespace"),
        SearchableTool("Word & Line Stats", "Count words, lines & reading time", "Doc Tools", SliceAction.DOC_STATS, "stats count"),
        SearchableTool("Lock ZIP (AES-256)", "Password-protect files offline", "Archive Tools", SliceAction.ZIP_ENCRYPT, "password lock encrypt zip"),
        SearchableTool("Unlock ZIP", "Decrypt password-protected ZIP", "Archive Tools", SliceAction.ZIP_DECRYPT, "unlock decrypt password zip"),
        SearchableTool("ZIP / Unzip / GZIP / TAR", "Pack files into ZIP", "Convert", SliceAction.TO_ZIP, "zip compress archive"),
        SearchableTool("Unzip Archive", "Safely extract ZIP", "Convert", SliceAction.ZIP_EXTRACT, "unzip extract"),
        SearchableTool("Audit ZIP Security", "Check traversal & zip-bomb ratio", "Archive Tools", SliceAction.ZIP_AUDIT, "audit scan security"),
        // Actions
        SearchableTool("SHA-256 Fingerprint", "Verify file integrity", "Actions", SliceAction.SHA256, "hash checksum"),
        SearchableTool("File Info", "Inspect size, dimensions & metadata", "Actions", SliceAction.FILE_INFO, "details metadata"),
        SearchableTool("Copy Base64", "Encode small files ≤512KB", "Actions", SliceAction.COPY_BASE64, "base64"),
        // Power Utilities
        SearchableTool("ID Card Front + Back → A4 PDF", "Aadhaar, PAN or license printable PDF", "PDF Tools", SliceAction.ID_CARD_PDF, "id card aadhaar pan front back license pdf"),
        SearchableTool("PDF → Editable Word (.docx)", "One-tap OCR PDF to Microsoft Word", "PDF Tools", SliceAction.PDF_TO_DOCX, "pdf word docx ocr editable"),
        SearchableTool("Passport 4×6 Print Sheet", "6-up or 8-up 35×45mm grid sheet", "Image Tools", SliceAction.IMAGE_EDIT, "passport sheet 4x6 print grid 6up 8up"),
        SearchableTool("Compress Video to Target MB", "Shrink video under 8/16/25/50 MB", "Video Tools", SliceAction.VIDEO_COMPRESS_MB, "video compress size mb whatsapp discord"),
        SearchableTool("Audio Studio (Boost & Speed)", "100–300% volume boost, normalize, 0.75–2×", "Audio Tools", SliceAction.AUDIO_STUDIO, "audio volume boost normalize loud speed"),
        SearchableTool("Private PIN Vault", "Offline locked folder hidden from Gallery", "Privacy", SliceAction.VAULT, "vault lock pin private secret hide"),
        SearchableTool("Duplicate File Finder", "Scan folder by SHA-256 & free storage", "Cleanup", SliceAction.FIND_DUPLICATES, "duplicate cleaner storage space sha256"),
        SearchableTool("JSON Pretty-Print & Validate", "Format & check JSON syntax offline", "Data Tools", SliceAction.JSON_PRETTY, "json format pretty validate"),
        SearchableTool("JSON Minify", "Compact JSON whitespace offline", "Data Tools", SliceAction.JSON_MINIFY, "json minify compact"),
        SearchableTool("JSON → CSV", "Convert JSON array into spreadsheet CSV", "Data Tools", SliceAction.JSON_TO_CSV, "json csv table excel"),
        SearchableTool("CSV → JSON", "Convert CSV rows into JSON array", "Data Tools", SliceAction.CSV_TO_JSON, "csv json table"),
        SearchableTool("JSON → YAML", "Convert JSON config into YAML", "Data Tools", SliceAction.JSON_TO_YAML, "json yaml config"),
    )
}
