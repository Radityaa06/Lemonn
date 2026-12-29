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
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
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
    val rotateDegrees: Float? = null,
    val grayscale: Boolean = false,
) {
    MP4_H264("mp4", "video/mp4", "MP4"),
    MP4_480P("mp4", "video/mp4", "480p MP4", maxHeight = 480),
    MP4_720P("mp4", "video/mp4", "720p MP4", maxHeight = 720),
    MP4_1080P("mp4", "video/mp4", "1080p MP4", maxHeight = 1080),
    MP4_TRIM_15S("mp4", "video/mp4", "15s Clip MP4", clipEndMs = 15_000L),
    MP4_TRIM_30S("mp4", "video/mp4", "30s Clip MP4", clipEndMs = 30_000L),
    MP4_ROTATE_90("mp4", "video/mp4", "Rotated MP4", rotateDegrees = 90f),
    MP4_GRAY("mp4", "video/mp4", "B&W MP4", grayscale = true),
    MP4_MUTED("mp4", "video/mp4", "Muted MP4", removeAudio = true),
    M4A_AAC("m4a", "audio/mp4", "M4A", removeVideo = true),
    M4A_TRIM_15S("m4a", "audio/mp4", "15s Clip M4A", removeVideo = true, clipEndMs = 15_000L),
    M4A_TRIM_30S("m4a", "audio/mp4", "30s Clip M4A", removeVideo = true, clipEndMs = 30_000L),
    M4A_TRIM_60S("m4a", "audio/mp4", "60s Clip M4A", removeVideo = true, clipEndMs = 60_000L),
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
        overrideStartMs: Long? = null,
        overrideEndMs: Long? = null,
    ) {
        val tempOut = File(context.cacheDir, "lemonn_media_${System.nanoTime()}.${target.extension}")
        try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val videoEffects: List<Effect> = buildList {
                        if (!target.removeVideo) {
                            if (target.maxHeight != null) {
                                add(Presentation.createForHeight(target.maxHeight))
                            }
                            if (target.rotateDegrees != null) {
                                add(
                                    ScaleAndRotateTransformation.Builder()
                                        .setRotationDegrees(target.rotateDegrees)
                                        .build(),
                                )
                            }
                            if (target.grayscale) {
                                add(RgbFilter.createGrayscaleFilter())
                            }
                        }
                    }
                    val clipStart = overrideStartMs ?: 0L
                    val clipEnd = overrideEndMs ?: target.clipEndMs
                    val mediaItem = MediaItem.Builder()
                        .setUri(inputUri)
                        .apply {
                            if (clipEnd != null && clipEnd > clipStart) {
                                setClippingConfiguration(
                                    MediaItem.ClippingConfiguration.Builder()
                                        .setStartPositionMs(clipStart)
                                        .setEndPositionMs(clipEnd)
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

    fun getVideoDurationMs(context: Context, inputUri: Uri): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, inputUri)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun extractTimelineThumbnails(
        context: Context,
        inputUri: Uri,
        count: Int = 6,
    ): List<android.graphics.Bitmap> {
        val retriever = android.media.MediaMetadataRetriever()
        val frames = mutableListOf<android.graphics.Bitmap>()
        try {
            retriever.setDataSource(context, inputUri)
            val durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return emptyList()
            for (i in 0 until count) {
                val frac = (i + 0.5f) / count.toFloat()
                val timeUs = (durationMs * frac * 1000f).toLong()
                val raw = retriever.getFrameAtTime(timeUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (raw != null) {
                    val thumb = android.graphics.Bitmap.createScaledBitmap(raw, 120, 120, true)
                    if (thumb !== raw) raw.recycle()
                    frames += thumb
                }
            }
        } catch (_: Throwable) {
            // Leave frames empty if codec cannot decode preview strip
        } finally {
            runCatching { retriever.release() }
        }
        return frames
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

    /** Decodes audio track into raw 16-bit PCM bytes (returned with sampleRate and channelCount). */
    private fun decodeToRawPcm(
        context: Context,
        inputUri: Uri,
        tempFile: File,
        maxBytes: Long,
    ): Triple<Long, Int, Int> {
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

            var totalPcmBytes = 0L
            tempFile.outputStream().buffered(64 * 1024).use { out ->
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val chunk = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(chunk)
                                out.write(chunk)
                                totalPcmBytes += chunk.size
                                if (totalPcmBytes >= maxBytes) {
                                    throw IllegalStateException("Audio exceeds safety size cap for this export.")
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        }
                    }
                }
                out.flush()
            }
            if (totalPcmBytes <= 0L) throw IllegalStateException("Decoded audio was empty.")
            return Triple(totalPcmBytes, sampleRate, channels)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Exports raw uncompressed 16-bit little-endian PCM stream (.pcm). */
    fun convertToPcm(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val temp = File(context.cacheDir, "lemonn_pcm_${System.nanoTime()}.pcm")
        try {
            decodeToRawPcm(context, inputUri, temp, 200L * 1024L * 1024L)
            temp.inputStream().use { it.copyTo(outputStream, bufferSize = 64 * 1024) }
            outputStream.flush()
        } finally {
            temp.delete()
        }
    }

    /** Converts audio to mono 16-bit PCM WAV (halves size for stereo voice/podcasts). */
    fun convertToMonoWav(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val temp = File(context.cacheDir, "lemonn_mpcm_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, temp, 200L * 1024L * 1024L)
            val monoBytes = if (channels <= 1) pcmBytes else (pcmBytes / channels) and 1L.inv()
            outputStream.write(buildWavHeader(monoBytes, sampleRate, channels = 1, bitsPerSample = 16))
            if (channels <= 1) {
                temp.inputStream().use { it.copyTo(outputStream, 64 * 1024) }
            } else {
                val frameBytes = channels * 2
                val inBuf = ByteArray(frameBytes * 2048)
                val outBuf = ByteArray(2 * 2048)
                temp.inputStream().buffered(64 * 1024).use { input ->
                    while (true) {
                        var readTotal = 0
                        while (readTotal < inBuf.size) {
                            val r = input.read(inBuf, readTotal, inBuf.size - readTotal)
                            if (r <= 0) break
                            readTotal += r
                        }
                        val frames = readTotal / frameBytes
                        if (frames <= 0) break
                        for (f in 0 until frames) {
                            var sum = 0
                            val base = f * frameBytes
                            for (c in 0 until channels) {
                                val lo = inBuf[base + c * 2].toInt() and 0xFF
                                val hi = inBuf[base + c * 2 + 1].toInt()
                                sum += (hi shl 8) or lo
                            }
                            val avg = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            outBuf[f * 2] = (avg and 0xFF).toByte()
                            outBuf[f * 2 + 1] = ((avg ushr 8) and 0xFF).toByte()
                        }
                        outputStream.write(outBuf, 0, frames * 2)
                        if (readTotal < inBuf.size) break
                    }
                }
            }
            outputStream.flush()
        } finally {
            temp.delete()
        }
    }

    /** Encodes lossless 16-bit big-endian AIFF (standard macOS/DAW/studio format). */
    fun convertToAiff(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val temp = File(context.cacheDir, "lemonn_aiff_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, temp, 200L * 1024L * 1024L)
            val numFrames = (pcmBytes / (channels * 2L)).toInt()
            outputStream.write(buildAiffHeader(pcmBytes, sampleRate, channels, numFrames))
            // Swap little-endian PCM pairs to big-endian AIFF samples
            val buf = ByteArray(64 * 1024)
            temp.inputStream().buffered(64 * 1024).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    val even = read and 1.inv()
                    var i = 0
                    while (i < even) {
                        val tmp = buf[i]
                        buf[i] = buf[i + 1]
                        buf[i + 1] = tmp
                        i += 2
                    }
                    outputStream.write(buf, 0, even)
                }
            }
            outputStream.flush()
        } finally {
            temp.delete()
        }
    }

    internal fun buildAiffHeader(
        pcmDataSize: Long,
        sampleRate: Int,
        channels: Int,
        numSampleFrames: Int,
    ): ByteArray {
        val ssndDataSize = pcmDataSize.toInt()
        val formSize = 46 + ssndDataSize
        val buf = ByteBuffer.allocate(54).order(ByteOrder.BIG_ENDIAN)
        buf.put("FORM".toByteArray(Charsets.US_ASCII))
        buf.putInt(formSize)
        buf.put("AIFF".toByteArray(Charsets.US_ASCII))
        buf.put("COMM".toByteArray(Charsets.US_ASCII))
        buf.putInt(18)
        buf.putShort(channels.toShort())
        buf.putInt(numSampleFrames)
        buf.putShort(16) // sampleSize
        buf.put(toExtended80(sampleRate))
        buf.put("SSND".toByteArray(Charsets.US_ASCII))
        buf.putInt(ssndDataSize + 8)
        buf.putInt(0) // offset
        buf.putInt(0) // blockSize
        return buf.array()
    }

    private fun toExtended80(value: Int): ByteArray {
        if (value <= 0) return ByteArray(10)
        var exp = 16383 + 31
        var mant = value.toLong()
        while ((mant and 0x80000000L) == 0L) {
            mant = mant shl 1
            exp--
        }
        return ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(exp.toShort())
            putInt(mant.toInt())
            putInt(0)
        }.array()
    }

    /** Reverses audio playback (16-bit PCM WAV, capped at 60 MB for instant on-device speed). */
    fun reverseAudioToWav(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val temp = File(context.cacheDir, "lemonn_rev_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, temp, 60L * 1024L * 1024L)
            val frameSize = channels * 2
            val alignedLen = (pcmBytes / frameSize) * frameSize
            outputStream.write(buildWavHeader(alignedLen, sampleRate, channels, 16))
            RandomAccessFile(temp, "r").use { raf ->
                val framesPerChunk = 8192
                val chunkBytes = framesPerChunk * frameSize
                val buf = ByteArray(chunkBytes)
                val out = ByteArray(chunkBytes)
                var pos = alignedLen
                while (pos > 0L) {
                    val toRead = minOf(chunkBytes.toLong(), pos).toInt()
                    val start = pos - toRead
                    raf.seek(start)
                    raf.readFully(buf, 0, toRead)
                    val frames = toRead / frameSize
                    for (f in 0 until frames) {
                        System.arraycopy(
                            buf,
                            (frames - 1 - f) * frameSize,
                            out,
                            f * frameSize,
                            frameSize,
                        )
                    }
                    outputStream.write(out, 0, frames * frameSize)
                    pos = start
                }
            }
            outputStream.flush()
        } finally {
            temp.delete()
        }
    }
}
