// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.OutputStream
import kotlin.math.exp
import kotlin.math.floor

/**
 * On-device QR/barcode decoding & generation, structured document OCR,
 * and upgraded offline background removal (zero internet required).
 */
object VisionEngine {
    /**
     * Multi-pass offline QR/barcode scanner:
     * Pass 1: original color image
     * Pass 2: high-contrast grayscale (tiny/blurry/low-light prints)
     * Pass 3: color-inverted image (white QR codes on dark posters/screens)
     */
    fun decodeQrCodes(context: Context, uri: Uri): List<String> {
        val bitmap = ImageEngine.loadBitmap(context, uri, maxSide = 2200)
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_AZTEC, Barcode.FORMAT_DATA_MATRIX)
                .build(),
        )
        return try {
            val pass1 = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)))
                .mapNotNull { it.rawValue?.takeIf(String::isNotBlank) }.distinct()
            if (pass1.isNotEmpty()) return pass1

            val enhanced = enhanceForOcr(bitmap)
            try {
                val pass2 = Tasks.await(scanner.process(InputImage.fromBitmap(enhanced, 0)))
                    .mapNotNull { it.rawValue?.takeIf(String::isNotBlank) }.distinct()
                if (pass2.isNotEmpty()) return pass2
            } finally {
                if (enhanced !== bitmap) enhanced.recycle()
            }

            val inverted = invertBitmap(bitmap)
            try {
                Tasks.await(scanner.process(InputImage.fromBitmap(inverted, 0)))
                    .mapNotNull { it.rawValue?.takeIf(String::isNotBlank) }.distinct()
            } finally {
                inverted.recycle()
            }
        } finally {
            scanner.close()
            bitmap.recycle()
        }
    }

    private fun invertBitmap(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val cm = android.graphics.ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val paint = android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(cm)
        }
        android.graphics.Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    /** Generates a crisp offline QR code PNG bitmap for URLs, plain text, Wi-Fi, or UPI. */
    fun generateQrBitmap(content: String, sizePx: Int = 720, darkColor: Int = Color.parseColor("#33312E")): Bitmap {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Enter text or a link for the QR code.")
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(trimmed, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                pixels[row + x] = if (matrix.get(x, y)) darkColor else Color.WHITE
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    fun buildWifiQrPayload(ssid: String, password: String, security: String = "WPA"): String {
        fun esc(s: String) = s
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:")
        val sec = when (security.uppercase()) {
            "WEP" -> "WEP"
            "OPEN", "NONE", "NOPASS" -> "nopass"
            else -> "WPA"
        }
        return "WIFI:T:$sec;S:${esc(ssid.trim())};P:${esc(password)};;"
    }

    fun buildUpiQrPayload(upiId: String, payeeName: String, amount: String = ""): String {
        val cleanId = upiId.trim()
        val cleanName = payeeName.trim().ifEmpty { cleanId }
        val base = StringBuilder("upi://pay?pa=")
            .append(java.net.URLEncoder.encode(cleanId, "UTF-8"))
            .append("&pn=")
            .append(java.net.URLEncoder.encode(cleanName, "UTF-8"))
            .append("&cu=INR")
        val cleanAmt = amount.trim()
        if (cleanAmt.isNotEmpty()) {
            base.append("&am=").append(java.net.URLEncoder.encode(cleanAmt, "UTF-8"))
        }
        return base.toString()
    }

    fun recognizeText(context: Context, uri: Uri): String {
        val bitmap = ImageEngine.loadBitmap(context, uri)
        return try {
            recognizeTextFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Multi-pass on-device OCR engine optimized for both handwritten notes and printed documents.
     * Runs shadow-flattened high-contrast grayscale AND clean color passes, automatically selecting
     * whichever extracts more accurate, structured text in natural reading order.
     */
    fun recognizeTextFromBitmap(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val scaledColor = scaleForOcr(bitmap, maxSide = 2600)
        val enhancedGray = enhanceForOcr(scaledColor)
        return try {
            val resEnhanced = Tasks.await(recognizer.process(InputImage.fromBitmap(enhancedGray, 0)))
            val textEnhanced = formatStructuredText(resEnhanced)

            val resColor = Tasks.await(recognizer.process(InputImage.fromBitmap(scaledColor, 0)))
            val textColor = formatStructuredText(resColor)

            if (scoreOcrText(textColor) > scoreOcrText(textEnhanced)) textColor else textEnhanced
        } finally {
            if (enhancedGray !== scaledColor && enhancedGray !== bitmap) enhancedGray.recycle()
            if (scaledColor !== bitmap) scaledColor.recycle()
            recognizer.close()
        }
    }

    /** Multi-page batch OCR combining multiple photos into one structured document. */
    fun recognizeTextBatch(context: Context, uris: List<Uri>): String {
        val sb = StringBuilder()
        uris.forEachIndexed { idx, uri ->
            val text = recognizeText(context, uri)
            if (text.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                if (uris.size > 1) sb.append("--- Page ${idx + 1} ---\n")
                sb.append(text)
            }
        }
        return sb.toString().trim()
    }

    internal fun scoreOcrText(text: String): Int {
        if (text.isBlank()) return 0
        val alnum = text.count { it.isLetterOrDigit() }
        val words = text.split(Regex("\\s+")).count { it.length >= 2 }
        return alnum + words * 4
    }

    data class OcrEntities(
        val urls: List<String> = emptyList(),
        val emails: List<String> = emptyList(),
        val phones: List<String> = emptyList(),
        val amounts: List<String> = emptyList(),
    )

    /** Pure-Kotlin detector extracting links, emails, phone numbers, and prices from OCR text. */
    fun extractOcrEntities(text: String): OcrEntities {
        if (text.isBlank()) return OcrEntities()
        val urls = Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value.trimEnd('.', ',', ')') }.distinct().take(4).toList()
        val emails = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
            .findAll(text).map { it.value }.distinct().take(4).toList()
        val phones = Regex("(?<!\\w)(?:\\+?\\d{1,3}[\\s-]?)?(?:\\(?\\d{3,5}\\)?[\\s-]?)\\d{3,5}[\\s-]?\\d{3,4}(?!\\w)")
            .findAll(text)
            .map { it.value.trim() }
            .filter { it.count(Char::isDigit) in 8..13 }
            .distinct()
            .take(4)
            .toList()
        val amounts = Regex("(?:₹|\\$|€|INR\\s?|Rs\\.?\\s?)\\d[\\d,]*(?:\\.\\d{1,2})?", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value.trim() }.distinct().take(4).toList()
        return OcrEntities(urls = urls, emails = emails, phones = phones, amounts = amounts)
    }

    private fun scaleForOcr(src: Bitmap, maxSide: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxSide) return src
        val scale = maxSide.toFloat() / largest.toFloat()
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun enhanceForOcr(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val cm = android.graphics.ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.38f
        val translate = (-0.5f * contrast + 0.5f) * 255f + 10f
        cm.postConcat(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(cm)
        }
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun formatStructuredText(result: Text): String {
        val blocks = result.textBlocks
        if (blocks.isEmpty()) return result.text.trim()

        // Adaptive row-bucketing using median line height so skewed lines stay in reading order
        val allLineHeights = blocks.flatMap { it.lines }.mapNotNull { it.boundingBox?.height()?.takeIf { h -> h > 0 } }.sorted()
        val rowBucket = if (allLineHeights.isNotEmpty()) {
            (allLineHeights[allLineHeights.size / 2] * 1.4f).toInt().coerceIn(28, 120)
        } else 48

        val sortedBlocks = blocks.sortedWith(
            compareBy<Text.TextBlock>(
                { (it.boundingBox?.top ?: 0) / rowBucket },
                { it.boundingBox?.left ?: 0 },
            ),
        )
        val paragraphs = mutableListOf<String>()
        for (block in sortedBlocks) {
            val sortedLines = block.lines.sortedWith(
                compareBy<Text.Line>(
                    { (it.boundingBox?.top ?: 0) / (rowBucket / 2).coerceAtLeast(14) },
                    { it.boundingBox?.left ?: 0 },
                ),
            )
            val linesText = sortedLines.mapNotNull { it.text.trim().takeIf(String::isNotEmpty) }
            if (linesText.isNotEmpty()) {
                paragraphs += linesText.joinToString("\n")
            }
        }
        return paragraphs.joinToString("\n\n").ifEmpty { result.text.trim() }
    }

    /**
     * Upgraded offline background remover using ML Kit Selfie Segmentation with:
     * 1. Connected-component cleanup (removes stray floating background specks)
     * 2. Bilinear upsampling of the confidence mask (eliminates blocky stair-step edges)
     * 3. Tight sigmoid alpha curve (crisper edges, zero cloudy gray halo)
     * 4. 1-pass border alpha tightening + edge color despill against background tint
     */
    fun removeBackgroundPng(
        context: Context,
        uri: Uri,
        outputStream: OutputStream,
    ) {
        val loaded = ImageEngine.loadBitmap(context, uri, maxSide = 1600)
        val bitmap = if (loaded.config == Bitmap.Config.ARGB_8888) {
            loaded
        } else {
            loaded.copy(Bitmap.Config.ARGB_8888, false).also { loaded.recycle() }
        }
        val segmenter = Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build(),
        )
        var outBmp: Bitmap? = null
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val mask = Tasks.await(segmenter.process(image))
            val maskW = mask.width
            val maskH = mask.height
            val buffer = mask.buffer
            buffer.rewind()

            val rawConf = FloatArray(maskW * maskH)
            for (i in rawConf.indices) {
                rawConf[i] = buffer.float.coerceIn(0f, 1f)
            }

            // Step 1: Clean stray floating specks using connected-component labeling on the mask
            val cleaned = cleanSmallMaskBlobs(rawConf, maskW, maskH, threshold = 0.48f)

            // Step 2: Light 3x3 morphological erosion of very faint outer fringe (tightens halo)
            val refined = erodeWeakFringe(cleaned, maskW, maskH)

            val imgW = bitmap.width
            val imgH = bitmap.height
            val pixels = IntArray(imgW * imgH)
            bitmap.getPixels(pixels, 0, imgW, 0, 0, imgW, imgH)

            // Estimate average background RGB from pixels confidently outside the subject
            var bgR = 0L
            var bgG = 0L
            var bgB = 0L
            var bgCount = 0L
            val sampleStep = maxOf(1, (imgW * imgH) / 6000)
            var idxSample = 0
            while (idxSample < imgW * imgH) {
                val y = idxSample / imgW
                val x = idxSample - y * imgW
                val mx = ((x.toLong() * maskW) / imgW).toInt().coerceIn(0, maskW - 1)
                val my = ((y.toLong() * maskH) / imgH).toInt().coerceIn(0, maskH - 1)
                if (refined[my * maskW + mx] < 0.12f) {
                    val c = pixels[idxSample]
                    bgR += Color.red(c)
                    bgG += Color.green(c)
                    bgB += Color.blue(c)
                    bgCount++
                }
                idxSample += sampleStep
            }
            val meanBgR = if (bgCount > 0) (bgR / bgCount).toFloat() else 255f
            val meanBgG = if (bgCount > 0) (bgG / bgCount).toFloat() else 255f
            val meanBgB = if (bgCount > 0) (bgB / bgCount).toFloat() else 255f

            // Step 3: Bilinear upsample + crisp sigmoid alpha matte + edge color despill
            var opaqueCount = 0
            val scaleX = (maskW - 1).toFloat() / (imgW - 1).coerceAtLeast(1)
            val scaleY = (maskH - 1).toFloat() / (imgH - 1).coerceAtLeast(1)

            for (y in 0 until imgH) {
                val fy = (y * scaleY).coerceIn(0f, (maskH - 1).toFloat())
                val y0 = floor(fy).toInt().coerceIn(0, maskH - 1)
                val y1 = (y0 + 1).coerceAtMost(maskH - 1)
                val wy = fy - y0
                val row0 = y0 * maskW
                val row1 = y1 * maskW
                val imgRow = y * imgW

                for (x in 0 until imgW) {
                    val fx = (x * scaleX).coerceIn(0f, (maskW - 1).toFloat())
                    val x0 = floor(fx).toInt().coerceIn(0, maskW - 1)
                    val x1 = (x0 + 1).coerceAtMost(maskW - 1)
                    val wx = fx - x0

                    val c00 = refined[row0 + x0]
                    val c10 = refined[row0 + x1]
                    val c01 = refined[row1 + x0]
                    val c11 = refined[row1 + x1]
                    val top = c00 + (c10 - c00) * wx
                    val bot = c01 + (c11 - c01) * wx
                    val conf = top + (bot - top) * wy

                    // Crisp sigmoid matte centered at 0.52 (cuts faint background cloudiness cleanly)
                    val alphaF = when {
                        conf <= 0.28f -> 0f
                        conf >= 0.80f -> 1f
                        else -> {
                            val t = ((conf - 0.52f) * 11.5f)
                            (1f / (1f + exp(-t.toDouble()).toFloat())).coerceIn(0f, 1f)
                        }
                    }

                    val alpha = (alphaF * 255f).toInt()
                    val orig = pixels[imgRow + x]
                    if (alpha == 0) {
                        pixels[imgRow + x] = 0
                    } else {
                        if (alpha > 140) opaqueCount++
                        var r = Color.red(orig)
                        var g = Color.green(orig)
                        var b = Color.blue(orig)
                        // Despill faint background bleed on semi-transparent border pixels
                        if (alpha in 1..225 && bgCount > 10) {
                            val invA = 1f - alphaF
                            r = ((r - invA * meanBgR) / alphaF.coerceAtLeast(0.28f)).toInt().coerceIn(0, 255)
                            g = ((g - invA * meanBgG) / alphaF.coerceAtLeast(0.28f)).toInt().coerceIn(0, 255)
                            b = ((b - invA * meanBgB) / alphaF.coerceAtLeast(0.28f)).toInt().coerceIn(0, 255)
                        }
                        pixels[imgRow + x] = Color.argb(alpha, r, g, b)
                    }
                }
            }
            if (opaqueCount < 50) {
                throw IllegalStateException("No clear subject detected for offline background removal. Best results are with people/portraits.")
            }

            outBmp = Bitmap.createBitmap(imgW, imgH, Bitmap.Config.ARGB_8888)
            outBmp.setPixels(pixels, 0, imgW, 0, 0, imgW, imgH)
            val ok = outBmp.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.flush()
            if (!ok) throw IllegalStateException("Failed to encode transparent PNG.")
        } finally {
            outBmp?.recycle()
            bitmap.recycle()
            segmenter.close()
        }
    }

    /** Keeps only significant connected foreground regions (>= 3% of largest blob). */
    private fun cleanSmallMaskBlobs(conf: FloatArray, w: Int, h: Int, threshold: Float): FloatArray {
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val regions = mutableListOf<IntArray>()

        for (i in 0 until total) {
            if (visited[i] || conf[i] < threshold) continue
            var head = 0
            var tail = 0
            visited[i] = true
            queue[tail++] = i
            val members = ArrayList<Int>()
            while (head < tail) {
                val curr = queue[head++]
                members.add(curr)
                val cx = curr % w
                val cy = curr / w
                if (cx > 0) {
                    val n = curr - 1
                    if (!visited[n] && conf[n] >= threshold) { visited[n] = true; queue[tail++] = n }
                }
                if (cx < w - 1) {
                    val n = curr + 1
                    if (!visited[n] && conf[n] >= threshold) { visited[n] = true; queue[tail++] = n }
                }
                if (cy > 0) {
                    val n = curr - w
                    if (!visited[n] && conf[n] >= threshold) { visited[n] = true; queue[tail++] = n }
                }
                if (cy < h - 1) {
                    val n = curr + w
                    if (!visited[n] && conf[n] >= threshold) { visited[n] = true; queue[tail++] = n }
                }
            }
            regions += members.toIntArray()
        }

        if (regions.isEmpty()) return conf
        val maxSize = regions.maxOf { it.size }
        val keepMask = BooleanArray(total)
        val minKeep = maxOf(12, (maxSize * 0.04f).toInt())
        regions.forEach { reg ->
            if (reg.size >= minKeep) {
                for (p in reg) keepMask[p] = true
            }
        }
        val out = conf.copyOf()
        for (i in 0 until total) {
            if (conf[i] >= threshold && !keepMask[i]) {
                out[i] = 0f
            } else if (!keepMask[i]) {
                // Suppress faint background glow far from kept regions
                val x = i % w
                val y = i / w
                var nearKept = false
                for (dy in -2..2) {
                    val ny = y + dy
                    if (ny !in 0 until h) continue
                    for (dx in -2..2) {
                        val nx = x + dx
                        if (nx !in 0 until w) continue
                        if (keepMask[ny * w + nx]) {
                            nearKept = true
                            break
                        }
                    }
                    if (nearKept) break
                }
                if (!nearKept) out[i] = 0f
            }
        }
        return out
    }

    /** Subtle 3x3 minimum-weighted tightening strictly along transition boundary pixels. */
    private fun erodeWeakFringe(conf: FloatArray, w: Int, h: Int): FloatArray {
        val out = conf.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = conf[row + x]
                if (c in 0.15f..0.82f) {
                    val minN = minOf(
                        conf[row + x - 1],
                        conf[row + x + 1],
                        conf[row - w + x],
                        conf[row + w + x],
                    )
                    out[row + x] = (c * 0.65f + minN * 0.35f).coerceIn(0f, 1f)
                }
            }
        }
        return out
    }
}
