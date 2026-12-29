// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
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
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class AndroidMediaTarget(
    val extension: String,
    val mimeType: String,
    val label: String,
    val removeVideo: Boolean = false,
    val removeAudio: Boolean = false,
    val maxHeight: Int? = null,
    val clipEndMs: Long? = null,
) {
    MP4_H264("mp4", "video/mp4", "MP4"),
    MP4_480P("mp4", "video/mp4", "480p MP4", maxHeight = 480),
    MP4_720P("mp4", "video/mp4", "720p MP4", maxHeight = 720),
    MP4_1080P("mp4", "video/mp4", "1080p MP4", maxHeight = 1080),
    MP4_TRIM_15S("mp4", "video/mp4", "15s Clip MP4", clipEndMs = 15_000L),
    MP4_MUTED("mp4", "video/mp4", "Muted MP4", removeAudio = true),
    M4A_AAC("m4a", "audio/mp4", "M4A", removeVideo = true),
    M4A_TRIM_30S("m4a", "audio/mp4", "30s Clip M4A", removeVideo = true, clipEndMs = 30_000L),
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
                    val mediaItem = MediaItem.Builder()
                        .setUri(inputUri)
                        .apply {
                            if (target.clipEndMs != null) {
                                setClippingConfiguration(
                                    MediaItem.ClippingConfiguration.Builder()
                                        .setStartPositionMs(0L)
                                        .setEndPositionMs(target.clipEndMs)
                                        .build(),
                                )
                            }
                        }
                        .build()
                    val editedItem = EditedMediaItem.Builder(mediaItem)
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

    /**
     * Decodes an audio track (from audio or video files) into uncompressed 16-bit PCM WAV
     * using Android's built-in MediaExtractor + MediaCodec — 100% offline, zero FFmpeg.
     */
    fun convertToWav(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val tempWav = File(context.cacheDir, "lemonn_wav_${System.nanoTime()}.wav")
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, inputUri, null)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                throw IllegalStateException("No audio track found in this file.")
            }
            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            RandomAccessFile(tempWav, "rw").use { raf ->
                // Write placeholder 44-byte WAV header; patched after PCM length is known.
                raf.write(ByteArray(44))
                val info = MediaCodec.BufferInfo()
                var totalPcmBytes = 0L
                var inputDone = false
                var outputDone = false
                val maxPcmBytes = 250L * 1024L * 1024L // safety cap (~24 min stereo 44.1kHz)

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                    )
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        sampleSize,
                                        extractor.sampleTime,
                                        0,
                                    )
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val chunk = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(chunk)
                                raf.write(chunk)
                                totalPcmBytes += chunk.size
                                if (totalPcmBytes >= maxPcmBytes) {
                                    throw IllegalStateException("Audio is too long for uncompressed WAV export.")
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }

                if (totalPcmBytes <= 0L) {
                    throw IllegalStateException("Decoded audio was empty.")
                }

                raf.seek(0L)
                raf.write(buildWavHeader(totalPcmBytes, sampleRate, channels, bitsPerSample = 16))
            }

            tempWav.inputStream().use { input ->
                input.copyTo(outputStream, bufferSize = 64 * 1024)
            }
            outputStream.flush()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            tempWav.delete()
        }
    }

    internal fun buildWavHeader(
        pcmDataSize: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ): ByteArray {
        val byteRate = sampleRate.toLong() * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val riffChunkSize = (36L + pcmDataSize).toInt()
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // PCM format
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate.toInt())
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcmDataSize.toInt())
        return buf.array()
    }
}
