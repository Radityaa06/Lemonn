// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.saf

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import org.lemonn.android.model.LemonnSettings
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class OutputTarget(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val folderLabel: String,
    val openStream: () -> OutputStream,
    val finalize: () -> Unit,
    val deleteOnFailure: () -> Unit,
    val fellBackToDefault: Boolean = false,
)

object OutputWriter {
    fun createTarget(
        context: Context,
        desiredName: String,
        mimeType: String,
        settings: LemonnSettings,
    ): OutputTarget {
        val treeUri = settings.outputTreeUri?.let { Uri.parse(it) }
        var fellBack = false
        if (treeUri != null) {
            val result = runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val created = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    mimeType,
                    desiredName,
                ) ?: throw IllegalStateException("Could not create document in chosen folder.")
                return OutputTarget(
                    uri = created,
                    displayName = desiredName,
                    mimeType = mimeType,
                    folderLabel = settings.outputFolderLabel,
                    openStream = {
                        context.contentResolver.openOutputStream(created, "w")
                            ?: throw IllegalStateException("Cannot open output stream.")
                    },
                    finalize = {},
                    deleteOnFailure = {
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, created) }
                    },
                )
            }
            if (result.isFailure) fellBack = true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lemonn")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create output in Downloads/Lemonn.")
            return OutputTarget(
                uri = uri,
                displayName = desiredName,
                mimeType = mimeType,
                folderLabel = if (fellBack) "Downloads/Lemonn (fallback)" else "Downloads/Lemonn",
                openStream = {
                    resolver.openOutputStream(uri, "w")
                        ?: throw IllegalStateException("Cannot open MediaStore stream.")
                },
                finalize = {
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                },
                deleteOnFailure = {
                    runCatching { resolver.delete(uri, null, null) }
                },
                fellBackToDefault = fellBack,
            )
        }

        // API 26–28 fallback: app-scoped external Download/Lemonn exposed via FileProvider
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Lemonn").apply { mkdirs() }
        val file = makeUniqueFile(dir, desiredName)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return OutputTarget(
            uri = uri,
            displayName = file.name,
            mimeType = mimeType,
            folderLabel = if (fellBack) "App Downloads/Lemonn (fallback)" else "App Downloads/Lemonn",
            openStream = { FileOutputStream(file) },
            finalize = {},
            deleteOnFailure = { runCatching { file.delete() } },
            fellBackToDefault = fellBack,
        )
    }

    fun sanitizeStem(raw: String): String {
        return raw.trim()
            .replace(Regex("[/\\\\:*?\"<>|\\x00-\\x1F]"), "_")
            .trim('.', ' ')
    }

    /**
     * Renames an already-saved output file while preserving its original extension.
     * Returns (updatedUri, updatedDisplayName) or null if renaming isn't supported/failed.
     */
    fun renameOutput(
        context: Context,
        uri: Uri,
        currentName: String,
        newStemRaw: String,
    ): Pair<Uri, String>? {
        val ext = currentName.substringAfterLast('.', "")
        val cleanStem = sanitizeStem(newStemRaw)
        if (cleanStem.isEmpty()) return null
        val desiredName = if (ext.isNotEmpty()) "$cleanStem.$ext" else cleanStem
        if (desiredName == currentName) return uri to currentName

        val resolver = context.contentResolver
        return runCatching {
            when {
                DocumentsContract.isDocumentUri(context, uri) -> {
                    val renamed = DocumentsContract.renameDocument(resolver, uri, desiredName) ?: return null
                    renamed to desiredName
                }
                uri.scheme == "content" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
                    }
                    val updated = resolver.update(uri, values, null, null)
                    if (updated > 0) uri to desiredName else null
                }
                else -> {
                    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Lemonn")
                    val src = File(dir, currentName)
                    val dst = makeUniqueFile(dir, desiredName)
                    if (src.exists() && src.renameTo(dst)) {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dst) to dst.name
                    } else {
                        null
                    }
                }
            }
        }.getOrNull()
    }

    fun tryDeleteOriginal(context: Context, originalUri: Uri): Boolean {
        return runCatching {
            if (DocumentsContract.isDocumentUri(context, originalUri)) {
                DocumentsContract.deleteDocument(context.contentResolver, originalUri)
            } else {
                context.contentResolver.delete(originalUri, null, null) > 0
            }
        }.getOrDefault(false)
    }

    private fun makeUniqueFile(dir: File, desiredName: String): File {
        var f = File(dir, desiredName)
        if (!f.exists()) return f
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 2
        while (f.exists()) {
            f = File(dir, "${stem}_$counter$ext")
            counter++
        }
        return f
    }
}
