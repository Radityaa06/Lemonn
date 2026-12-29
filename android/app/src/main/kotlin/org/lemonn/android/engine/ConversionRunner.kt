// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lemonn.android.model.FileCategory
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.SliceAction
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.saf.OutputTarget
import org.lemonn.android.saf.OutputWriter
import java.io.File
import java.util.UUID

data class ConversionOutcome(
    val result: ResultInfo,
    val historyEntry: HistoryEntry?,
)

object ConversionRunner {
    private const val MAX_BASE64_BYTES = 512 * 1024L // Safe under Android Binder IPC limit

    suspend fun execute(
        context: Context,
        files: List<PickedFileInfo>,
        action: SliceAction,
        settings: LemonnSettings,
    ): ConversionOutcome = withContext(Dispatchers.IO) {
        if (files.isEmpty()) {
            return@withContext ConversionOutcome(
                result = ResultInfo(
                    outputName = "file",
                    outputSizeBytes = 0L,
                    savedLocation = settings.outputFolderLabel,
                    checkPassed = false,
                    checkLabel = "Failed",
                    errorMessage = "Choose a file first.",
                ),
                historyEntry = null,
            )
        }

        val primary = files.first()
        val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "output" }
        val srcExt = primary.displayName.substringAfterLast('.', "").uppercase().ifEmpty { primary.category.label.uppercase() }

        // Text / clipboard / inspect actions
        when (action) {
            SliceAction.SHA256,
            SliceAction.READ_QR,
            SliceAction.OCR_TEXT,
            SliceAction.COPY_BASE64,
            SliceAction.COPY_NAME,
            SliceAction.FILE_INFO,
            SliceAction.DOC_COPY_TEXT,
            SliceAction.DOC_STATS,
            SliceAction.ZIP_LIST -> return@withContext runTextAction(context, primary, action)
            SliceAction.ZIP_EXTRACT -> return@withContext runZipExtract(context, primary, settings)
            SliceAction.DIRECT_SHARE, SliceAction.DIRECT_OPEN -> return@withContext ConversionOutcome(
                ResultInfo(
                    outputName = primary.displayName,
                    outputSizeBytes = primary.sizeBytes,
                    savedLocation = "Original file",
                    checkPassed = true,
                    checkLabel = "Opened",
                    outputUri = primary.uri,
                    outputMimeType = primary.mimeType,
                ),
                null,
            )
            else -> Unit
        }

        // PDF -> PNG/JPG may produce either 1 image or a ZIP (multi-page PDF); stage to cache first
        if (action == SliceAction.PDF_TO_PNG || action == SliceAction.PDF_TO_JPG) {
            return@withContext runPdfToImages(context, primary, stem, action == SliceAction.PDF_TO_JPG, settings)
        }

