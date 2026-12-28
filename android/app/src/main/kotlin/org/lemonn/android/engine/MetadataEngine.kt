// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.net.Uri
import java.io.OutputStream

/**
 * Strips EXIF/GPS/XMP/IPTC metadata by decoding upright pixels and re-encoding cleanly
 * without copying any source metadata segments.
 */
object MetadataEngine {
    fun stripImageMetadata(
        context: Context,
        inputUri: Uri,
        displayName: String,
        outputStream: OutputStream,
    ): Pair<AndroidImageFormat, String> {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val format = when (ext) {
            "jpg", "jpeg" -> AndroidImageFormat.JPG
            "webp" -> AndroidImageFormat.WEBP
            else -> AndroidImageFormat.PNG
        }
        ImageEngine.convertImage(context, inputUri, format, outputStream)
        val stem = displayName.substringBeforeLast('.').ifEmpty { "image" }
        return format to "${stem}_clean.${format.extension}"
    }
}
