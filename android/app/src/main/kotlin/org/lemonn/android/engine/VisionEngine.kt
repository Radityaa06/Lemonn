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
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.OutputStream

/**
 * On-device QR/barcode decoding and OCR using bundled ML Kit models (zero internet required).
 */
object VisionEngine {
    fun decodeQrCodes(context: Context, uri: Uri): List<String> {
        val bitmap = ImageEngine.loadBitmap(context, uri)
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_AZTEC, Barcode.FORMAT_DATA_MATRIX)
                .build(),
        )
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val barcodes = Tasks.await(scanner.process(image))
            barcodes.mapNotNull { it.rawValue?.takeIf(String::isNotBlank) }.distinct()
        } finally {
            scanner.close()
            bitmap.recycle()
        }
    }

    fun recognizeText(context: Context, uri: Uri): String {
        val bitmap = ImageEngine.loadBitmap(context, uri)
        return try {
            recognizeTextFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun recognizeTextFromBitmap(bitmap: android.graphics.Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = Tasks.await(recognizer.process(image))
            result.text.trim()
        } finally {
            recognizer.close()
        }
    }

    /**
     * Removes background offline using bundled ML Kit Selfie Segmentation.
     * Outputs a crisp transparent-background PNG with soft feathered edges.
     */
    fun removeBackgroundPng(
        context: Context,
        uri: Uri,
        outputStream: OutputStream,
    ) {
        val loaded = ImageEngine.loadBitmap(context, uri)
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

            val confidence = FloatArray(maskW * maskH)
            for (i in confidence.indices) {
                confidence[i] = buffer.float
            }

            val imgW = bitmap.width
            val imgH = bitmap.height
            val pixels = IntArray(imgW * imgH)
            bitmap.getPixels(pixels, 0, imgW, 0, 0, imgW, imgH)

            var opaqueCount = 0
            for (y in 0 until imgH) {
                val my = ((y.toLong() * maskH) / imgH).toInt().coerceIn(0, maskH - 1)
                val maskRow = my * maskW
                val imgRow = y * imgW
                for (x in 0 until imgW) {
                    val mx = ((x.toLong() * maskW) / imgW).toInt().coerceIn(0, maskW - 1)
                    val conf = confidence[maskRow + mx]
                    // Smooth alpha feather between 0.35 and 0.75 for natural cutout edges
                    val alphaF = ((conf - 0.35f) / 0.40f).coerceIn(0f, 1f)
                    val alpha = (alphaF * 255f).toInt()
                    if (alpha > 128) opaqueCount++
                    val orig = pixels[imgRow + x]
                    pixels[imgRow + x] = Color.argb(
                        alpha,
                        Color.red(orig),
                        Color.green(orig),
                        Color.blue(orig),
                    )
                }
            }
            if (opaqueCount == 0) {
                throw IllegalStateException("No foreground person/subject detected for offline background removal.")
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
}