        // Standard file-output conversions & tools
        val (outName, mimeType, summary) = when (action) {
            SliceAction.TO_PNG -> Triple("${stem}_converted.png", AndroidImageFormat.PNG.mimeType, "$srcExt → PNG")
            SliceAction.TO_JPG -> Triple("${stem}_converted.jpg", AndroidImageFormat.JPG.mimeType, "$srcExt → JPG")
            SliceAction.TO_WEBP -> Triple("${stem}_converted.webp", AndroidImageFormat.WEBP.mimeType, "$srcExt → WebP")
            SliceAction.TO_PDF -> Triple(
                if (files.size > 1) "${stem}_combined.pdf" else "$stem.pdf",
                "application/pdf",
                if (files.size > 1) "${files.size} images → PDF" else "$srcExt → PDF",
            )
            SliceAction.DOC_TO_PDF -> Triple("$stem.pdf", "application/pdf", "$srcExt → PDF")
            SliceAction.DOC_TO_TXT -> Triple("${stem}_clean.txt", "text/plain", "$srcExt → TXT")
            SliceAction.DOC_TO_HTML -> Triple("$stem.html", "text/html", "$srcExt → HTML")
            SliceAction.PDF_TO_GRAY_PDF -> Triple("${stem}_gray.pdf", "application/pdf", "Grayscale PDF")
            SliceAction.PDF_COMPRESS -> Triple("${stem}_compressed.pdf", "application/pdf", "Compressed PDF")
            SliceAction.PDF_ROTATE_90 -> Triple("${stem}_rotated.pdf", "application/pdf", "Rotated PDF 90°")
            SliceAction.TO_ZIP -> Triple(
                if (files.size > 1) "lemonn_archive.zip" else "$stem.zip",
                "application/zip",
                "Compressed",
            )
            SliceAction.TO_MP4 -> Triple("${stem}_converted.mp4", AndroidMediaTarget.MP4_H264.mimeType, "$srcExt → MP4")
            SliceAction.TO_MP4_480P -> Triple("${stem}_480p.mp4", AndroidMediaTarget.MP4_480P.mimeType, "$srcExt → 480p")
            SliceAction.TO_MP4_720P -> Triple("${stem}_720p.mp4", AndroidMediaTarget.MP4_720P.mimeType, "$srcExt → 720p")
            SliceAction.TO_MP4_1080P -> Triple("${stem}_1080p.mp4", AndroidMediaTarget.MP4_1080P.mimeType, "$srcExt → 1080p")
            SliceAction.VIDEO_TRIM_15S -> Triple("${stem}_15s.mp4", AndroidMediaTarget.MP4_TRIM_15S.mimeType, "Trimmed 15s")
            SliceAction.VIDEO_MUTE -> Triple("${stem}_muted.mp4", AndroidMediaTarget.MP4_MUTED.mimeType, "Audio removed")
            SliceAction.VIDEO_SNAPSHOT -> Triple("${stem}_frame.png", "image/png", "Video frame PNG")
            SliceAction.TO_M4A -> Triple("$stem.m4a", AndroidMediaTarget.M4A_AAC.mimeType, "$srcExt → M4A")
            SliceAction.AUDIO_TRIM_30S -> Triple("${stem}_30s.m4a", AndroidMediaTarget.M4A_TRIM_30S.mimeType, "Trimmed 30s")
            SliceAction.TO_WAV -> Triple("$stem.wav", "audio/wav", "$srcExt → WAV")
            SliceAction.IMAGE_GRAYSCALE -> Triple("${stem}_gray.png", "image/png", "Grayscale")
            SliceAction.IMAGE_ROTATE_90 -> Triple("${stem}_rotated.png", "image/png", "Rotated 90°")
            SliceAction.IMAGE_COMPRESS_200KB -> Triple("${stem}_200kb.jpg", "image/jpeg", "Compressed ≤200KB")
            SliceAction.STRIP_METADATA -> {
                val ext = primary.displayName.substringAfterLast('.', "").lowercase()
                val fmt = when (ext) {
                    "jpg", "jpeg" -> AndroidImageFormat.JPG
                    "webp" -> AndroidImageFormat.WEBP
                    else -> AndroidImageFormat.PNG
                }
                Triple("${stem}_clean.${fmt.extension}", fmt.mimeType, "Metadata stripped")
            }
            SliceAction.SHA256,
            SliceAction.READ_QR,
            SliceAction.OCR_TEXT,
            SliceAction.COPY_BASE64,
            SliceAction.COPY_NAME,
            SliceAction.FILE_INFO,
            SliceAction.DOC_COPY_TEXT,
            SliceAction.DOC_STATS,
            SliceAction.ZIP_LIST,
            SliceAction.ZIP_EXTRACT,
            SliceAction.DIRECT_SHARE,
            SliceAction.DIRECT_OPEN -> error("handled above: $action")
        }

