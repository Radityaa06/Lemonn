// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.security.MessageDigest

data class ScannedDupItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val items: List<ScannedDupItem>,
) {
    val reclaimableBytes: Long get() = sizeBytes * (items.size - 1).coerceAtLeast(0)
}

/**
 * Fast offline duplicate finder using native Android DocumentsContract (zero extra dependency):
 * 1. Groups files by exact byte size (zero hashing cost for unique sizes!)
 * 2. Computes full SHA-256 only for size collisions
 * 3. Returns exact byte-identical duplicate groups sorted by reclaimable space.
 */
object DuplicateEngine {
    private const val MAX_SCAN_FILES = 600

    fun scanTreeForDuplicates(
        context: Context,
        treeUri: Uri,
        onProgress: (scanned: Int, totalEstimate: Int) -> Unit = { _, _ -> },
    ): Pair<Int, List<DuplicateGroup>> {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val candidates = mutableListOf<Triple<Uri, String, Long>>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        fun walk(parentDocId: String, depth: Int) {
            if (depth > 4 || candidates.size >= MAX_SCAN_FILES) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext() && candidates.size < MAX_SCAN_FILES) {
                        val docId = cursor.getString(idCol) ?: continue
                        val name = cursor.getString(nameCol) ?: "file"
                        val mime = cursor.getString(mimeCol) ?: ""
                        val size = cursor.getLong(sizeCol)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docId, depth + 1)
                        } else if (size > 0L) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            candidates += Triple(docUri, name, size)
                        }
                    }
                }
            }
        }
        walk(rootDocId, 0)

        val sizeGroups = candidates.groupBy { it.third }.filterValues { it.size >= 2 }
        val totalToHash = sizeGroups.values.sumOf { it.size }
        var hashedCount = 0
        val byHash = mutableMapOf<String, MutableList<ScannedDupItem>>()

        for ((size, group) in sizeGroups) {
            for ((uri, name, _) in group) {
                val hash = runCatching { computeSha256(context, uri) }.getOrNull()
                hashedCount++
                onProgress(hashedCount, totalToHash.coerceAtLeast(1))
                if (hash != null) {
                    byHash.getOrPut(hash) { mutableListOf() } += ScannedDupItem(uri, name, size, hash)
                }
            }
        }

        val duplicates = byHash.values
            .filter { it.size >= 2 }
            .map { items ->
                DuplicateGroup(
                    sha256 = items.first().sha256,
                    sizeBytes = items.first().sizeBytes,
                    items = items.sortedBy { it.name.lowercase() },
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        return candidates.size to duplicates
    }

    private fun computeSha256(context: Context, uri: Uri): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("unreadable")
        input.use { stream ->
            while (true) {
                val r = stream.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun deleteDocument(context: Context, uri: Uri): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    }.getOrDefault(false)
}
