// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.OutputStream

enum class AndroidImageFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val flattenAlphaToWhite: Boolean,
) {
    PNG("png", "image/png", "PNG", false),
    JPG("jpg", "image/jpeg", "JPG", true),
    WEBP("webp", "image/webp", "WebP", false),
    WEBP_LOSSLESS("webp", "image/webp", "WebP HQ", false),
    BMP("bmp", "image/bmp", "BMP", true),
}

object ImageEngine {
    fun loadBitmap(context: Context, uri: Uri): Bitmap {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } else {
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: throw IllegalStateException("Could not decode image.")
            applyExifOrientation(context, uri, decoded)
        }
        return raw
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    fun flattenOnWhite(source: Bitmap): Bitmap {
        if (!source.hasAlpha()) return source
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, null)
        return out
    }

    @Suppress("DEPRECATION")
    fun convertImage(
        context: Context,
        inputUri: Uri,
        format: AndroidImageFormat,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        val toEncode = if (format.flattenAlphaToWhite) flattenOnWhite(loaded) else loaded
        try {
            if (format == AndroidImageFormat.BMP) {
                encodeBmp24(toEncode, outputStream)
                outputStream.flush()
                return
            }
            val (compressFormat, quality) = when (format) {
                AndroidImageFormat.PNG -> Bitmap.CompressFormat.PNG to 100
                AndroidImageFormat.JPG -> Bitmap.CompressFormat.JPEG to 88
                AndroidImageFormat.WEBP -> {
                    val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        Bitmap.CompressFormat.WEBP
                    }
                    fmt to 85
                }
                AndroidImageFormat.WEBP_LOSSLESS -> {
                    val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSLESS
                    } else {
                        Bitmap.CompressFormat.WEBP
                    }
                    fmt to 100
                }
                AndroidImageFormat.BMP -> error("handled above")
            }
            val ok = toEncode.compress(compressFormat, quality, outputStream)
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to encode ${format.label} image.")
        } finally {
            if (toEncode !== loaded) toEncode.recycle()
            loaded.recycle()
        }
    }

    /** Encodes a Bitmap as a real uncompressed 24-bit Windows BMP (54-byte header + BGR rows). */
    internal fun encodeBmp24(bitmap: Bitmap, outputStream: OutputStream) {
        val w = bitmap.width
        val h = bitmap.height
        val rowBytes = ((w * 3 + 3) / 4) * 4
        val imageSize = rowBytes * h
        val fileSize = 54 + imageSize
        val header = java.nio.ByteBuffer.allocate(54).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            put('B'.code.toByte())
            put('M'.code.toByte())
            putInt(fileSize)
            putInt(0) // reserved
            putInt(54) // pixel data offset
            putInt(40) // BITMAPINFOHEADER size
            putInt(w)
            putInt(h)
            putShort(1) // planes
            putShort(24) // bpp
            putInt(0) // BI_RGB (no compression)
            putInt(imageSize)
            putInt(2835) // ~72 DPI
            putInt(2835)
            putInt(0)
            putInt(0)
        }
        outputStream.write(header.array())
        val pixels = IntArray(w)
        val row = ByteArray(rowBytes)
        for (y in h - 1 downTo 0) {
            bitmap.getPixels(pixels, 0, w, 0, y, w, 1)
            var idx = 0
            for (x in 0 until w) {
                val p = pixels[x]
                row[idx++] = (p and 0xFF).toByte() // B
                row[idx++] = ((p ushr 8) and 0xFF).toByte() // G
                row[idx++] = ((p ushr 16) and 0xFF).toByte() // R
            }
            while (idx < rowBytes) row[idx++] = 0
            outputStream.write(row)
        }
    }

    fun imagesToPdf(
        context: Context,
        inputUris: List<Uri>,
        outputStream: OutputStream,
    ) {
        if (inputUris.isEmpty()) throw IllegalArgumentException("No images selected for PDF.")
        val pdf = PdfDocument()
        try {
            inputUris.forEachIndexed { index, uri ->
                val raw = loadBitmap(context, uri)
                val flat = flattenOnWhite(raw)
                try {
                    val maxSide = 1654f // Crisp ~200 DPI A4 scale without blowing up memory
                    val scale = minOf(1f, maxSide / maxOf(flat.width, flat.height).toFloat())
                    val pageW = (flat.width * scale).toInt().coerceAtLeast(1)
                    val pageH = (flat.height * scale).toInt().coerceAtLeast(1)
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                    val page = pdf.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)
                    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(flat, pageW, pageH, true) else flat
                    page.canvas.drawBitmap(scaled, 0f, 0f, null)
                    if (scaled !== flat) scaled.recycle()
                    pdf.finishPage(page)
                } finally {
                    if (flat !== raw) flat.recycle()
                    raw.recycle()
                }
            }
            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    fun toGrayscale(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val loaded = loadBitmap(context, inputUri)
        val out = Bitmap.createBitmap(loaded.width, loaded.height, Bitmap.Config.ARGB_8888)
        try {
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            }
            Canvas(out).drawBitmap(loaded, 0f, 0f, paint)
            val ok = out.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to save grayscale image.")
        } finally {
            out.recycle()
            loaded.recycle()
        }
    }

    fun rotate90(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val loaded = loadBitmap(context, inputUri)
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(loaded, 0, 0, loaded.width, loaded.height, matrix, true)
        try {
            val ok = rotated.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to save rotated image.")
        } finally {
            if (rotated !== loaded) rotated.recycle()
            loaded.recycle()
        }
    }

    /** Binary-searches JPEG quality (and downscales if needed) so output fits <= targetBytes. */
    fun compressToMaxBytes(
        context: Context,
        inputUri: Uri,
        targetBytes: Int,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        var working = flattenOnWhite(loaded)
        if (working !== loaded) loaded.recycle()
        var best: ByteArray? = null
        try {
            for (pass in 0 until 7) {
                var low = 15
                var high = 92
                var passBest: ByteArray? = null
                repeat(6) {
                    val mid = (low + high) / 2
                    val baos = ByteArrayOutputStream()
                    working.compress(Bitmap.CompressFormat.JPEG, mid, baos)
                    val data = baos.toByteArray()
                    if (data.size <= targetBytes) {
                        passBest = data
                        low = mid + 1
                    } else {
                        val prev = passBest
                        if (prev == null || data.size < prev.size) passBest = data
                        high = mid - 1
                    }
                }
                val candidate = passBest
                if (candidate != null) {
                    if (candidate.size <= targetBytes) {
                        outputStream.write(candidate)
                        outputStream.flush()
                        return
                    }
                    val prevBest = best
                    if (prevBest == null || candidate.size < prevBest.size) best = candidate
                }
                if (maxOf(working.width, working.height) <= 320) break
                val nextW = (working.width * 0.8f).toInt().coerceAtLeast(1)
                val nextH = (working.height * 0.8f).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(working, nextW, nextH, true)
                if (scaled !== working) {
                    working.recycle()
                    working = scaled
                }
            }
            val finalBytes = best ?: ByteArrayOutputStream().also {
                working.compress(Bitmap.CompressFormat.JPEG, 25, it)
            }.toByteArray()
            outputStream.write(finalBytes)
            outputStream.flush()
        } finally {
            working.recycle()
        }
    }
}
