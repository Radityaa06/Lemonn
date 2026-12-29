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

    /** Compresses a single file into a standard .gz stream. */
    fun compressToGzip(context: Context, file: PickedFileInfo, outputStream: OutputStream) {
        val input = context.contentResolver.openInputStream(file.uri)
            ?: throw IllegalStateException("Could not read ${file.displayName}")
        val buf = ByteArray(64 * 1024)
        java.util.zip.GZIPOutputStream(BufferedOutputStream(outputStream)).use { gzos ->
            input.use { stream ->
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    gzos.write(buf, 0, read)
                }
            }
            gzos.finish()
        }
    }

    /** Decompresses a .gz file with a 100 MB safety cap against gzip bombs. */
    fun decompressGzip(context: Context, file: PickedFileInfo, outputStream: OutputStream) {
        val input = context.contentResolver.openInputStream(file.uri)
            ?: throw IllegalStateException("Could not open ${file.displayName}")
        val buf = ByteArray(64 * 1024)
        var total = 0L
        java.util.zip.GZIPInputStream(input).use { gzis ->
            BufferedOutputStream(outputStream).use { out ->
                while (true) {
                    val read = gzis.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_EXTRACT_BYTES) {
                        throw IllegalStateException("GZIP exceeds 100 MB decompression safety limit.")
                    }
                    out.write(buf, 0, read)
                }
                out.flush()
            }
        }
        if (total <= 0L) throw IllegalStateException("Decompressed file is empty.")
    }

    /** Writes a real POSIX ustar TAR archive (512-byte headers + 512-byte aligned payloads). */
    fun compressToTar(context: Context, files: List<PickedFileInfo>, outputStream: OutputStream) {
        if (files.isEmpty()) throw IllegalArgumentException("No files selected for TAR.")
        val used = mutableSetOf<String>()
        val buf = ByteArray(64 * 1024)
        val out = BufferedOutputStream(outputStream)
        files.forEach { file ->
            val temp = java.io.File(context.cacheDir, "lemonn_tar_${System.nanoTime()}.tmp")
            try {
                val input = context.contentResolver.openInputStream(file.uri)
                    ?: throw IllegalStateException("Could not read ${file.displayName}")
                var size = 0L
                input.use { src ->
                    temp.outputStream().use { dst ->
                        while (true) {
                            val r = src.read(buf)
                            if (r <= 0) break
                            dst.write(buf, 0, r)
                            size += r
                        }
                    }
                }
                val clean = makeUniqueName(sanitizeEntryName(file.displayName).take(95), used)
                out.write(buildTarHeader(clean, size))
                temp.inputStream().use { src ->
                    while (true) {
                        val r = src.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                }
                val pad = ((512L - (size % 512L)) % 512L).toInt()
                if (pad > 0) out.write(ByteArray(pad))
            } finally {
                temp.delete()
            }
        }
        out.write(ByteArray(1024)) // end-of-archive zero blocks
        out.flush()
    }

    /** Writes a .tar.gz archive combining POSIX TAR + GZIP. */
    fun compressToTarGz(context: Context, files: List<PickedFileInfo>, outputStream: OutputStream) {
        java.util.zip.GZIPOutputStream(BufferedOutputStream(outputStream)).use { gzos ->
            compressToTar(context, files, gzos)
            gzos.finish()
        }
    }

    internal fun buildTarHeader(name: String, sizeBytes: Long): ByteArray {
        val h = ByteArray(512)
        val nameBytes = name.toByteArray(Charsets.UTF_8).take(100).toByteArray()
        System.arraycopy(nameBytes, 0, h, 0, nameBytes.size)
        fun writeOctal(value: Long, offset: Int, len: Int) {
            val s = java.lang.Long.toOctalString(value).padStart(len - 1, '0').takeLast(len - 1)
            s.toByteArray(Charsets.US_ASCII).copyInto(h, offset)
            h[offset + len - 1] = 0
        }
        writeOctal(0b110_100_100L, 100, 8) // 0644
        writeOctal(0L, 108, 8)
        writeOctal(0L, 116, 8)
        writeOctal(sizeBytes, 124, 12)
        writeOctal(System.currentTimeMillis() / 1000L, 136, 12)
        for (i in 148 until 156) h[i] = ' '.code.toByte()
        h[156] = '0'.code.toByte() // regular file
        "ustar\u000000".toByteArray(Charsets.US_ASCII).copyInto(h, 257)
        val checksum = h.sumOf { (it.toInt() and 0xFF) }.toLong()
        val chkStr = java.lang.Long.toOctalString(checksum).padStart(6, '0').takeLast(6)
        chkStr.toByteArray(Charsets.US_ASCII).copyInto(h, 148)
        h[154] = 0
        h[155] = ' '.code.toByte()
        return h
    }

    /** Safely inspects a TAR archive without extracting any bytes. */
    fun listTarContents(context: Context, inputUri: android.net.Uri): String {
        val input = context.contentResolver.openInputStream(inputUri)
            ?: throw IllegalStateException("Could not open TAR archive.")
        val header = ByteArray(512)
        val rows = mutableListOf<String>()
        var totalSize = 0L
        input.buffered(64 * 1024).use { stream ->
            while (rows.size < 250) {
                var read = 0
                while (read < 512) {
                    val r = stream.read(header, read, 512 - read)
                    if (r <= 0) break
                    read += r
                }
                if (read < 512 || header.all { it == 0.toByte() }) break
                val name = String(header, 0, 100, Charsets.UTF_8).substringBefore('\u0000').trim()
                val sizeOct = String(header, 124, 12, Charsets.US_ASCII).substringBefore('\u0000').trim()
                val size = sizeOct.toLongOrNull(8) ?: 0L
                if (name.isNotEmpty()) {
                    val safeTag = if (isSafeZipEntryName(name)) "" else " [UNSAFE]"
                    rows += "• $name (${formatFileSize(size)})$safeTag"
                    totalSize += size
                }
                val skipBytes = size + ((512L - (size % 512L)) % 512L)
                var remaining = skipBytes
                while (remaining > 0L) {
                    val skipped = stream.skip(remaining)
                    if (skipped <= 0L) {
                        if (stream.read() < 0) break
                        remaining--
                    } else {
                        remaining -= skipped
                    }
                }
            }
        }
        if (rows.isEmpty()) throw IllegalStateException("TAR archive is empty or unreadable.")
        return buildString {
            appendLine("${rows.size} file(s) · ${formatFileSize(totalSize)}")
            appendLine()
            rows.forEach { appendLine(it) }
        }.trim()
    }

    /** Security audit for a ZIP archive: checks path traversal, zip-bomb ratio, and file stats. */
    fun auditZip(context: Context, inputUri: android.net.Uri, archiveBytes: Long): String {
        val stream = context.contentResolver.openInputStream(inputUri)
            ?: throw IllegalStateException("Could not open ZIP archive.")
        var fileCount = 0
        var unsafePaths = 0
        var totalUnpacked = 0L
        var largestName = ""
        var largestSize = 0L
        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!isSafeZipEntryName(entry.name)) {
                        unsafePaths++
                    }
                    if (!entry.isDirectory) {
                        fileCount++
                        val s = entry.size.takeIf { it >= 0L } ?: 0L
                        totalUnpacked += s
                        if (s > largestSize) {
                            largestSize = s
                            largestName = entry.name
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        val ratio = if (archiveBytes > 0L && totalUnpacked > 0L) totalUnpacked.toDouble() / archiveBytes.toDouble() else 0.0
        val status = when {
            unsafePaths > 0 -> "WARNING: Unsafe path(s) detected"
            ratio >= 50.0 -> "CAUTION: Very high compression ratio"
            else -> "Clean — no traversal issues"
        }
        return buildString {
            appendLine("Security: $status")
            appendLine("Files: $fileCount")
            appendLine("Unsafe paths: $unsafePaths")
            if (totalUnpacked > 0L) appendLine("Unpacked size: ${formatFileSize(totalUnpacked)}")
            if (ratio > 0.0) appendLine(String.format(java.util.Locale.US, "Ratio: %.1fx", ratio))
            if (largestName.isNotEmpty()) appendLine("Largest: $largestName (${formatFileSize(largestSize)})")
        }.trim()
    }
}
