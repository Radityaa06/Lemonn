// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

data class SavedSignature(
    val id: String,
    val file: File,
    val label: String,
)

/**
 * Stores up to 3 reusable handwritten signature PNGs privately inside app filesDir.
 */
object SignatureStore {
    private const val MAX_SIGNATURES = 3
    private const val DIR_NAME = "signatures"

    private fun dir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun list(context: Context): List<SavedSignature> {
        val files = dir(context).listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        return files.mapIndexed { idx, file ->
            SavedSignature(
                id = file.nameWithoutExtension,
                file = file,
                label = "Signature ${idx + 1}",
            )
        }
    }

    fun loadBitmap(signature: SavedSignature): Bitmap? =
        runCatching { BitmapFactory.decodeFile(signature.file.absolutePath) }.getOrNull()

    fun save(context: Context, bitmap: Bitmap): SavedSignature {
        val folder = dir(context)
        val existing = folder.listFiles { f -> f.extension.equals("png", ignoreCase = true) }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        if (existing.size >= MAX_SIGNATURES) {
            existing.take(existing.size - MAX_SIGNATURES + 1).forEach { it.delete() }
        }
        val id = "sig_${System.currentTimeMillis()}"
        val dest = File(folder, "$id.png")
        dest.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
        }
        return SavedSignature(id = id, file = dest, label = "Saved")
    }

    fun delete(context: Context, id: String) {
        File(dir(context), "$id.png").delete()
    }
}
