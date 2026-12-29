// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.webkit.MimeTypeMap
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.saf.OutputWriter
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipExtractSummary(
    val extractedCount: Int,
    val totalBytes: Long,
    val folderLabel: String,
    val namesPreview: List<String>,
)

object ArchiveEngine {
    private const val MAX_EXTRACT_ENTRIES = 100
    private const val MAX_EXTRACT_BYTES = 100L * 1024L * 1024L

    fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.startsWith("\\")) return false
        val parts = name.split('/', '\\')
        return parts.none { it == ".." || it.contains('\u0000') }
    }

    fun sanitizeEntryName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "")
            .trim()
        return base.ifEmpty { "file" }
    }

    /** Lists ZIP entries safely without extracting them. */
    fun listZipContents(context: Context, inputUri: android.net.Uri): String {
        val stream = context.contentResolver.openInputStream(inputUri)
            ?: throw IllegalStateException("Could not open ZIP archive.")
        val rows = mutableListOf<String>()
        var totalSize = 0L
        var unsafeCount = 0
        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                while (rows.size < 250) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (!isSafeZipEntryName(name)) {
                        unsafeCount++
                        zis.closeEntry()
                        continue
                    }
                    if (!entry.isDirectory) {
                        val size = entry.size.takeIf { it >= 0L } ?: 0L
                        totalSize += size
                        val sizePart = if (size > 0L) " (${formatFileSize(size)})" else ""
                        rows += "• $name$sizePart"
                    }
                    zis.closeEntry()
                }
            }
        }
        if (rows.isEmpty() && unsafeCount == 0) {
            throw IllegalStateException("ZIP archive is empty or unreadable.")
        }
        return buildString {
            appendLine("${rows.size} file(s)" + if (totalSize > 0L) " · ${formatFileSize(totalSize)}" else "")
            if (unsafeCount > 0) appendLine("Skipped $unsafeCount unsafe path(s).")
            appendLine()
            rows.forEach { appendLine(it) }
        }.trim()
    }

    /** Safely extracts a ZIP archive to the configured output folder (Downloads/Lemonn or SAF tree). */
    fun extractZipSafely(
        context: Context,
        inputUri: android.net.Uri,
        settings: LemonnSettings,
    ): ZipExtractSummary {
        val stream = context.contentResolver.openInputStream(inputUri)
            ?: throw IllegalStateException("Could not open ZIP archive.")
        val usedNames = mutableSetOf<String>()
        val extractedNames = mutableListOf<String>()
        var totalBytes = 0L
        var folderLabel = settings.outputFolderLabel
        val buffer = ByteArray(64 * 1024)

        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (!isSafeZipEntryName(name)) {
                        zis.closeEntry()
                        throw SecurityException("Blocked unsafe ZIP path: $name")
                    }
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    if (extractedNames.size >= MAX_EXTRACT_ENTRIES) {
                        zis.closeEntry()
                        throw IllegalStateException("ZIP exceeds safety limit of $MAX_EXTRACT_ENTRIES files.")
                    }
                    val cleanName = makeUniqueName(sanitizeEntryName(name), usedNames)
                    val ext = cleanName.substringAfterLast('.', "").lowercase()
                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    val target = OutputWriter.createTarget(context, cleanName, mime, settings)
                    folderLabel = target.folderLabel
                    try {
                        target.openStream().use { out ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                totalBytes += read
                                if (totalBytes > MAX_EXTRACT_BYTES) {
                                    throw IllegalStateException("ZIP exceeds safety limit of 100 MB extracted.")
                                }
                                out.write(buffer, 0, read)
                            }
                            out.flush()
                        }
                        target.finalize()
                        extractedNames += target.displayName
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        throw t
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
        }
        if (extractedNames.isEmpty()) {
            throw IllegalStateException("No files found to extract in this ZIP.")
        }
        return ZipExtractSummary(
            extractedCount = extractedNames.size,
            totalBytes = totalBytes,
            folderLabel = folderLabel,
            namesPreview = extractedNames.take(12),
        )
    }

    fun compressToZip(
        context: Context,
        files: List<PickedFileInfo>,
        outputStream: OutputStream,
    ) {
        if (files.isEmpty()) throw IllegalArgumentException("No files selected to zip.")
        val usedNames = mutableSetOf<String>()
        val buffer = ByteArray(64 * 1024)

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            files.forEach { file ->
                val cleanName = sanitizeEntryName(file.displayName)
                val entryName = makeUniqueName(cleanName, usedNames)
                zos.putNextEntry(ZipEntry(entryName))
                val input = context.contentResolver.openInputStream(file.uri)
                    ?: throw IllegalStateException("Could not read ${file.displayName}")
                input.use { stream ->
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()
            }
            zos.finish()
        }
    }

    internal fun makeUniqueName(candidate: String, used: MutableSet<String>): String {
        if (used.add(candidate)) return candidate
        val dot = candidate.lastIndexOf('.')
        val stem = if (dot > 0) candidate.substring(0, dot) else candidate
        val ext = if (dot > 0) candidate.substring(dot) else ""
        var counter = 2
        while (true) {
            val next = "${stem}_$counter$ext"
            if (used.add(next)) return next
            counter++
        }
    }
}
