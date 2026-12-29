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

enum class CropPreset(val label: String, val ratioW: Float?, val ratioH: Float?, val fixedW: Int? = null, val fixedH: Int? = null) {
    ORIGINAL("Original", null, null),
    SQUARE("1:1", 1f, 1f),
    PORTRAIT("4:5", 4f, 5f),
    WIDE("16:9", 16f, 9f),
    PASSPORT("Passport 35×45", 35f, 45f, fixedW = 413, fixedH = 531),
}

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Crisp Color"),
    BW("B&W Scan"),
}

object ImageEngine {
    private const val MAX_DECODE_SIDE = 4096

    fun loadBitmap(context: Context, uri: Uri, maxSide: Int = MAX_DECODE_SIDE): Bitmap {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > maxSide && maxSide > 0) {
                    val scale = maxSide.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            // OOM-safe two-pass decode for API 26–27 handling 50MP/108MP camera images cleanly
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sampleSize = 1
            val largest = maxOf(bounds.outWidth, bounds.outHeight)
            while (largest / sampleSize > maxSide && sampleSize < 32) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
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

    /** Applies crop/passport, resize, brightness/contrast, and optional watermark text. */
    fun applyPhotoEdits(
        source: Bitmap,
        cropPreset: CropPreset,
        scalePercent: Int = 100,
        brightness: Float = 0f,   // -100..100
        contrast: Float = 1f,     // 0.5..1.8
        watermarkText: String = "",
    ): Bitmap {
        // 1. Center crop to requested aspect ratio
        val cropped = if (cropPreset.ratioW != null && cropPreset.ratioH != null) {
            val targetRatio = cropPreset.ratioW / cropPreset.ratioH
            val srcRatio = source.width.toFloat() / source.height.coerceAtLeast(1)
            val cropW: Int
            val cropH: Int
            if (srcRatio > targetRatio) {
                cropH = source.height
                cropW = (cropH * targetRatio).toInt().coerceIn(1, source.width)
            } else {
                cropW = source.width
                cropH = (cropW / targetRatio).toInt().coerceIn(1, source.height)
            }
            val left = ((source.width - cropW) / 2).coerceAtLeast(0)
            val top = ((source.height - cropH) / 2).coerceAtLeast(0)
            Bitmap.createBitmap(source, left, top, cropW, cropH)
        } else {
            source
        }

        // 2. Target dimensions (Passport uses exact 413×531 @ 300 DPI for 35×45 mm)
        val pct = scalePercent.coerceIn(10, 200) / 100f
        val outW = (cropPreset.fixedW ?: (cropped.width * pct).toInt()).coerceIn(64, 4096)
        val outH = (cropPreset.fixedH ?: (cropped.height * pct).toInt()).coerceIn(64, 4096)

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)

        // 3. Brightness + contrast color matrix
        val c = contrast.coerceIn(0.4f, 2.0f)
        val t = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-100f, 100f)
        val cm = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(cropped, null, android.graphics.Rect(0, 0, outW, outH), paint)
        if (cropped !== source) cropped.recycle()

