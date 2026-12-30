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
import android.graphics.RadialGradient
import android.graphics.Shader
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
    CLASSIC_4_3("4:3", 4f, 3f),
    PHOTO_3_2("3:2", 3f, 2f),
    WIDE("16:9", 16f, 9f),
    STORY_9_16("9:16", 9f, 16f),
    PASSPORT("Passport", 35f, 45f, fixedW = 413, fixedH = 531),
}

enum class PhotoFilterPreset(val label: String) {
    ORIGINAL("Original"),
    AUTO("Auto"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    BW_PRO("B&W Pro"),
    SEPIA("Sepia"),
    FADE("Fade"),
}

enum class PassportBgColor(val label: String, val colorInt: Int) {
    WHITE("White", 0xFFFFFFFF.toInt()),
    LIGHT_BLUE("Light Blue", 0xFFDBEAFE.toInt()),
    LIGHT_GRAY("Light Gray", 0xFFEBEEF2.toInt()),
}

enum class WatermarkPosition(val label: String) {
    CORNER("Corner"),
    DIAGONAL("Diagonal"),
    TILED("Tiled"),
}

enum class WatermarkColor(val label: String, val colorInt: Int, val shadowColorInt: Int) {
    WHITE("White", 0xFFFFFFFF.toInt(), 0xAA000000.toInt()),
    INK("Ink", 0xFF1F1E1C.toInt(), 0x88FFFFFF.toInt()),
    YELLOW("Yellow", 0xFFFFD91F.toInt(), 0xCC000000.toInt()),
}

enum class PhotoOutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsQuality: Boolean,
    val subtitle: String,
) {
    JPG("JPG", "jpg", "image/jpeg", true, "Smallest for photos"),
    PNG("PNG", "png", "image/png", false, "Lossless & crisp"),
    WEBP("WebP", "webp", "image/webp", true, "Modern & compact"),
}

enum class PhotoResizeMode(val label: String) {
    SCALE("Scale %"),
    EXACT("Exact W × H"),
}

/** Normalized rectangle (0..1) relative to the oriented, cropped output frame. */
data class RedactBox(
    val normX: Float,
    val normY: Float,
    val normW: Float,
    val normH: Float,
)

data class AutoEnhanceResult(
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
)