        var targetCreated: OutputTarget? = null
        try {
            val target = OutputWriter.createTarget(context, outName, mimeType, settings)
            targetCreated = target
            target.openStream().use { outStream ->
                when (action) {
                    SliceAction.TO_PNG -> ImageEngine.convertImage(context, primary.uri, AndroidImageFormat.PNG, outStream)
                    SliceAction.TO_JPG -> ImageEngine.convertImage(context, primary.uri, AndroidImageFormat.JPG, outStream)
                    SliceAction.TO_WEBP -> ImageEngine.convertImage(context, primary.uri, AndroidImageFormat.WEBP, outStream)
                    SliceAction.TO_PDF -> ImageEngine.imagesToPdf(context, files.map { it.uri }, outStream)
                    SliceAction.DOC_TO_PDF -> PdfEngine.textToPdf(context, primary.uri, outStream)
                    SliceAction.DOC_TO_TXT -> DocumentEngine.toPlainTextFile(context, primary.uri, primary.displayName, outStream)
                    SliceAction.DOC_TO_HTML -> DocumentEngine.toHtmlFile(context, primary.uri, primary.displayName, outStream)
                    SliceAction.PDF_TO_GRAY_PDF -> PdfEngine.toGrayscalePdf(context, primary.uri, outStream)
                    SliceAction.PDF_COMPRESS -> PdfEngine.compressPdf(context, primary.uri, outStream)
                    SliceAction.PDF_ROTATE_90 -> PdfEngine.rotate90Pdf(context, primary.uri, outStream)
                    SliceAction.TO_ZIP -> ArchiveEngine.compressToZip(context, files, outStream)
                    SliceAction.TO_MP4 -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_H264, outStream)
                    SliceAction.TO_MP4_480P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_480P, outStream)
                    SliceAction.TO_MP4_720P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_720P, outStream)
                    SliceAction.TO_MP4_1080P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_1080P, outStream)
                    SliceAction.VIDEO_TRIM_15S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_TRIM_15S, outStream)
                    SliceAction.VIDEO_MUTE -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_MUTED, outStream)
                    SliceAction.VIDEO_SNAPSHOT -> MediaEngine.extractSnapshot(context, primary.uri, outStream)
                    SliceAction.TO_M4A -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_AAC, outStream)
                    SliceAction.AUDIO_TRIM_30S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_TRIM_30S, outStream)
                    SliceAction.TO_WAV -> MediaEngine.convertToWav(context, primary.uri, outStream)
                    SliceAction.IMAGE_GRAYSCALE -> ImageEngine.toGrayscale(context, primary.uri, outStream)
                    SliceAction.IMAGE_ROTATE_90 -> ImageEngine.rotate90(context, primary.uri, outStream)
                    SliceAction.IMAGE_COMPRESS_200KB -> ImageEngine.compressToMaxBytes(context, primary.uri, 200 * 1024, outStream)
                    SliceAction.STRIP_METADATA -> MetadataEngine.stripImageMetadata(context, primary.uri, primary.displayName, outStream)
                    SliceAction.SHA256,
                    SliceAction.READ_QR,
                    SliceAction.OCR_TEXT,
                    SliceAction.COPY_BASE64,
                    SliceAction.COPY_NAME,
                    SliceAction.FILE_INFO,
                    SliceAction.DOC_COPY_TEXT,
                    SliceAction.DOC_STATS,
                    SliceAction.ZIP_LIST,
                    SliceAction.ZIP_EXTRACT,
                    SliceAction.DIRECT_SHARE,
                    SliceAction.DIRECT_OPEN -> error("handled above: $action")
                }
            }
            target.finalize()

            val check = OutputVerifier.verify(context, target.uri, mimeType, target.displayName)
            if (!check.passed) {
                target.deleteOnFailure()
                return@withContext ConversionOutcome(
                    result = ResultInfo(
                        outputName = target.displayName,
                        outputSizeBytes = check.sizeBytes,
                        savedLocation = target.folderLabel,
                        checkPassed = false,
                        checkLabel = check.label,
                        errorMessage = check.error ?: "Output verification failed.",
                    ),
                    historyEntry = null,
                )
            }

            if (settings.replaceOriginal && files.size == 1 && primary.uri != target.uri) {
                OutputWriter.tryDeleteOriginal(context, primary.uri)
            }

            val result = ResultInfo(
                outputName = target.displayName,
                outputSizeBytes = check.sizeBytes,
                savedLocation = target.folderLabel,
                checkPassed = true,
                checkLabel = check.label,
                outputUri = target.uri,
                outputMimeType = mimeType,
            )
            val entry = HistoryEntry(
                id = UUID.randomUUID().toString(),
                outputName = target.displayName,
                summary = summary,
                timestampMillis = System.currentTimeMillis(),
                outputUriString = target.uri.toString(),
                outputMimeType = mimeType,
                sizeBytes = check.sizeBytes,
                checkPassed = true,
                savedLocation = target.folderLabel,
            )
            ConversionOutcome(result, entry)
        } catch (t: Throwable) {
            targetCreated?.deleteOnFailure()
            ConversionOutcome(
                result = ResultInfo(
                    outputName = outName,
                    outputSizeBytes = 0L,
                    savedLocation = settings.outputFolderLabel,
                    checkPassed = false,
                    checkLabel = "Failed",
                    errorMessage = t.message ?: "Conversion failed.",
                ),
                historyEntry = null,
            )
        }
    }

    private fun runPdfToImages(
        context: Context,
        primary: PickedFileInfo,
        stem: String,
        asJpg: Boolean,
        settings: LemonnSettings,
    ): ConversionOutcome {
        val temp = File(context.cacheDir, "lemonn_pdf_${System.nanoTime()}.tmp")
        var targetCreated: OutputTarget? = null
        return try {
            val (isZip, pageCount) = temp.outputStream().use { out ->
                PdfEngine.renderPages(context, primary.uri, stem, asJpg, out)
            }
            val fmtLabel = if (asJpg) "JPG" else "PNG"
            val outName = if (isZip) "${stem}_pages_${fmtLabel.lowercase()}.zip" else "$stem.${fmtLabel.lowercase()}"
            val mimeType = if (isZip) "application/zip" else if (asJpg) "image/jpeg" else "image/png"
            val summary = if (isZip) "PDF → $pageCount $fmtLabel" else "PDF → $fmtLabel"

            val target = OutputWriter.createTarget(context, outName, mimeType, settings)
            targetCreated = target
            target.openStream().use { out -> temp.inputStream().use { it.copyTo(out) } }
            target.finalize()

            val check = OutputVerifier.verify(context, target.uri, mimeType, target.displayName)
            if (!check.passed) {
                target.deleteOnFailure()
                return ConversionOutcome(
                    ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, false, check.label, errorMessage = check.error),
                    null,
                )
            }

            ConversionOutcome(
                result = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, mimeType),
                historyEntry = HistoryEntry(
                    id = UUID.randomUUID().toString(),
                    outputName = target.displayName,
                    summary = summary,
                    timestampMillis = System.currentTimeMillis(),
                    outputUriString = target.uri.toString(),
                    outputMimeType = mimeType,
                    sizeBytes = check.sizeBytes,
                    checkPassed = true,
                    savedLocation = target.folderLabel,
                ),
            )
        } catch (t: Throwable) {
            targetCreated?.deleteOnFailure()
            ConversionOutcome(
                ResultInfo(primary.displayName, 0L, settings.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "PDF render failed."),
                null,
            )
        } finally {
            temp.delete()
        }
    }

    private fun runZipExtract(
        context: Context,
        primary: PickedFileInfo,
        settings: LemonnSettings,
    ): ConversionOutcome = try {
        val summary = ArchiveEngine.extractZipSafely(context, primary.uri, settings)
        val report = buildString {
            appendLine("Extracted ${summary.extractedCount} file(s) (${formatFileSize(summary.totalBytes)})")
            appendLine("Saved to: ${summary.folderLabel}")
            appendLine()
            summary.namesPreview.forEach { appendLine("• $it") }
            if (summary.extractedCount > summary.namesPreview.size) {
                appendLine("…and ${summary.extractedCount - summary.namesPreview.size} more")
            }
        }.trim()
        ConversionOutcome(
            result = ResultInfo(
                outputName = primary.displayName,
                outputSizeBytes = summary.totalBytes,
                savedLocation = summary.folderLabel,
                checkPassed = true,
                checkLabel = "Extracted (${summary.extractedCount} files)",
                textPayload = report,
                textPayloadLabel = "Unzipped files",
            ),
            historyEntry = HistoryEntry(
                id = UUID.randomUUID().toString(),
                outputName = primary.displayName,
                summary = "Unzipped ${summary.extractedCount} files",
                timestampMillis = System.currentTimeMillis(),
                sizeBytes = summary.totalBytes,
                checkPassed = true,
                savedLocation = summary.folderLabel,
            ),
        )
    } catch (t: Throwable) {
        ConversionOutcome(
            result = ResultInfo(
                outputName = primary.displayName,
                outputSizeBytes = 0L,
                savedLocation = settings.outputFolderLabel,
                checkPassed = false,
                checkLabel = "Failed",
                errorMessage = t.message ?: "Could not extract ZIP archive.",
            ),
            historyEntry = null,
        )
    }

    private fun runTextAction(
        context: Context,
        primary: PickedFileInfo,
        action: SliceAction,
    ): ConversionOutcome = try {
        val label: String
        val payload: String
        val summary: String
        when (action) {
            SliceAction.SHA256 -> {
                label = "SHA-256"
                payload = HashEngine.sha256Hex(context, primary.uri)
                summary = "SHA-256"
            }
            SliceAction.COPY_NAME -> {
                label = "File name"
                payload = primary.displayName
                summary = "Copied name"
            }
            SliceAction.COPY_BASE64 -> {
                if (primary.sizeBytes > MAX_BASE64_BYTES) {
                    return ConversionOutcome(
                        ResultInfo(
                            outputName = primary.displayName,
                            outputSizeBytes = primary.sizeBytes,
                            savedLocation = "Clipboard",
                            checkPassed = false,
                            checkLabel = "Too large",
                            errorMessage = "Base64 clipboard copy supports files up to 512 KB.",
                        ),
                        null,
                    )
                }
                val bytes = context.contentResolver.openInputStream(primary.uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not read file.")
                label = "Base64"
                payload = Base64.encodeToString(bytes, Base64.NO_WRAP)
                summary = "Base64"
            }
            SliceAction.FILE_INFO -> {
                val parts = mutableListOf(
                    "Name: ${primary.displayName}",
                    "Type: ${primary.mimeType}",
                    "Size: ${formatFileSize(primary.sizeBytes)}",
                )
                when (primary.category) {
                    FileCategory.IMAGE -> {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        runCatching {
                            context.contentResolver.openInputStream(primary.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                        }
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            parts += "Dimensions: ${opts.outWidth}×${opts.outHeight}"
                        }
                    }
                    FileCategory.PDF -> {
                        val pages = runCatching {
                            context.contentResolver.openFileDescriptor(primary.uri, "r")?.use { pfd ->
                                PdfRenderer(pfd).use { it.pageCount }
                            }
                        }.getOrNull()
                        if (pages != null) parts += "Pages: $pages"
                    }
                    FileCategory.VIDEO, FileCategory.AUDIO -> {
                        val r = MediaMetadataRetriever()
                        runCatching {
                            r.setDataSource(context, primary.uri)
                            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            if (dur != null && dur > 0) parts += String.format(java.util.Locale.US, "Duration: %.1fs", dur / 1000.0)
                        }
                        runCatching { r.release() }
                    }
                    else -> Unit
                }
                parts += "SHA-256: ${HashEngine.sha256Hex(context, primary.uri).take(16)}…"
                label = "File info"
                payload = parts.joinToString("\n")
                summary = "Inspected"
            }
            SliceAction.READ_QR -> {
                val codes = VisionEngine.decodeQrCodes(context, primary.uri)
                if (codes.isEmpty()) {
                    return ConversionOutcome(
                        ResultInfo(primary.displayName, 0L, "On-device", false, "No QR", errorMessage = "No QR code found in this image."),
                        null,
                    )
                }
                label = "QR Code"
                payload = codes.joinToString("\n")
                summary = "QR decoded"
            }
            SliceAction.OCR_TEXT -> {
                val text = VisionEngine.recognizeText(context, primary.uri)
                if (text.isEmpty()) {
                    return ConversionOutcome(
                        ResultInfo(primary.displayName, 0L, "On-device", false, "No text", errorMessage = "No readable text detected in this image."),
                        null,
                    )
                }
                label = "OCR Text"
                payload = text
                summary = "Text extracted"
            }
            SliceAction.DOC_COPY_TEXT -> {
                val cleaned = DocumentEngine.toPlainTextString(
                    DocumentEngine.readTextSafely(context, primary.uri),
                    primary.displayName,
                )
                if (cleaned.isEmpty()) {
                    return ConversionOutcome(
                        ResultInfo(primary.displayName, 0L, "On-device", false, "Empty", errorMessage = "No readable text found in this file."),
                        null,
                    )
                }
                label = "Extracted text"
                payload = cleaned
                summary = "Text extracted"
            }
            SliceAction.DOC_STATS -> {
                val raw = DocumentEngine.readTextSafely(context, primary.uri)
                label = "Document stats"
                payload = DocumentEngine.computeStats(raw)
                summary = "Text stats"
            }
            SliceAction.ZIP_LIST -> {
                label = "ZIP contents"
                payload = ArchiveEngine.listZipContents(context, primary.uri)
                summary = "ZIP inspected"
            }
            else -> error("unexpected action: $action")
        }
        val size = payload.toByteArray().size.toLong()
        ConversionOutcome(
            result = ResultInfo(
                outputName = primary.displayName,
                outputSizeBytes = size,
                savedLocation = "On-device",
                checkPassed = true,
                checkLabel = "Passed",
                textPayload = payload,
                textPayloadLabel = label,
            ),
            historyEntry = HistoryEntry(
                id = UUID.randomUUID().toString(),
                outputName = primary.displayName,
                summary = summary,
                timestampMillis = System.currentTimeMillis(),
                sizeBytes = size,
                checkPassed = true,
                savedLocation = "On-device",
            ),
        )
    } catch (t: Throwable) {
        ConversionOutcome(
            ResultInfo(primary.displayName, 0L, "On-device", false, "Failed", errorMessage = t.message ?: "Action failed."),
            null,
        )
    }
}
