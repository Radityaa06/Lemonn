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
    private const val MAX_BASE64_BYTES = 512 * 1024L

    suspend fun execute(
        context: Context,
        files: List<PickedFileInfo>,
        action: SliceAction,
        settings: LemonnSettings,
        overrideTargetBytes: Long? = null,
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

        when (action) {
            SliceAction.OCR_TEXT -> return@withContext runMultiImageOcr(context, files)
            SliceAction.SHA256,
            SliceAction.READ_QR,
            SliceAction.PDF_OCR_TEXT,
            SliceAction.COPY_BASE64,
            SliceAction.COPY_NAME,
            SliceAction.FILE_INFO,
            SliceAction.DOC_COPY_TEXT,
            SliceAction.DOC_STATS,
            SliceAction.ZIP_LIST,
            SliceAction.ZIP_AUDIT,
            SliceAction.TAR_LIST -> return@withContext runTextAction(context, primary, action)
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
                    inputSizeBytes = primary.sizeBytes,
                ),
                null,
            )
            else -> Unit
        }

        if (action == SliceAction.PDF_TO_PNG || action == SliceAction.PDF_TO_JPG || action == SliceAction.PDF_TO_WEBP) {
            return@withContext runPdfToImages(context, primary, stem, action, settings)
        }

        val targetBytesEffective = (overrideTargetBytes ?: (200L * 1024L)).coerceIn(10L * 1024L, 100L * 1024L * 1024L)
        val targetLabel = formatFileSize(targetBytesEffective)

        val (outName, mimeType, summary) = when (action) {
            SliceAction.TO_PNG -> Triple("${stem}_converted.png", AndroidImageFormat.PNG.mimeType, "$srcExt → PNG")
            SliceAction.TO_JPG -> Triple("${stem}_converted.jpg", AndroidImageFormat.JPG.mimeType, "$srcExt → JPG")
            SliceAction.TO_WEBP -> Triple("${stem}_converted.webp", AndroidImageFormat.WEBP.mimeType, "$srcExt → WebP")
            SliceAction.TO_WEBP_LOSSLESS -> Triple("${stem}_hq.webp", AndroidImageFormat.WEBP_LOSSLESS.mimeType, "$srcExt → WebP HQ")
            SliceAction.TO_BMP -> Triple("$stem.bmp", AndroidImageFormat.BMP.mimeType, "$srcExt → BMP")
            SliceAction.TO_PDF -> Triple(
                if (files.size > 1) "${stem}_combined.pdf" else "$stem.pdf",
                "application/pdf",
                if (files.size > 1) "${files.size} images → PDF" else "$srcExt → PDF",
            )
            SliceAction.DOC_TO_PDF -> Triple("$stem.pdf", "application/pdf", "$srcExt → PDF")
            SliceAction.DOC_TO_TXT -> Triple("${stem}_clean.txt", "text/plain", "$srcExt → TXT")
            SliceAction.DOC_TO_HTML -> Triple("$stem.html", "text/html", "$srcExt → HTML")
            SliceAction.DOC_TO_MD -> Triple("$stem.md", "text/markdown", "$srcExt → MD")
            SliceAction.DOC_TO_CSV -> Triple("$stem.csv", "text/csv", "$srcExt → CSV")
            SliceAction.DOC_CLEAN_SPACES -> Triple("${stem}_cleaned.txt", "text/plain", "Whitespace cleaned")
            SliceAction.DOC_SORT_LINES -> Triple("${stem}_sorted.txt", "text/plain", "Lines sorted A–Z")
            SliceAction.DOC_DEDUP_LINES -> Triple("${stem}_dedup.txt", "text/plain", "Duplicates removed")
            SliceAction.DOC_UPPERCASE -> Triple("${stem}_upper.txt", "text/plain", "UPPERCASE")
            SliceAction.OCR_TO_PDF -> Triple("${stem}_ocr.pdf", "application/pdf", "OCR → PDF")
            SliceAction.OCR_TO_DOCX -> Triple("${stem}_ocr.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "OCR → DOCX")
            SliceAction.PDF_TO_DOCX -> Triple("${stem}_editable.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "PDF → DOCX")
            SliceAction.JSON_PRETTY -> Triple("${stem}_pretty.json", "application/json", "Pretty JSON")
            SliceAction.JSON_MINIFY -> Triple("${stem}_min.json", "application/json", "Minified JSON")
            SliceAction.JSON_TO_CSV -> Triple("$stem.csv", "text/csv", "JSON → CSV")
            SliceAction.CSV_TO_JSON -> Triple("$stem.json", "application/json", "CSV → JSON")
            SliceAction.JSON_TO_YAML -> Triple("$stem.yaml", "text/yaml", "JSON → YAML")
            SliceAction.VIDEO_COMPRESS_MB -> Triple("${stem}_under_${targetLabel.replace(" ", "")}.mp4", "video/mp4", "Video ≤$targetLabel")
            SliceAction.PDF_TO_LONG_PNG -> Triple("${stem}_long.png", "image/png", "PDF → Long PNG")
            SliceAction.PDF_TO_GRAY_PDF -> Triple("${stem}_gray.pdf", "application/pdf", "Grayscale PDF")
            SliceAction.PDF_COMPRESS -> Triple(
                "${stem}_under_${targetLabel.replace(" ", "")}.pdf",
                "application/pdf",
                if (overrideTargetBytes != null) "PDF ≤$targetLabel" else "Compressed PDF",
            )
            SliceAction.PDF_MERGE -> Triple("${stem}_merged.pdf", "application/pdf", "Merged ${files.size} PDFs")
            SliceAction.PDF_ROTATE_90 -> Triple("${stem}_rotated.pdf", "application/pdf", "Rotated PDF 90°")
            SliceAction.PDF_INVERT -> Triple("${stem}_dark.pdf", "application/pdf", "Dark-mode PDF")
            SliceAction.PDF_FIRST_PAGE -> Triple("${stem}_page1.pdf", "application/pdf", "Extracted page 1")
            SliceAction.PDF_REVERSE -> Triple("${stem}_reversed.pdf", "application/pdf", "Reversed PDF")
            SliceAction.TO_ZIP -> Triple(
                if (files.size > 1) "lemonn_archive.zip" else "$stem.zip",
                "application/zip",
                "Compressed ZIP",
            )
            SliceAction.TO_GZIP -> Triple("${primary.displayName}.gz", "application/gzip", "GZIP compressed")
            SliceAction.GUNZIP -> {
                val restored = primary.displayName.removeSuffix(".gz").takeIf { it.isNotBlank() && it != primary.displayName } ?: "${stem}_unpacked"
                Triple(restored, "application/octet-stream", "GZIP extracted")
            }
            SliceAction.TO_TAR -> Triple(if (files.size > 1) "lemonn_archive.tar" else "$stem.tar", "application/x-tar", "Packed TAR")
            SliceAction.TO_TGZ -> Triple(if (files.size > 1) "lemonn_archive.tar.gz" else "$stem.tar.gz", "application/gzip", "Packed TAR.GZ")
            SliceAction.TO_MP4 -> Triple("${stem}_converted.mp4", AndroidMediaTarget.MP4_H264.mimeType, "$srcExt → MP4")
            SliceAction.TO_MP4_480P -> Triple("${stem}_480p.mp4", AndroidMediaTarget.MP4_480P.mimeType, "$srcExt → 480p")
            SliceAction.TO_MP4_720P -> Triple("${stem}_720p.mp4", AndroidMediaTarget.MP4_720P.mimeType, "$srcExt → 720p")
            SliceAction.TO_MP4_1080P -> Triple("${stem}_1080p.mp4", AndroidMediaTarget.MP4_1080P.mimeType, "$srcExt → 1080p")
            SliceAction.VIDEO_TO_GIF -> Triple("$stem.gif", "image/gif", "$srcExt → GIF")
            SliceAction.VIDEO_SPEED_2X -> Triple("${stem}_2x.mp4", AndroidMediaTarget.MP4_SPEED_2X.mimeType, "2× Speed MP4")
            SliceAction.VIDEO_TRIM_15S -> Triple("${stem}_15s.mp4", AndroidMediaTarget.MP4_TRIM_15S.mimeType, "Trimmed 15s")
            SliceAction.VIDEO_TRIM_30S -> Triple("${stem}_30s.mp4", AndroidMediaTarget.MP4_TRIM_30S.mimeType, "Trimmed 30s")
            SliceAction.VIDEO_ROTATE_90 -> Triple("${stem}_rotated.mp4", AndroidMediaTarget.MP4_ROTATE_90.mimeType, "Rotated 90°")
            SliceAction.VIDEO_GRAYSCALE -> Triple("${stem}_bw.mp4", AndroidMediaTarget.MP4_GRAY.mimeType, "B&W video")
            SliceAction.VIDEO_MUTE -> Triple("${stem}_muted.mp4", AndroidMediaTarget.MP4_MUTED.mimeType, "Audio removed")
            SliceAction.VIDEO_SNAPSHOT -> Triple("${stem}_frame.png", "image/png", "Video frame PNG")
            SliceAction.TO_M4A -> Triple("$stem.m4a", AndroidMediaTarget.M4A_AAC.mimeType, "$srcExt → M4A")
            SliceAction.AUDIO_TRIM_15S -> Triple("${stem}_15s.m4a", AndroidMediaTarget.M4A_TRIM_15S.mimeType, "Trimmed 15s")
            SliceAction.AUDIO_TRIM_30S -> Triple("${stem}_30s.m4a", AndroidMediaTarget.M4A_TRIM_30S.mimeType, "Trimmed 30s")
            SliceAction.AUDIO_TRIM_60S -> Triple("${stem}_60s.m4a", AndroidMediaTarget.M4A_TRIM_60S.mimeType, "Trimmed 60s")
            SliceAction.TO_WAV -> Triple("$stem.wav", "audio/wav", "$srcExt → WAV")
            SliceAction.TO_WAV_MONO -> Triple("${stem}_mono.wav", "audio/wav", "$srcExt → Mono WAV")
            SliceAction.TO_AIFF -> Triple("$stem.aiff", "audio/aiff", "$srcExt → AIFF")
            SliceAction.TO_PCM -> Triple("$stem.pcm", "application/octet-stream", "$srcExt → PCM")
            SliceAction.AUDIO_REVERSE -> Triple("${stem}_reversed.wav", "audio/wav", "Reversed audio")
            SliceAction.IMAGE_GRAYSCALE -> Triple("${stem}_gray.png", "image/png", "Grayscale")
            SliceAction.IMAGE_ROTATE_90 -> Triple("${stem}_rotated.png", "image/png", "Rotated 90°")
            SliceAction.IMAGE_REMOVE_BG -> Triple("${stem}_nobg.png", "image/png", "Background removed")
            SliceAction.IMAGE_COMPRESS_200KB -> Triple(
                "${stem}_under_${targetLabel.replace(" ", "")}.jpg",
                "image/jpeg",
                "Compressed ≤$targetLabel",
            )
            SliceAction.STRIP_METADATA -> {
                val ext = primary.displayName.substringAfterLast('.', "").lowercase()
                val fmt = when (ext) {
                    "jpg", "jpeg" -> AndroidImageFormat.JPG
                    "webp" -> AndroidImageFormat.WEBP
                    else -> AndroidImageFormat.PNG
                }
                Triple("${stem}_clean.${fmt.extension}", fmt.mimeType, "Metadata stripped")
            }
            else -> error("handled by dedicated screen or above: $action")
        }

        val totalInputBytes = if (files.size > 1 && action in setOf(SliceAction.TO_PDF, SliceAction.TO_ZIP, SliceAction.TO_TAR, SliceAction.TO_TGZ, SliceAction.PDF_MERGE)) {
            files.sumOf { it.sizeBytes }
        } else {
            primary.sizeBytes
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
                    SliceAction.TO_WEBP_LOSSLESS -> ImageEngine.convertImage(context, primary.uri, AndroidImageFormat.WEBP_LOSSLESS, outStream)
                    SliceAction.TO_BMP -> ImageEngine.convertImage(context, primary.uri, AndroidImageFormat.BMP, outStream)
                    SliceAction.TO_PDF -> ImageEngine.imagesToPdf(context, files.map { it.uri }, outStream)
                    SliceAction.DOC_TO_PDF -> PdfEngine.textToPdf(context, primary.uri, outStream)
                    SliceAction.DOC_TO_TXT -> DocumentEngine.toPlainTextFile(context, primary.uri, primary.displayName, outStream)
                    SliceAction.DOC_TO_HTML -> DocumentEngine.toHtmlFile(context, primary.uri, primary.displayName, outStream)
                    SliceAction.DOC_TO_MD -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, name -> DocumentEngine.toMarkdownString(raw, name) }
                    SliceAction.DOC_TO_CSV -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DocumentEngine.toCsvString(raw) }
                    SliceAction.DOC_CLEAN_SPACES -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DocumentEngine.cleanWhitespace(raw) }
                    SliceAction.DOC_SORT_LINES -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DocumentEngine.sortLines(raw) }
                    SliceAction.DOC_DEDUP_LINES -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DocumentEngine.dedupLines(raw) }
                    SliceAction.DOC_UPPERCASE -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DocumentEngine.toUpperCaseText(raw) }
                    SliceAction.OCR_TO_PDF -> {
                        val text = if (primary.category == FileCategory.PDF) PdfEngine.ocrPdfText(context, primary.uri) else VisionEngine.recognizeText(context, primary.uri)
                        if (text.isBlank()) throw IllegalStateException("No readable text detected.")
                        PdfEngine.writeTextToPdf(text, stem, outStream)
                    }
                    SliceAction.OCR_TO_DOCX -> {
                        val text = if (primary.category == FileCategory.PDF) PdfEngine.ocrPdfText(context, primary.uri) else VisionEngine.recognizeText(context, primary.uri)
                        if (text.isBlank()) throw IllegalStateException("No readable text detected.")
                        DocumentEngine.writeTextToDocx(text, stem, outStream)
                    }
                    SliceAction.PDF_TO_DOCX -> {
                        val text = PdfEngine.ocrPdfText(context, primary.uri)
                        if (text.isBlank()) throw IllegalStateException("No readable text detected in this PDF.")
                        DocumentEngine.writeTextToDocx(text, stem, outStream)
                    }
                    SliceAction.JSON_PRETTY -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DataFormatEngine.prettyPrintJson(raw) }
                    SliceAction.JSON_MINIFY -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DataFormatEngine.minifyJson(raw) }
                    SliceAction.JSON_TO_CSV -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DataFormatEngine.jsonToCsv(raw) }
                    SliceAction.CSV_TO_JSON -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DataFormatEngine.csvToJson(raw) }
                    SliceAction.JSON_TO_YAML -> DocumentEngine.writeTransformedFile(context, primary.uri, primary.displayName, outStream) { raw, _ -> DataFormatEngine.jsonToYaml(raw) }
                    SliceAction.VIDEO_COMPRESS_MB -> MediaEngine.compressVideoToTargetBytes(context, primary.uri, targetBytesEffective, outStream)
                    SliceAction.PDF_TO_LONG_PNG -> PdfEngine.renderLongPng(context, primary.uri, outStream)
                    SliceAction.PDF_TO_GRAY_PDF -> PdfEngine.toGrayscalePdf(context, primary.uri, outStream)
                    SliceAction.PDF_COMPRESS -> {
                        if (overrideTargetBytes != null) {
                            PdfEngine.compressToMaxBytes(context, primary.uri, targetBytesEffective, outStream)
                        } else {
                            PdfEngine.compressPdf(context, primary.uri, outStream)
                        }
                    }
                    SliceAction.PDF_MERGE -> PdfEngine.mergePdfs(context, files.map { it.uri }, outStream)
                    SliceAction.PDF_ROTATE_90 -> PdfEngine.rotate90Pdf(context, primary.uri, outStream)
                    SliceAction.PDF_INVERT -> PdfEngine.toInvertedPdf(context, primary.uri, outStream)
                    SliceAction.PDF_FIRST_PAGE -> PdfEngine.extractFirstPagePdf(context, primary.uri, outStream)
                    SliceAction.PDF_REVERSE -> PdfEngine.reversePdf(context, primary.uri, outStream)
                    SliceAction.TO_ZIP -> ArchiveEngine.compressToZip(context, files, outStream)
                    SliceAction.TO_GZIP -> ArchiveEngine.compressToGzip(context, primary, outStream)
                    SliceAction.GUNZIP -> ArchiveEngine.decompressGzip(context, primary, outStream)
                    SliceAction.TO_TAR -> ArchiveEngine.compressToTar(context, files, outStream)
                    SliceAction.TO_TGZ -> ArchiveEngine.compressToTarGz(context, files, outStream)
                    SliceAction.TO_MP4 -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_H264, outStream)
                    SliceAction.TO_MP4_480P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_480P, outStream)
                    SliceAction.TO_MP4_720P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_720P, outStream)
                    SliceAction.TO_MP4_1080P -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_1080P, outStream)
                    SliceAction.VIDEO_TO_GIF -> MediaEngine.videoToGif(context, primary.uri, outStream)
                    SliceAction.VIDEO_SPEED_2X -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_SPEED_2X, outStream)
                    SliceAction.VIDEO_TRIM_15S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_TRIM_15S, outStream)
                    SliceAction.VIDEO_TRIM_30S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_TRIM_30S, outStream)
                    SliceAction.VIDEO_ROTATE_90 -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_ROTATE_90, outStream)
                    SliceAction.VIDEO_GRAYSCALE -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_GRAY, outStream)
                    SliceAction.VIDEO_MUTE -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.MP4_MUTED, outStream)
                    SliceAction.VIDEO_SNAPSHOT -> MediaEngine.extractSnapshot(context, primary.uri, outStream)
                    SliceAction.TO_M4A -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_AAC, outStream)
                    SliceAction.AUDIO_TRIM_15S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_TRIM_15S, outStream)
                    SliceAction.AUDIO_TRIM_30S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_TRIM_30S, outStream)
                    SliceAction.AUDIO_TRIM_60S -> MediaEngine.transcode(context, primary.uri, AndroidMediaTarget.M4A_TRIM_60S, outStream)
                    SliceAction.TO_WAV -> MediaEngine.convertToWav(context, primary.uri, outStream)
                    SliceAction.TO_WAV_MONO -> MediaEngine.convertToMonoWav(context, primary.uri, outStream)
                    SliceAction.TO_AIFF -> MediaEngine.convertToAiff(context, primary.uri, outStream)
                    SliceAction.TO_PCM -> MediaEngine.convertToPcm(context, primary.uri, outStream)
                    SliceAction.AUDIO_REVERSE -> MediaEngine.reverseAudioToWav(context, primary.uri, outStream)
                    SliceAction.IMAGE_GRAYSCALE -> ImageEngine.toGrayscale(context, primary.uri, outStream)
                    SliceAction.IMAGE_ROTATE_90 -> ImageEngine.rotate90(context, primary.uri, outStream)
                    SliceAction.IMAGE_REMOVE_BG -> VisionEngine.removeBackgroundPng(context, primary.uri, outStream)
                    SliceAction.IMAGE_COMPRESS_200KB -> ImageEngine.compressToMaxBytes(context, primary.uri, targetBytesEffective.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), outStream)
                    SliceAction.STRIP_METADATA -> MetadataEngine.stripImageMetadata(context, primary.uri, primary.displayName, outStream)
                    SliceAction.PDF_TO_PNG,
                    SliceAction.PDF_TO_JPG,
                    SliceAction.PDF_TO_WEBP,
                    SliceAction.PDF_MANAGE_PAGES,
                    SliceAction.PDF_WATERMARK,
                    SliceAction.PDF_ESIGN,
                    SliceAction.IMAGE_EDIT,
                    SliceAction.QR_GENERATE,
                    SliceAction.ID_CARD_PDF,
                    SliceAction.AUDIO_STUDIO,
                    SliceAction.VAULT,
                    SliceAction.FIND_DUPLICATES,
                    SliceAction.DOC_SCAN,
                    SliceAction.VIDEO_TRIM_CUSTOM,
                    SliceAction.AUDIO_TRIM_CUSTOM,
                    SliceAction.ZIP_ENCRYPT,
                    SliceAction.ZIP_DECRYPT,
                    SliceAction.SHA256,
                    SliceAction.READ_QR,
                    SliceAction.OCR_TEXT,
                    SliceAction.PDF_OCR_TEXT,
                    SliceAction.COPY_BASE64,
                    SliceAction.COPY_NAME,
                    SliceAction.FILE_INFO,
                    SliceAction.DOC_COPY_TEXT,
                    SliceAction.DOC_STATS,
                    SliceAction.ZIP_LIST,
                    SliceAction.ZIP_AUDIT,
                    SliceAction.TAR_LIST,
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
                        inputSizeBytes = totalInputBytes,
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
                inputSizeBytes = totalInputBytes,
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
                actionName = action.name,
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
                    inputSizeBytes = totalInputBytes,
                ),
                historyEntry = null,
            )
        }
    }

    private fun runPdfToImages(
        context: Context,
        primary: PickedFileInfo,
        stem: String,
        action: SliceAction,
        settings: LemonnSettings,
    ): ConversionOutcome {
        val temp = File(context.cacheDir, "lemonn_pdf_${System.nanoTime()}.tmp")
        var targetCreated: OutputTarget? = null
        return try {
            val (isZip, pageCount) = temp.outputStream().use { out ->
                when (action) {
                    SliceAction.PDF_TO_WEBP -> PdfEngine.renderPagesWebp(context, primary.uri, stem, out)
                    SliceAction.PDF_TO_JPG -> PdfEngine.renderPages(context, primary.uri, stem, true, out)
                    else -> PdfEngine.renderPages(context, primary.uri, stem, false, out)
                }
            }
            val (fmtLabel, singleMime) = when (action) {
                SliceAction.PDF_TO_WEBP -> "WebP" to "image/webp"
                SliceAction.PDF_TO_JPG -> "JPG" to "image/jpeg"
                else -> "PNG" to "image/png"
            }
            val outName = if (isZip) "${stem}_pages_${fmtLabel.lowercase()}.zip" else "$stem.${fmtLabel.lowercase()}"
            val mimeType = if (isZip) "application/zip" else singleMime
            val summary = if (isZip) "PDF → $pageCount $fmtLabel" else "PDF → $fmtLabel"

            val target = OutputWriter.createTarget(context, outName, mimeType, settings)
            targetCreated = target
            target.openStream().use { out -> temp.inputStream().use { it.copyTo(out) } }
            target.finalize()

            val check = OutputVerifier.verify(context, target.uri, mimeType, target.displayName)
            if (!check.passed) {
                target.deleteOnFailure()
                return ConversionOutcome(
                    ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes),
                    null,
                )
            }

            ConversionOutcome(
                result = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, mimeType, inputSizeBytes = primary.sizeBytes),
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
                    actionName = action.name,
                ),
            )
        } catch (t: Throwable) {
            targetCreated?.deleteOnFailure()
            ConversionOutcome(
                ResultInfo(primary.displayName, 0L, settings.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "PDF render failed.", inputSizeBytes = primary.sizeBytes),
                null,
            )
        } finally {
            temp.delete()
        }
    }

    private fun runZipExtract(context: Context, primary: PickedFileInfo, settings: LemonnSettings): ConversionOutcome = try {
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
                inputSizeBytes = primary.sizeBytes,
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
                inputSizeBytes = primary.sizeBytes,
            ),
            historyEntry = null,
        )
    }

    private fun runMultiImageOcr(context: Context, files: List<PickedFileInfo>): ConversionOutcome = try {
        val text = VisionEngine.recognizeTextBatch(context, files.map { it.uri })
        if (text.isEmpty()) {
            ConversionOutcome(
                ResultInfo(
                    outputName = files.first().displayName,
                    outputSizeBytes = 0L,
                    savedLocation = "On-device",
                    checkPassed = false,
                    checkLabel = "No text",
                    errorMessage = "No readable text detected in the selected photo(s).",
                    inputSizeBytes = files.sumOf { it.sizeBytes },
                ),
                null,
            )
        } else {
            val size = text.toByteArray().size.toLong()
            val name = if (files.size == 1) files.first().displayName else "${files.size}_pages_ocr"
            ConversionOutcome(
                result = ResultInfo(
                    outputName = name,
                    outputSizeBytes = size,
                    savedLocation = "On-device",
                    checkPassed = true,
                    checkLabel = if (files.size == 1) "Passed" else "Passed (${files.size} pages)",
                    textPayload = text,
                    textPayloadLabel = "OCR Text",
                    inputSizeBytes = files.sumOf { it.sizeBytes },
                ),
                historyEntry = HistoryEntry(
                    id = UUID.randomUUID().toString(),
                    outputName = name,
                    summary = if (files.size == 1) "OCR scanned" else "OCR ${files.size} pages",
                    timestampMillis = System.currentTimeMillis(),
                    sizeBytes = size,
                    checkPassed = true,
                    savedLocation = "On-device",
                    actionName = SliceAction.OCR_TEXT.name,
                ),
            )
        }
    } catch (t: Throwable) {
        ConversionOutcome(
            ResultInfo(files.first().displayName, 0L, "On-device", false, "Failed", errorMessage = t.message ?: "OCR scan failed."),
            null,
        )
    }

    private fun runTextAction(context: Context, primary: PickedFileInfo, action: SliceAction): ConversionOutcome = try {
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
                        ResultInfo(primary.displayName, primary.sizeBytes, "Clipboard", false, "Too large", errorMessage = "Base64 clipboard copy supports files up to 512 KB.", inputSizeBytes = primary.sizeBytes),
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
                        if (opts.outWidth > 0 && opts.outHeight > 0) parts += "Dimensions: ${opts.outWidth}×${opts.outHeight}"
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
                        ResultInfo(primary.displayName, 0L, "On-device", false, "No QR", errorMessage = "No QR code found in this image.", inputSizeBytes = primary.sizeBytes),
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
                        ResultInfo(primary.displayName, 0L, "On-device", false, "No text", errorMessage = "No readable text detected in this image.", inputSizeBytes = primary.sizeBytes),
                        null,
                    )
                }
                label = "OCR Text"
                payload = text
                summary = "Text extracted"
            }
            SliceAction.DOC_COPY_TEXT -> {
                val cleaned = DocumentEngine.toPlainTextString(DocumentEngine.readTextSafely(context, primary.uri), primary.displayName)
                if (cleaned.isEmpty()) {
                    return ConversionOutcome(
                        ResultInfo(primary.displayName, 0L, "On-device", false, "Empty", errorMessage = "No readable text found in this file.", inputSizeBytes = primary.sizeBytes),
                        null,
                    )
                }
                label = "Extracted text"
                payload = cleaned
                summary = "Text extracted"
            }
            SliceAction.DOC_STATS -> {
                label = "Document stats"
                payload = DocumentEngine.computeStats(DocumentEngine.readTextSafely(context, primary.uri))
                summary = "Text stats"
            }
            SliceAction.ZIP_LIST -> {
                label = "ZIP contents"
                payload = ArchiveEngine.listZipContents(context, primary.uri)
                summary = "ZIP inspected"
            }
            SliceAction.ZIP_AUDIT -> {
                label = "ZIP security audit"
                payload = ArchiveEngine.auditZip(context, primary.uri, primary.sizeBytes)
                summary = "ZIP audited"
            }
            SliceAction.TAR_LIST -> {
                label = "TAR contents"
                payload = ArchiveEngine.listTarContents(context, primary.uri)
                summary = "TAR inspected"
            }
            SliceAction.PDF_OCR_TEXT -> {
                val text = PdfEngine.ocrPdfText(context, primary.uri)
                if (text.isEmpty()) {
                    return ConversionOutcome(
                        ResultInfo(primary.displayName, 0L, "On-device", false, "No text", errorMessage = "No readable text detected in this PDF.", inputSizeBytes = primary.sizeBytes),
                        null,
                    )
                }
                label = "PDF OCR Text"
                payload = text
                summary = "PDF text extracted"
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
                inputSizeBytes = primary.sizeBytes,
            ),
            historyEntry = HistoryEntry(
                id = UUID.randomUUID().toString(),
                outputName = primary.displayName,
                summary = summary,
                timestampMillis = System.currentTimeMillis(),
                sizeBytes = size,
                checkPassed = true,
                savedLocation = "On-device",
                actionName = action.name,
            ),
        )
    } catch (t: Throwable) {
        ConversionOutcome(
            ResultInfo(primary.displayName, 0L, "On-device", false, "Failed", errorMessage = t.message ?: "Action failed.", inputSizeBytes = primary.sizeBytes),
            null,
        )
    }
}
