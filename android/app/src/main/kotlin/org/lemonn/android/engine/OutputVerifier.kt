// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.util.zip.ZipInputStream

data class VerificationResult(
    val passed: Boolean,
    val label: String,
    val sizeBytes: Long,
    val error: String? = null,
)

object OutputVerifier {
    fun verify(context: Context, uri: Uri, mimeType: String, displayName: String): VerificationResult {
        val resolver = context.contentResolver
        val sizeBytes = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L).let { length ->
            if (length >= 0L) length
            else {
                runCatching {
                    resolver.openInputStream(uri)?.use { input ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                        }
                        total
                    } ?: 0L
                }.getOrDefault(0L)
            }
        }

        if (sizeBytes <= 0L) {
            return VerificationResult(false, "Failed (empty)", 0L, "Output file is 0 bytes.")
        }

        val lowerMime = mimeType.lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()

        return when {
            lowerMime == "image/gif" || ext == "gif" -> {
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { input ->
                        val hdr = ByteArray(6)
                        val r = input.read(hdr)
                        val tag = String(hdr, 0, r.coerceAtLeast(0), Charsets.US_ASCII)
                        tag == "GIF89a" || tag == "GIF87a"
                    } ?: false
                }.getOrDefault(false)
                if (ok && sizeBytes > 64L) VerificationResult(true, "Passed (GIF)", sizeBytes)
                else VerificationResult(false, "Failed (GIF)", sizeBytes, "Generated GIF header is invalid.")
            }

            ext == "docx" || lowerMime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                var hasDocXml = false
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { raw ->
                        ZipInputStream(raw).use { zis ->
                            while (true) {
                                val entry = zis.nextEntry ?: break
                                if (entry.name == "word/document.xml") {
                                    hasDocXml = true
                                    break
                                }
                                zis.closeEntry()
                            }
                        }
                    }
                    hasDocXml
                }.getOrDefault(false)
                if (ok) VerificationResult(true, "Passed (DOCX)", sizeBytes)
                else VerificationResult(false, "Failed (DOCX)", sizeBytes, "Generated DOCX is missing document.xml.")
            }

            lowerMime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    opts.outWidth > 0 && opts.outHeight > 0
                }.getOrDefault(false)
                if (ok) VerificationResult(true, "Passed (${opts.outWidth}×${opts.outHeight})", sizeBytes)
                else VerificationResult(false, "Failed (image)", sizeBytes, "Generated image could not be decoded.")
            }

            lowerMime == "application/pdf" || ext == "pdf" -> {
                val pageCount = runCatching {
                    resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { it.pageCount }
                    } ?: 0
                }.getOrDefault(0)
                if (pageCount > 0) {
                    val plural = if (pageCount == 1) "1 page" else "$pageCount pages"
                    VerificationResult(true, "Passed ($plural)", sizeBytes)
                } else {
                    VerificationResult(false, "Failed (PDF)", sizeBytes, "Generated PDF has 0 readable pages.")
                }
            }

            lowerMime == "application/zip" || ext == "zip" -> {
                var entries = 0
                var unsafeEntry: String? = null
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { raw ->
                        ZipInputStream(raw).use { zis ->
                            while (true) {
                                val entry = zis.nextEntry ?: break
                                val name = entry.name
                                if (name.startsWith("/") || name.split('/', '\\').contains("..")) {
                                    unsafeEntry = name
                                    break
                                }
                                entries++
                                zis.closeEntry()
                            }
                        }
                    }
                    unsafeEntry == null && entries > 0
                }.getOrDefault(false)
                when {
                    unsafeEntry != null -> VerificationResult(false, "Blocked", sizeBytes, "Unsafe ZIP entry: $unsafeEntry")
                    ok -> {
                        val plural = if (entries == 1) "1 file" else "$entries files"
                        VerificationResult(true, "Passed ($plural)", sizeBytes)
                    }
                    else -> {
                        // AES-256 zip4j archives can confuse java.util.zip.ZipInputStream; verify PK signature
                        val pkOk = runCatching {
                            resolver.openInputStream(uri)?.use { input ->
                                input.read() == 0x50 && input.read() == 0x4B
                            } ?: false
                        }.getOrDefault(false)
                        if (pkOk && sizeBytes > 22L) VerificationResult(true, "Passed (ZIP)", sizeBytes)
                        else VerificationResult(false, "Failed (ZIP)", sizeBytes, "Generated ZIP archive could not be read.")
                    }
                }
            }

            lowerMime == "audio/aiff" || ext == "aiff" || ext == "aif" -> {
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { input ->
                        val hdr = ByteArray(12)
                        val r = input.read(hdr)
                        r == 12 &&
                            String(hdr, 0, 4, Charsets.US_ASCII) == "FORM" &&
                            String(hdr, 8, 4, Charsets.US_ASCII) == "AIFF"
                    } ?: false
                }.getOrDefault(false)
                if (ok && sizeBytes > 54L) VerificationResult(true, "Passed (AIFF)", sizeBytes)
                else VerificationResult(false, "Failed (AIFF)", sizeBytes, "Generated AIFF header is invalid.")
            }

            lowerMime == "application/gzip" || ext == "gz" || ext == "tgz" -> {
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { input ->
                        val b0 = input.read()
                        val b1 = input.read()
                        b0 == 0x1F && b1 == 0x8B
                    } ?: false
                }.getOrDefault(false)
                if (ok) VerificationResult(true, "Passed (GZIP)", sizeBytes)
                else VerificationResult(false, "Failed (GZIP)", sizeBytes, "Generated GZIP header is invalid.")
            }

            lowerMime == "application/x-tar" || ext == "tar" -> {
                val ok = runCatching {
                    resolver.openInputStream(uri)?.use { input ->
                        val hdr = ByteArray(512)
                        var r = 0
                        while (r < 512) {
                            val n = input.read(hdr, r, 512 - r)
                            if (n <= 0) break
                            r += n
                        }
                        r == 512 && String(hdr, 257, 5, Charsets.US_ASCII) == "ustar"
                    } ?: false
                }.getOrDefault(false)
                if (ok) VerificationResult(true, "Passed (TAR)", sizeBytes)
                else VerificationResult(false, "Failed (TAR)", sizeBytes, "Generated TAR archive header is invalid.")
            }

            ext == "pcm" -> VerificationResult(true, "Passed (PCM)", sizeBytes)

            lowerMime.startsWith("video/") || lowerMime.startsWith("audio/") || ext in setOf("mp4", "m4a", "wav") -> {
                val retriever = MediaMetadataRetriever()
                val durationMs = try {
                    retriever.setDataSource(context, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } catch (_: Throwable) {
                    0L
                } finally {
                    runCatching { retriever.release() }
                }
                if (durationMs > 0L) {
                    val secs = String.format(java.util.Locale.US, "%.1fs", durationMs / 1000.0)
                    VerificationResult(true, "Passed ($secs)", sizeBytes)
                } else {
                    VerificationResult(false, "Failed (media)", sizeBytes, "Generated audio/video has invalid duration.")
                }
            }

            else -> VerificationResult(true, "Passed", sizeBytes)
        }
    }
}