        // 4. Optional watermark text
        val mark = watermarkText.trim()
        if (mark.isNotEmpty()) {
            val textSize = (minOf(outW, outH) * 0.055f).coerceIn(16f, 96f)
            val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(170, 255, 255, 255)
                this.textSize = textSize
                isFakeBoldText = true
                textAlign = Paint.Align.RIGHT
                setShadowLayer(4f, 0f, 2f, Color.argb(160, 0, 0, 0))
            }
            val pad = textSize * 0.7f
            canvas.drawText(mark, outW - pad, outH - pad, wp)
        }
        return result
    }

    /** Applies document-scanner filter (Original / Crisp Color / B&W Scan). */
    fun applyScanFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val cm = when (filter) {
            ScanFilter.ENHANCED -> {
                ColorMatrix().apply { setSaturation(1.12f) }.also { m ->
                    val c = 1.28f
                    val t = (-0.5f * c + 0.5f) * 255f + 12f
                    m.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                c, 0f, 0f, 0f, t,
                                0f, c, 0f, 0f, t,
                                0f, 0f, c, 0f, t,
                                0f, 0f, 0f, 1f, 0f,
                            ),
                        ),
                    )
                }
            }
            ScanFilter.BW -> {
                ColorMatrix().apply { setSaturation(0f) }.also { m ->
                    val c = 1.65f
                    val t = (-0.5f * c + 0.5f) * 255f + 22f
                    m.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                c, 0f, 0f, 0f, t,
                                0f, c, 0f, 0f, t,
                                0f, 0f, c, 0f, t,
                                0f, 0f, 0f, 1f, 0f,
                            ),
                        ),
                    )
                }
            }
            ScanFilter.ORIGINAL -> ColorMatrix()
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Generates a print-ready 4×6" (1200×1800 px @ 300 DPI) Passport Photo sheet
     * with 6-up or 8-up 35×45 mm photos and thin light-gray cutting guides.
     */
    fun createPassportSheet(
        context: Context,
        inputUri: Uri,
        copies: Int, // 6 or 8
        brightness: Float = 0f,
        contrast: Float = 1f,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        val single = applyPhotoEdits(loaded, CropPreset.PASSPORT, scalePercent = 100, brightness = brightness, contrast = contrast)
        val sheetW = 1200 // 4 inches * 300 DPI
        val sheetH = 1800 // 6 inches * 300 DPI
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)
            val cols = 2
            val rows = if (copies >= 8) 4 else 3
            val cellW = 413 // exact 35 mm @ 300 DPI
            val cellH = 531 // exact 45 mm @ 300 DPI
            val gapX = 28
            val gapY = 24
            // If 8-up (4 rows), scale slightly to fit cleanly inside 6 inches with margins
            val maxFitH = ((sheetH - 120 - gapY * (rows - 1)) / rows).coerceAtMost(cellH)
            val drawW = ((cellW.toFloat() / cellH) * maxFitH).toInt()
            val drawH = maxFitH
            val totalW = cols * drawW + (cols - 1) * gapX
            val totalH = rows * drawH + (rows - 1) * gapY
            val startX = (sheetW - totalW) / 2
            val startY = (sheetH - totalH) / 2

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CCCCCC")
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val left = startX + c * (drawW + gapX)
                    val top = startY + r * (drawH + gapY)
                    val dst = android.graphics.Rect(left, top, left + drawW, top + drawH)
                    canvas.drawBitmap(single, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    canvas.drawRect(dst, borderPaint)
                }
            }
            val ok = sheet.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to encode passport sheet.")
        } finally {
            sheet.recycle()
            if (single !== loaded) single.recycle()
            loaded.recycle()
        }
    }

    fun editAndSaveImage(
        context: Context,
        inputUri: Uri,
        cropPreset: CropPreset,
        scalePercent: Int,
        brightness: Float,
        contrast: Float,
        watermarkText: String,
        asPng: Boolean,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        val edited = applyPhotoEdits(loaded, cropPreset, scalePercent, brightness, contrast, watermarkText)
        try {
            val ok = if (asPng) {
                edited.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            } else {
                edited.compress(Bitmap.CompressFormat.JPEG, 92, outputStream)
            }
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to save edited photo.")
        } finally {
            if (edited !== loaded) edited.recycle()
            loaded.recycle()
        }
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
            putInt(0)
            putInt(54)
            putInt(40)
            putInt(w)
            putInt(h)
            putShort(1)
            putShort(24)
            putInt(0)
            putInt(imageSize)
            putInt(2835)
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
                row[idx++] = (p and 0xFF).toByte()
                row[idx++] = ((p ushr 8) and 0xFF).toByte()
                row[idx++] = ((p ushr 16) and 0xFF).toByte()
            }
            while (idx < rowBytes) row[idx++] = 0
            outputStream.write(row)
        }
    }

    fun imagesToPdf(context: Context, inputUris: List<Uri>, outputStream: OutputStream) {
        if (inputUris.isEmpty()) throw IllegalArgumentException("No images selected for PDF.")
        val pdf = PdfDocument()
        try {
            inputUris.forEachIndexed { index, uri ->
                val raw = loadBitmap(context, uri)
                val flat = flattenOnWhite(raw)
                try {
                    val maxSide = 1654f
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
    fun compressToMaxBytes(context: Context, inputUri: Uri, targetBytes: Int, outputStream: OutputStream) {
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
