// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class AndroidMediaTarget(
    val extension: String,
    val mimeType: String,
    val label: String,
    val removeVideo: Boolean = false,
    val removeAudio: Boolean = false,
    val maxHeight: Int? = null,
) {
    MP4_H264("mp4", "video/mp4", "MP4"),
    MP4_720P("mp4", "video/mp4", "720p MP4", maxHeight = 720),
    MP4_1080P("mp4", "video/mp4", "1080p MP4", maxHeight = 1080),
    MP4_MUTED("mp4", "video/mp4", "Muted MP4", removeAudio = true),
    M4A_AAC("m4a", "audio/mp4", "M4A", removeVideo = true),
}

object MediaEngine {
    /**
     * Converts local video/audio using Media3 Transformer (H.264/AAC inside MP4 or AAC inside M4A).
     * Writes to a temp file in cacheDir first because Media3 Transformer requires a filesystem path,
     * then streams into the SAF OutputStream.
     */
    @OptIn(UnstableApi::class)
    suspend fun transcode(
        context: Context,
        inputUri: Uri,
        target: AndroidMediaTarget,
        outputStream: OutputStream,
    ) {
        val tempOut = File(context.cacheDir, "lemonn_media_${System.nanoTime()}.${target.extension}")
        try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val videoEffects: List<Effect> = if (!target.removeVideo && target.maxHeight != null) {
                        listOf(Presentation.createForHeight(target.maxHeight))
                    } else {
                        emptyList()
                    }
                    val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
                        .setRemoveVideo(target.removeVideo)
                        .setRemoveAudio(target.removeAudio)
                        .apply {
                            if (videoEffects.isNotEmpty()) {
                                setEffects(Effects(emptyList(), videoEffects))
                            }
                        }
                        .build()

                    val builder = Transformer.Builder(context)
                    if (!target.removeAudio) {
                        builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
                    }
                    if (!target.removeVideo) {
                        builder.setVideoMimeType(MimeTypes.VIDEO_H264)
                    }

                    val transformer = builder.addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    }).build()

                    cont.invokeOnCancellation {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            runCatching { transformer.cancel() }
                        }
                    }
                    transformer.start(editedItem, tempOut.absolutePath)
                }
            }

            withContext(Dispatchers.IO) {
                if (!tempOut.exists() || tempOut.length() <= 0L) {
                    throw IllegalStateException("Media3 produced an empty output file.")
                }
                tempOut.inputStream().use { input ->
                    input.copyTo(outputStream, bufferSize = 64 * 1024)
                }
                outputStream.flush()
            }
        } finally {
            tempOut.delete()
        }
    }

    /** Extracts a crisp PNG frame snapshot at ~1s (or start if shorter) from a video. */
    fun extractSnapshot(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, inputUri)
            val durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val timeUs = if (durationMs > 1200L) 1_000_000L else (durationMs * 500L).coerceAtLeast(0L)
            val frame = retriever.getFrameAtTime(timeUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("Could not extract a frame from this video.")
            try {
                val ok = frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outputStream)
                outputStream.flush()
                if (!ok) throw IllegalStateException("Failed to encode snapshot PNG.")
            } finally {
                frame.recycle()
            }
        } finally {
            runCatching { retriever.release() }
        }
    }
}
