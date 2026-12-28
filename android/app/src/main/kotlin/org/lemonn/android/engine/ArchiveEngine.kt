// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import org.lemonn.android.model.PickedFileInfo
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ArchiveEngine {
    fun sanitizeEntryName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "")
            .trim()
        return base.ifEmpty { "file" }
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
}