data class PhotoEditParams(
    val cropPreset: CropPreset = CropPreset.ORIGINAL,
    val cropOffsetX: Float = 0f, // -1f..1f
    val cropOffsetY: Float = 0f, // -1f..1f
    val rotationDeg: Int = 0,    // 0, 90, 180, 270
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val resizeMode: PhotoResizeMode = PhotoResizeMode.SCALE,
    val scalePercent: Int = 100, // 10..200
    val customWidth: Int? = null,
    val customHeight: Int? = null,
    val aspectLocked: Boolean = true,
    val filterPreset: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val brightness: Float = 0f,  // -60..60
    val contrast: Float = 1f,    // 0.6..1.6
    val saturation: Float = 1f,  // 0..2.0
    val warmth: Float = 0f,      // -1f..1f
    val sharpness: Float = 0f,   // 0f..1f
    val vignette: Float = 0f,    // 0f..1f
    val passportBgColor: PassportBgColor = PassportBgColor.WHITE,
    val redactBoxes: List<RedactBox> = emptyList(),
    val watermarkText: String = "",
    val watermarkPosition: WatermarkPosition = WatermarkPosition.CORNER,
    val watermarkColor: WatermarkColor = WatermarkColor.WHITE,
    val watermarkOpacity: Float = 0.72f,   // 0.15..1.0
    val watermarkSizeScale: Float = 1.0f,  // 0.5..2.0
    val outputFormat: PhotoOutputFormat = PhotoOutputFormat.JPG,
    val jpegQuality: Int = 92,   // 50..100
) {
    fun normalizedRotation(): Int = ((rotationDeg % 360) + 360) % 360

    fun isModified(): Boolean =
        cropPreset != CropPreset.ORIGINAL ||
            cropOffsetX != 0f ||
            cropOffsetY != 0f ||
            normalizedRotation() != 0 ||
            flipH ||
            flipV ||
            resizeMode != PhotoResizeMode.SCALE ||
            scalePercent != 100 ||
            filterPreset != PhotoFilterPreset.ORIGINAL ||
            kotlin.math.abs(brightness) > 0.5f ||
            kotlin.math.abs(contrast - 1f) > 0.01f ||
            kotlin.math.abs(saturation - 1f) > 0.01f ||
            kotlin.math.abs(warmth) > 0.01f ||
            sharpness > 0.01f ||
            vignette > 0.01f ||
            passportBgColor != PassportBgColor.WHITE ||
            redactBoxes.isNotEmpty() ||
            watermarkText.isNotBlank()

    fun activeEditTags(): List<String> = buildList {
        if (cropPreset != CropPreset.ORIGINAL) add(cropPreset.label)
        if (normalizedRotation() != 0) add("${normalizedRotation()}°")
        if (flipH) add("Flip H")
        if (flipV) add("Flip V")
        if (cropPreset.fixedW == null && (resizeMode == PhotoResizeMode.EXACT || scalePercent != 100)) {
            add(if (resizeMode == PhotoResizeMode.EXACT) "Resized" else "${scalePercent}%")
        }
        if (filterPreset != PhotoFilterPreset.ORIGINAL) add(filterPreset.label)
        if (kotlin.math.abs(brightness) > 0.5f || kotlin.math.abs(contrast - 1f) > 0.01f ||
            kotlin.math.abs(saturation - 1f) > 0.01f || kotlin.math.abs(warmth) > 0.01f ||
            sharpness > 0.01f || vignette > 0.01f
        ) {
            add("Tuned")
        }
        if (redactBoxes.isNotEmpty()) add("${redactBoxes.size} blur")
        if (watermarkText.isNotBlank()) add("Watermark")
    }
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

    /** Returns oriented (width, height) after applying 90-degree rotation steps. */
    fun computeOrientedSize(srcW: Int, srcH: Int, rotationDeg: Int): Pair<Int, Int> {
        val rot = ((rotationDeg % 360) + 360) % 360
        val w = srcW.coerceAtLeast(1)
        val h = srcH.coerceAtLeast(1)
        return if (rot == 90 || rot == 270) h to w else w to h
    }

    /**
     * Pure geometry helper returning [left, top, width, height] for the requested aspect preset
     * and pan offsets (-1f..1f). Runs directly in JVM unit tests.
     */
    fun computeCropRect(
        srcW: Int,
        srcH: Int,
        preset: CropPreset,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): IntArray {
        val safeW = srcW.coerceAtLeast(1)
        val safeH = srcH.coerceAtLeast(1)
        if (preset.ratioW == null || preset.ratioH == null) {
            return intArrayOf(0, 0, safeW, safeH)
        }
        val targetRatio = preset.ratioW / preset.ratioH
        val srcRatio = safeW.toFloat() / safeH.toFloat()
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = safeH
            cropW = kotlin.math.round(cropH * targetRatio).toInt().coerceIn(1, safeW)
        } else {
            cropW = safeW
            cropH = kotlin.math.round(cropW / targetRatio).toInt().coerceIn(1, safeH)
        }
        val maxLeft = (safeW - cropW).coerceAtLeast(0)
        val maxTop = (safeH - cropH).coerceAtLeast(0)
        val left = kotlin.math.round(maxLeft * ((offsetX.coerceIn(-1f, 1f) + 1f) * 0.5f)).toInt().coerceIn(0, maxLeft)
        val top = kotlin.math.round(maxTop * ((offsetY.coerceIn(-1f, 1f) + 1f) * 0.5f)).toInt().coerceIn(0, maxTop)
        return intArrayOf(left, top, cropW, cropH)
    }

    /** Computes exact final pixel output dimensions from cropped size + resize controls. */
    fun computeOutputSize(
        cropW: Int,
        cropH: Int,
        preset: CropPreset,
        resizeMode: PhotoResizeMode = PhotoResizeMode.SCALE,
        scalePercent: Int = 100,
        customWidth: Int? = null,
        customHeight: Int? = null,
    ): Pair<Int, Int> {
        if (preset.fixedW != null && preset.fixedH != null) {
            return preset.fixedW to preset.fixedH
        }
        return if (resizeMode == PhotoResizeMode.EXACT && customWidth != null && customHeight != null) {
            customWidth.coerceIn(64, 4096) to customHeight.coerceIn(64, 4096)
        } else {
            val pct = scalePercent.coerceIn(10, 200) / 100f
            val outW = kotlin.math.round(cropW.coerceAtLeast(1) * pct).toInt().coerceIn(64, 4096)
            val outH = kotlin.math.round(cropH.coerceAtLeast(1) * pct).toInt().coerceIn(64, 4096)
            outW to outH
        }
    }

    fun computeAspectLockedHeight(width: Int, aspectRatio: Float): Int {
        val safeRatio = aspectRatio.coerceAtLeast(0.05f)
        return kotlin.math.round(width.coerceIn(64, 4096) / safeRatio).toInt().coerceIn(64, 4096)
    }

    fun computeAspectLockedWidth(height: Int, aspectRatio: Float): Int {
        val safeRatio = aspectRatio.coerceAtLeast(0.05f)
        return kotlin.math.round(height.coerceIn(64, 4096) * safeRatio).toInt().coerceIn(64, 4096)
    }

    /** Analyzes luminance percentiles on a small copy to suggest balanced exposure/contrast. */
    fun analyzeAutoEnhance(source: Bitmap): AutoEnhanceResult {
        val maxSide = 180f
        val scale = minOf(1f, maxSide / maxOf(source.width, source.height).coerceAtLeast(1).toFloat())
        val sample = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            source
        }
        val hist = IntArray(256)
        val pixels = IntArray(sample.width * sample.height)
        sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (sample !== source) sample.recycle()

        var sumLuma = 0L
        for (p in pixels) {
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val luma = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
            hist[luma]++
            sumLuma += luma
        }
        val total = pixels.size.coerceAtLeast(1)
        val mean = sumLuma.toFloat() / total.toFloat()

        fun percentile(frac: Float): Int {
            val target = (total * frac).toInt().coerceAtLeast(1)
            var acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= target) return i
            }
            return 255
        }

        val p2 = percentile(0.02f)
        val p98 = percentile(0.98f)
        val spread = (p98 - p2).coerceAtLeast(40)
        val desiredContrast = (218f / spread.toFloat()).coerceIn(0.92f, 1.38f)
        val desiredBrightness = ((128f - mean) * 0.42f).coerceIn(-24f, 28f)
        val desiredSat = if (desiredContrast > 1.15f) 1.06f else 1.12f
        return AutoEnhanceResult(
            brightness = desiredBrightness,
            contrast = desiredContrast,
            saturation = desiredSat,
        )
    }

    /** Renders a small preview thumbnail with a single filter preset applied. */
    fun renderFilterThumbnail(
        source: Bitmap,
        preset: PhotoFilterPreset,
        maxSide: Int = 112,
    ): Bitmap {
        val side = minOf(source.width, source.height).coerceAtLeast(1)
        val left = ((source.width - side) / 2).coerceAtLeast(0)
        val top = ((source.height - side) / 2).coerceAtLeast(0)
        val square = Bitmap.createBitmap(source, left, top, side, side)
        val scaled = if (side > maxSide) {
            Bitmap.createScaledBitmap(square, maxSide, maxSide, true).also {
                if (it !== square) square.recycle()
            }
        } else {
            square
        }
        if (preset == PhotoFilterPreset.ORIGINAL) return scaled
        val out = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val auto = if (preset == PhotoFilterPreset.AUTO) analyzeAutoEnhance(scaled) else null
        val cm = buildFilterColorMatrix(preset, auto)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        scaled.recycle()
        return out
    }

    private fun buildFilterColorMatrix(preset: PhotoFilterPreset, auto: AutoEnhanceResult?): ColorMatrix {
        val m = ColorMatrix()
        when (preset) {
            PhotoFilterPreset.ORIGINAL -> Unit
            PhotoFilterPreset.AUTO -> {
                val a = auto ?: AutoEnhanceResult(8f, 1.12f, 1.08f)
                m.setSaturation(a.saturation)
                val c = a.contrast
                val t = (-0.5f * c + 0.5f) * 255f + a.brightness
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
            PhotoFilterPreset.VIVID -> {
                m.setSaturation(1.34f)
                val c = 1.12f
                val t = (-0.5f * c + 0.5f) * 255f + 4f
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
            PhotoFilterPreset.WARM -> {
                m.setSaturation(1.06f)
                m.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, 8f,
                            0f, 1.02f, 0f, 0f, 2f,
                            0f, 0f, 0.88f, 0f, -6f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    ),
                )
            }
            PhotoFilterPreset.COOL -> {
                m.setSaturation(1.02f)
                m.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.92f, 0f, 0f, 0f, -4f,
                            0f, 1.00f, 0f, 0f, 2f,
                            0f, 0f, 1.12f, 0f, 10f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    ),
                )
            }
            PhotoFilterPreset.BW_PRO -> {
                m.setSaturation(0f)
                val c = 1.24f
                val t = (-0.5f * c + 0.5f) * 255f + 5f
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
            PhotoFilterPreset.SEPIA -> {
                m.set(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
            }
            PhotoFilterPreset.FADE -> {
                m.setSaturation(0.76f)
                val c = 0.85f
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
        return m
    }

    /** Fast 3×3 unsharp mask convolution blended by strength (0f..1f). */
    private fun applySharpnessInPlace(bitmap: Bitmap, strength: Float) {
        val amount = strength.coerceIn(0f, 1f) * 1.4f
        if (amount <= 0.02f) return
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3) return
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        bitmap.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = src[idx]
                val up = src[idx - w]
                val dn = src[idx + w]
                val lt = src[idx - 1]
                val rt = src[idx + 1]

                val a = c and 0xFF000000.toInt()
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val br = (((up ushr 16) and 0xFF) + ((dn ushr 16) and 0xFF) + ((lt ushr 16) and 0xFF) + ((rt ushr 16) and 0xFF)) ushr 2
                val bg = (((up ushr 8) and 0xFF) + ((dn ushr 8) and 0xFF) + ((lt ushr 8) and 0xFF) + ((rt ushr 8) and 0xFF)) ushr 2
                val bb = ((up and 0xFF) + (dn and 0xFF) + (lt and 0xFF) + (rt and 0xFF)) ushr 2

                val nr = (cr + ((cr - br) * amount).toInt()).coerceIn(0, 255)
                val ng = (cg + ((cg - bg) * amount).toInt()).coerceIn(0, 255)
                val nb = (cb + ((cb - bb) * amount).toInt()).coerceIn(0, 255)
                dst[idx] = a or (nr shl 16) or (ng shl 8) or nb
            }
        }
        bitmap.setPixels(dst, 0, w, 0, 0, w, h)
    }

    /** Pixelates normalized mosaic boxes in-place for permanent privacy redaction. */
    private fun applyRedactBoxesInPlace(bitmap: Bitmap, boxes: List<RedactBox>) {
        if (boxes.isEmpty()) return
        val w = bitmap.width
        val h = bitmap.height
        val canvas = Canvas(bitmap)
        val blockPaint = Paint().apply { style = Paint.Style.FILL }
        val blockSize = (minOf(w, h) / 28).coerceIn(8, 36)
        boxes.forEach { box ->
            val left = (box.normX.coerceIn(0f, 1f) * w).toInt().coerceIn(0, w - 1)
            val top = (box.normY.coerceIn(0f, 1f) * h).toInt().coerceIn(0, h - 1)
            val right = ((box.normX + box.normW).coerceIn(0f, 1f) * w).toInt().coerceIn(left + 1, w)
            val bottom = ((box.normY + box.normH).coerceIn(0f, 1f) * h).toInt().coerceIn(top + 1, h)
            val rw = right - left
            val rh = bottom - top
            val pixels = IntArray(rw * rh)
            bitmap.getPixels(pixels, 0, rw, left, top, rw, rh)
            var by = 0
            while (by < rh) {
                val bh = minOf(blockSize, rh - by)
                var bx = 0
                while (bx < rw) {
                    val bw = minOf(blockSize, rw - bx)
                    var sumR = 0L
                    var sumG = 0L
                    var sumB = 0L
                    var count = 0
                    val step = if (bw * bh > 256) 2 else 1
                    var py = by
                    while (py < by + bh) {
                        var px = bx
                        while (px < bx + bw) {
                            val p = pixels[py * rw + px]
                            sumR += (p ushr 16) and 0xFF
                            sumG += (p ushr 8) and 0xFF
                            sumB += p and 0xFF
                            count++
                            px += step
                        }
                        py += step
                    }
                    if (count > 0) {
                        blockPaint.color = Color.rgb(
                            (sumR / count).toInt(),
                            (sumG / count).toInt(),
                            (sumB / count).toInt(),
                        )
                        canvas.drawRect(
                            (left + bx).toFloat(),
                            (top + by).toFloat(),
                            (left + bx + bw).toFloat(),
                            (top + by + bh).toFloat(),
                            blockPaint,
                        )
                    }
                    bx += blockSize
                }
                by += blockSize
            }
        }
    }

    /** Backwards-compatible overload delegating to full PhotoEditParams pipeline. */
    fun applyPhotoEdits(
        source: Bitmap,
        cropPreset: CropPreset,
        scalePercent: Int = 100,
        brightness: Float = 0f,   // -100..100
        contrast: Float = 1f,     // 0.5..1.8
        watermarkText: String = "",
    ): Bitmap = applyPhotoEdits(
        source = source,
        params = PhotoEditParams(
            cropPreset = cropPreset,
            scalePercent = scalePercent,
            brightness = brightness,
            contrast = contrast,
            watermarkText = watermarkText,
        ),
        includeEffectsAndMarks = true,
    )

    /**
     * Full Studio Edit Pipeline:
     * 1. Rotate / Flip
     * 2. Aspect crop with pan offset
     * 3. Output dimensions (Passport fixed, Scale %, or Exact W×H)
     * 4. Filter Preset + Tune (Brightness / Contrast / Saturation / Warmth)
     * 5. Sharpness (3×3 unsharp mask) + Vignette
     * 6. Privacy mosaic Redact boxes
     * 7. Studio Watermark (Corner / Diagonal / Tiled)
     *
     * Pass [includeEffectsAndMarks] = false to produce a pixel-matched Before image
     * for [BeforeAfterSlider] with identical crop, pan, rotation, and flip.
     */
    fun applyPhotoEdits(
        source: Bitmap,
        params: PhotoEditParams,
        includeEffectsAndMarks: Boolean = true,
        cachedAutoEnhance: AutoEnhanceResult? = null,
        preservePreviewResolution: Boolean = false,
    ): Bitmap {
        // 1. Rotate & Flip
        val rot = params.normalizedRotation()
        val needsTransform = rot != 0 || params.flipH || params.flipV
        val oriented = if (needsTransform) {
            val matrix = Matrix().apply {
                if (rot != 0) postRotate(rot.toFloat())
                if (params.flipH || params.flipV) {
                    postScale(if (params.flipH) -1f else 1f, if (params.flipV) -1f else 1f)
                }
            }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }

        // 2. Aspect crop with Pan X / Pan Y offsets
        val rect = computeCropRect(oriented.width, oriented.height, params.cropPreset, params.cropOffsetX, params.cropOffsetY)
        val cropped = if (rect[0] == 0 && rect[1] == 0 && rect[2] == oriented.width && rect[3] == oriented.height) {
            oriented
        } else {
            Bitmap.createBitmap(oriented, rect[0], rect[1], rect[2], rect[3]).also {
                if (oriented !== source && it !== oriented) oriented.recycle()
            }
        }

        // 3. Target dimensions
        val (outW, outH) = if (preservePreviewResolution) {
            cropped.width.coerceAtLeast(1) to cropped.height.coerceAtLeast(1)
        } else {
            computeOutputSize(
                cropW = cropped.width,
                cropH = cropped.height,
                preset = params.cropPreset,
                resizeMode = params.resizeMode,
                scalePercent = params.scalePercent,
                customWidth = params.customWidth,
                customHeight = params.customHeight,
            )
        }

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val bgColor = when {
            params.cropPreset == CropPreset.PASSPORT -> params.passportBgColor.colorInt
            params.outputFormat == PhotoOutputFormat.PNG -> Color.TRANSPARENT
            else -> Color.WHITE
        }
        if (bgColor != Color.TRANSPARENT) {
            canvas.drawColor(bgColor)
        }

        if (!includeEffectsAndMarks) {
            val plainPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            canvas.drawBitmap(cropped, null, android.graphics.Rect(0, 0, outW, outH), plainPaint)
            if (cropped !== source) cropped.recycle()
            return result
        }

        // 4. Filter Preset + Tone ColorMatrix chain
        val autoRes = if (params.filterPreset == PhotoFilterPreset.AUTO) {
            cachedAutoEnhance ?: analyzeAutoEnhance(cropped)
        } else {
            null
        }
        val combined = buildFilterColorMatrix(params.filterPreset, autoRes)

        if (kotlin.math.abs(params.saturation - 1f) > 0.005f) {
            val satM = ColorMatrix().apply { setSaturation(params.saturation.coerceIn(0f, 2f)) }
            combined.postConcat(satM)
        }
        if (kotlin.math.abs(params.warmth) > 0.005f) {
            val wAmt = params.warmth.coerceIn(-1f, 1f)
            val warmM = ColorMatrix(
                floatArrayOf(
                    1f + wAmt * 0.14f, 0f, 0f, 0f, wAmt * 12f,
                    0f, 1f + wAmt * 0.03f, 0f, 0f, wAmt * 2f,
                    0f, 0f, 1f - wAmt * 0.14f, 0f, -wAmt * 10f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            combined.postConcat(warmM)
        }
        val c = params.contrast.coerceIn(0.4f, 2.0f)
        val t = (-0.5f * c + 0.5f) * 255f + params.brightness.coerceIn(-100f, 100f)
        if (kotlin.math.abs(c - 1f) > 0.005f || kotlin.math.abs(params.brightness) > 0.2f) {
            combined.postConcat(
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

        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combined)
        }
        canvas.drawBitmap(cropped, null, android.graphics.Rect(0, 0, outW, outH), paint)
        if (cropped !== source) cropped.recycle()

        // 5. Sharpness + Vignette
        if (params.sharpness > 0.01f) {
            applySharpnessInPlace(result, params.sharpness)
        }
        if (params.vignette > 0.01f) {
            val radius = maxOf(outW, outH) * 0.72f
            val alpha = (params.vignette.coerceIn(0f, 1f) * 195f).toInt().coerceIn(0, 220)
            val grad = RadialGradient(
                outW / 2f,
                outH / 2f,
                radius.coerceAtLeast(1f),
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad }
            canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), vp)
        }

        // 6. Privacy Blur / Redact mosaic boxes
        if (params.redactBoxes.isNotEmpty()) {
            applyRedactBoxesInPlace(result, params.redactBoxes)
        }

        // 7. Studio Watermark (Corner / Diagonal / Tiled)
        val mark = params.watermarkText.trim()
        if (mark.isNotEmpty()) {
            val alpha = (params.watermarkOpacity.coerceIn(0.15f, 1f) * 255f).toInt().coerceIn(30, 255)
            val baseColor = params.watermarkColor.colorInt
            val wColor = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            val shadowBase = params.watermarkColor.shadowColorInt
            val sAlpha = ((Color.alpha(shadowBase) / 255f) * alpha).toInt().coerceIn(0, 220)
            val sColor = Color.argb(sAlpha, Color.red(shadowBase), Color.green(shadowBase), Color.blue(shadowBase))
            val scale = params.watermarkSizeScale.coerceIn(0.5f, 2.0f)

            when (params.watermarkPosition) {
                WatermarkPosition.CORNER -> {
                    val textSize = (minOf(outW, outH) * 0.055f * scale).coerceIn(14f, 160f)
                    val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = wColor
                        this.textSize = textSize
                        isFakeBoldText = true
                        textAlign = Paint.Align.RIGHT
                        setShadowLayer(4f, 0f, 2f, sColor)
                    }
                    val pad = textSize * 0.65f
                    canvas.drawText(mark, outW - pad, outH - pad, wp)
                }
                WatermarkPosition.DIAGONAL -> {
                    val textSize = (minOf(outW, outH) * 0.11f * scale).coerceIn(22f, 220f)
                    val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = wColor
                        this.textSize = textSize
                        isFakeBoldText = true
                        textAlign = Paint.Align.CENTER
                        setShadowLayer(6f, 0f, 2f, sColor)
                    }
                    canvas.save()
                    canvas.rotate(-28f, outW / 2f, outH / 2f)
                    canvas.drawText(mark, outW / 2f, outH / 2f + textSize * 0.35f, wp)
                    canvas.restore()
                }
                WatermarkPosition.TILED -> {
                    val textSize = (minOf(outW, outH) * 0.048f * scale).coerceIn(12f, 120f)
                    val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = wColor
                        this.textSize = textSize
                        isFakeBoldText = true
                        textAlign = Paint.Align.CENTER
                    }
                    val textW = wp.measureText(mark).coerceAtLeast(textSize * 2f)
                    val stepX = (textW * 1.45f).coerceAtLeast(textSize * 3.5f)
                    val stepY = (textSize * 3.2f).coerceAtLeast(48f)
                    val diag = kotlin.math.hypot(outW.toDouble(), outH.toDouble()).toFloat()
                    canvas.save()
                    canvas.translate(outW / 2f, outH / 2f)
                    canvas.rotate(-28f)
                    var y = -diag
                    var row = 0
                    while (y <= diag) {
                        var x = -diag + if (row % 2 == 1) stepX * 0.5f else 0f
                        while (x <= diag) {
                            canvas.drawText(mark, x, y, wp)
                            x += stepX
                        }
                        y += stepY
                        row++
                    }
                    canvas.restore()
                }
            }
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
     * Encodes a Bitmap using [PhotoOutputFormat] and [quality] (used by Photo Studio Export).
     */
    @Suppress("DEPRECATION")
    fun encodeBitmap(
        bitmap: Bitmap,
        format: PhotoOutputFormat,
        quality: Int,
        outputStream: OutputStream,
    ): Boolean {
        val q = quality.coerceIn(50, 100)
        return when (format) {
            PhotoOutputFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            PhotoOutputFormat.JPG -> {
                val flat = flattenOnWhite(bitmap)
                try {
                    flat.compress(Bitmap.CompressFormat.JPEG, q, outputStream)
                } finally {
                    if (flat !== bitmap) flat.recycle()
                }
            }
            PhotoOutputFormat.WEBP -> {
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.WEBP
                }
                bitmap.compress(fmt, q, outputStream)
            }
        }
    }

    /** Estimates output file size in bytes by encoding the preview and scaling by pixel-area ratio. */
    fun estimateEncodedSizeBytes(
        preview: Bitmap,
        targetW: Int,
        targetH: Int,
        format: PhotoOutputFormat,
        quality: Int,
    ): Long {
        val baos = ByteArrayOutputStream()
        encodeBitmap(preview, format, quality, baos)
        val rawSize = baos.size().toLong().coerceAtLeast(1L)
        val prevArea = (preview.width.toLong() * preview.height.toLong()).coerceAtLeast(1L)
        val targetArea = targetW.toLong().coerceAtLeast(1L) * targetH.toLong().coerceAtLeast(1L)
        val areaRatio = targetArea.toDouble() / prevArea.toDouble()
        // Encoded compressed bytes scale slightly sub-linearly with pixel area.
        val scaleFactor = if (format == PhotoOutputFormat.PNG) {
            Math.pow(areaRatio, 0.85)
        } else {
            Math.pow(areaRatio, 0.78)
        }
        return (rawSize * scaleFactor).toLong().coerceAtLeast(1024L)
    }

    /**
     * Generates a print-ready 4×6" (1200×1800 px @ 300 DPI) Passport Photo sheet
     * with 6-up or 8-up 35×45 mm photos and thin light-gray cutting guides.
     */
    fun createPassportSheet(
        context: Context,
        inputUri: Uri,
        copies: Int, // 6 or 8
        params: PhotoEditParams,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        val passportParams = params.copy(
            cropPreset = CropPreset.PASSPORT,
            resizeMode = PhotoResizeMode.SCALE,
            scalePercent = 100,
            watermarkText = "",
        )
        val single = applyPhotoEdits(loaded, passportParams, includeEffectsAndMarks = true)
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
        params: PhotoEditParams,
        outputStream: OutputStream,
    ) {
        val loaded = loadBitmap(context, inputUri)
        val edited = applyPhotoEdits(loaded, params, includeEffectsAndMarks = true)
        try {
            val ok = encodeBitmap(edited, params.outputFormat, params.jpegQuality, outputStream)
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
