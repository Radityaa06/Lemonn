// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.lemonn.android.model.FileCategory
import org.lemonn.android.model.PickedFileInfo

object SafHelper {
    fun inspectUri(context: Context, uri: Uri, hintMimeType: String? = null): PickedFileInfo {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var sizeBytes = 0L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val mime = context.contentResolver.getType(uri)
            ?: hintMimeType
            ?: "*/*"

        return PickedFileInfo(
            uri = uri,
            displayName = displayName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            category = detectCategory(displayName, mime),
        )
    }

    fun detectCategory(displayName: String, mimeType: String): FileCategory {
        val m = mimeType.lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return when {
            m == "application/pdf" || ext == "pdf" -> FileCategory.PDF
            m.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "heic", "heif", "gif", "bmp", "tif", "tiff") -> FileCategory.IMAGE
            m.startsWith("audio/") || ext in setOf("mp3", "m4a", "wav", "flac", "ogg", "opus", "aac") -> FileCategory.AUDIO
            m.startsWith("video/") || ext in setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp") -> FileCategory.VIDEO
            m.contains("zip") || ext in setOf("zip", "tar", "gz", "7z") -> FileCategory.ARCHIVE
            m.startsWith("text/") || ext in setOf("txt", "md", "html", "docx", "doc", "rtf") -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }

    fun friendlyFolderName(treeUri: Uri): String {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val cleaned = docId.substringAfter(':', docId).trim('/')
            if (cleaned.isEmpty()) "Selected folder" else cleaned
        }.getOrDefault("Selected folder")
    }
}
