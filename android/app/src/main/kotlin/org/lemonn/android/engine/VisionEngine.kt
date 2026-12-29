// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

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
}
