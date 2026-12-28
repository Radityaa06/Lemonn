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
                    else -> VerificationResult(false, "Failed (ZIP)", sizeBytes, "Generated ZIP archive could not be read.")
                }
            }

            lowerMime.startsWith("video/") || lowerMime.startsWith("audio/") || ext in setOf("mp4", "m4a") -> {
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
