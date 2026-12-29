// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.sqrt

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
    val speedMultiplier: Float? = null,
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
    MP4_SPEED_2X("mp4", "video/mp4", "2× Speed MP4", speedMultiplier = 2.0f),
    M4A_AAC("m4a", "audio/mp4", "M4A", removeVideo = true),
    M4A_TRIM_15S("m4a", "audio/mp4", "15s Clip M4A", removeVideo = true, clipEndMs = 15_000L),
    M4A_TRIM_30S("m4a", "audio/mp4", "30s Clip M4A", removeVideo = true, clipEndMs = 30_000L),
    M4A_TRIM_60S("m4a", "audio/mp4", "60s Clip M4A", removeVideo = true, clipEndMs = 60_000L),
}

object MediaEngine {
    /**
     * Converts local video/audio using Media3 Transformer (H.264/AAC inside MP4 or AAC inside M4A).
     * Supports clipping, resizing, rotation, grayscale, mute, and synced 2× playback speed.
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
                    val audioProcessors = mutableListOf<AudioProcessor>()
                    val videoEffects = mutableListOf<Effect>()

                    val speed = target.speedMultiplier
                    if (speed != null && speed > 0f && speed != 1f) {
                        val speedProvider = object : SpeedProvider {
                            override fun getSpeed(timeUs: Long): Float = speed
                            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                        }
                        @Suppress("DEPRECATION")
                        val pair = Effects.createExperimentalSpeedChangingEffect(speedProvider)
                        if (!target.removeAudio) audioProcessors.add(pair.first)
                        if (!target.removeVideo) videoEffects.add(pair.second)
                    }

                    if (!target.removeVideo) {
                        if (target.maxHeight != null) {
                            videoEffects.add(Presentation.createForHeight(target.maxHeight))
                        }
                        if (target.rotateDegrees != null) {
                            videoEffects.add(
                                ScaleAndRotateTransformation.Builder()
                                    .setRotationDegrees(target.rotateDegrees)
                                    .build(),
                            )
                        }
                        if (target.grayscale) {
                            videoEffects.add(RgbFilter.createGrayscaleFilter())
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
                            if (audioProcessors.isNotEmpty() || videoEffects.isNotEmpty()) {
                                setEffects(Effects(audioProcessors, videoEffects))
                            }
                        }
                        .build()

                    val builder = Transformer.Builder(context)
                    if (!target.removeAudio) builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
                    if (!target.removeVideo) builder.setVideoMimeType(MimeTypes.VIDEO_H264)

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

    /**
     * Compresses a video toward [targetBytes] by computing the exact H.264 target bitrate
     * from clip duration and stepping down resolution automatically for tight MB targets.
     */
    @OptIn(UnstableApi::class)
    suspend fun compressVideoToTargetBytes(
        context: Context,
        inputUri: Uri,
        targetBytes: Long,
        outputStream: OutputStream,
    ) {
        val durationMs = getVideoDurationMs(context, inputUri).coerceAtLeast(1000L)
        val durationSec = durationMs / 1000.0
        val audioBitrateBps = 96_000L
        val rawTotalBps = ((targetBytes * 8L).toDouble() / durationSec * 0.88).toLong()
        val videoBitrateBps = (rawTotalBps - audioBitrateBps).coerceIn(180_000L, 12_000_000L).toInt()
        val maxHeight = when {
            videoBitrateBps < 650_000 -> 360
            videoBitrateBps < 1_400_000 -> 480
            videoBitrateBps < 3_000_000 -> 720
            else -> 1080
        }

        val tempOut = File(context.cacheDir, "lemonn_vcmp_${System.nanoTime()}.mp4")
        try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val mediaItem = MediaItem.fromUri(inputUri)
                    val editedItem = EditedMediaItem.Builder(mediaItem)
                        .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(maxHeight))))
                        .build()
                    val encoderFactory = DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder()
                                .setBitrate(videoBitrateBps)
                                .build(),
                        )
                        .build()
                    val transformer = Transformer.Builder(context)
                        .setEncoderFactory(encoderFactory)
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (cont.isActive) cont.resume(Unit)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if (cont.isActive) cont.resumeWithException(exportException)
                            }
                        })
                        .build()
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
                    throw IllegalStateException("Video compression produced an empty file.")
                }
                tempOut.inputStream().use { it.copyTo(outputStream, 64 * 1024) }
                outputStream.flush()
            }
        } finally {
            tempOut.delete()
        }
    }

    /**
     * Studio audio processor: boosts volume (50%–300%) with soft tanh anti-clipping limiter,
     * optional peak loudness normalization, and speed control (0.75×–2.0×) exported as lossless WAV.
     */
    fun processAudioStudioToWav(
        context: Context,
        inputUri: Uri,
        gainMultiplier: Float = 1.0f,
        normalize: Boolean = false,
        speedMultiplier: Float = 1.0f,
        outputStream: OutputStream,
    ) {
        val tempPcm = File(context.cacheDir, "lemonn_astudio_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, tempPcm, 36L * 1024L * 1024L)
            val frameSize = channels * 2
            val totalFrames = (pcmBytes / frameSize).toInt().coerceAtLeast(1)

            // Peak scan when normalize is requested
            var normFactor = 1.0f
            if (normalize) {
                var peak = 1
                val buf = ByteArray(frameSize * 2048)
                tempPcm.inputStream().buffered(64 * 1024).use { input ->
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        var i = 0
                        while (i + 1 < r) {
                            val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
                            val a = abs(s)
                            if (a > peak) peak = a
                            i += 2
                        }
                    }
                }
                normFactor = (29_000f / peak.toFloat()).coerceIn(0.5f, 4.0f)
            }

            val totalGain = (gainMultiplier.coerceIn(0.3f, 3.5f) * normFactor).coerceIn(0.3f, 5.0f)
            val speed = speedMultiplier.coerceIn(0.5f, 2.5f)
            val outFrames = (totalFrames / speed).toInt().coerceAtLeast(1)
            val outPcmBytes = outFrames.toLong() * frameSize

            // Load into short buffer safely via streaming if small, or direct windowed resample
            val fullSamples = ShortArray(totalFrames * channels)
            val readBuf = ByteArray(frameSize * 2048)
            var outSamplePos = 0
            tempPcm.inputStream().buffered(64 * 1024).use { input ->
                while (outSamplePos < fullSamples.size) {
                    val r = input.read(readBuf)
                    if (r <= 0) break
                    var i = 0
                    while (i + 1 < r && outSamplePos < fullSamples.size) {
                        fullSamples[outSamplePos++] = ((readBuf[i + 1].toInt() shl 8) or (readBuf[i].toInt() and 0xFF)).toShort()
                        i += 2
                    }
                }
            }

            outputStream.write(buildWavHeader(outPcmBytes, sampleRate, channels, 16))
            val outBuf = ByteArray(frameSize * 1024)
            var outBufIdx = 0
            val tanhDenom = kotlin.math.tanh(1.5)
            for (f in 0 until outFrames) {
                val srcPos = f * speed
                val i0 = srcPos.toInt().coerceIn(0, totalFrames - 1)
                val i1 = (i0 + 1).coerceAtMost(totalFrames - 1)
                val frac = srcPos - i0
                for (c in 0 until channels) {
                    val s0 = fullSamples[i0 * channels + c].toFloat()
                    val s1 = fullSamples[i1 * channels + c].toFloat()
                    val interp = (s0 + (s1 - s0) * frac) / 32768.0
                    val boosted = interp * totalGain
                    val limited = if (kotlin.math.abs(boosted) > 0.85) {
                        kotlin.math.tanh(boosted * 1.5) / tanhDenom
                    } else boosted
                    val v = (limited.coerceIn(-1.0, 1.0) * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    outBuf[outBufIdx++] = (v and 0xFF).toByte()
                    outBuf[outBufIdx++] = ((v ushr 8) and 0xFF).toByte()
                    if (outBufIdx >= outBuf.size) {
                        outputStream.write(outBuf, 0, outBufIdx)
                        outBufIdx = 0
                    }
                }
            }
            if (outBufIdx > 0) outputStream.write(outBuf, 0, outBufIdx)
            outputStream.flush()
        } finally {
            tempPcm.delete()
        }
    }

    fun getVideoDurationMs(context: Context, inputUri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, inputUri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun extractTimelineThumbnails(context: Context, inputUri: Uri, count: Int = 8): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(context, inputUri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return emptyList()
            for (i in 0 until count) {
                val frac = (i + 0.5f) / count.toFloat()
                val timeUs = (durationMs * frac * 1000f).toLong()
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (raw != null) {
                    val targetH = 128
                    val scale = targetH.toFloat() / raw.height.coerceAtLeast(1)
                    val targetW = (raw.width * scale).toInt().coerceIn(64, 240)
                    val thumb = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                    if (thumb !== raw) raw.recycle()
                    frames += thumb
                }
            }
        } catch (_: Throwable) {
            // Gracefully leave blank if codec cannot decode preview strip
        } finally {
            runCatching { retriever.release() }
        }
        return frames
    }

    /** Extracts normalized amplitude bars (0.12..1.0) for the audio timeline waveform. */
    fun extractAudioWaveform(context: Context, inputUri: Uri, bars: Int = 48): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, inputUri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if ((fmt.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) return emptyList()
            extractor.selectTrack(trackIndex)
            val durationUs = format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bucketSums = DoubleArray(bars)
            val bucketCounts = IntArray(bars)
            val info = MediaCodec.BufferInfo()
            // Sample evenly across the track by seeking to each bar window (fast even for long audio!)
            val stepUs = durationUs / bars.coerceAtLeast(1)
            for (b in 0 until bars) {
                extractor.seekTo(b * stepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
                var done = false
                var attempts = 0
                while (!done && attempts < 12) {
                    attempts++
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sz = extractor.readSampleData(inBuf, 0)
                            if (sz > 0) {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            } else {
                                break
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size >= 2) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            var sumSq = 0.0
                            val n = shortBuf.remaining().coerceAtMost(512)
                            for (k in 0 until n) {
                                val s = shortBuf.get(k) / 32768.0
                                sumSq += s * s
                            }
                            if (n > 0) {
                                bucketSums[b] += sqrt(sumSq / n)
                                bucketCounts[b]++
                                done = true
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
            val raw = FloatArray(bars) { i ->
                if (bucketCounts[i] > 0) (bucketSums[i] / bucketCounts[i]).toFloat() else 0.05f
            }
            val maxVal = raw.maxOrNull()?.coerceAtLeast(0.05f) ?: 1f
            raw.map { (it / maxVal).coerceIn(0.12f, 1.0f) }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Extracts a crisp PNG frame snapshot at ~1s (or midpoint if shorter) from a video. */
    fun extractSnapshot(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, inputUri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val timeUs = if (durationMs > 1200L) 1_000_000L else (durationMs * 500L).coerceAtLeast(0L)
            val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("Could not extract a frame from this video.")
            try {
                val ok = frame.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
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
     * Converts a video clip (up to 10 seconds) into a real looping animated GIF89a purely offline.
     * Uses a 256-color fixed RGB+gray palette with LZW compression for fast, predictable output.
     */
    fun videoToGif(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
        maxDurationMs: Long = 10_000L,
        fps: Int = 7,
        maxWidth: Int = 360,
    ) {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(context, inputUri)
            val totalMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            if (totalMs <= 0L) throw IllegalStateException("Could not read video duration.")
            val clipMs = minOf(totalMs, maxDurationMs)
            val stepMs = (1000L / fps.coerceIn(2, 10)).coerceAtLeast(100L)
            var tMs = 0L
            var outW = 0
            var outH = 0
            while (tMs < clipMs && frames.size < 60) {
                val raw = retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                if (raw != null) {
                    if (outW == 0) {
                        val scale = minOf(1f, maxWidth.toFloat() / raw.width.coerceAtLeast(1))
                        outW = (raw.width * scale).toInt().coerceIn(32, maxWidth)
                        outH = (raw.height * scale).toInt().coerceIn(32, maxWidth * 2)
                    }
                    val scaled = Bitmap.createScaledBitmap(raw, outW, outH, true)
                    if (scaled !== raw) raw.recycle()
                    frames += scaled
                }
                tMs += stepMs
            }
            if (frames.isEmpty()) throw IllegalStateException("Could not extract frames for GIF.")
            val delayCs = (100 / fps.coerceIn(2, 10)).coerceAtLeast(10)
            encodeAnimatedGif89a(frames, outW, outH, delayCs, outputStream)
        } finally {
            frames.forEach { it.recycle() }
            runCatching { retriever.release() }
        }
    }

    internal fun encodeAnimatedGif89a(
        frames: List<Bitmap>,
        width: Int,
        height: Int,
        delayCs: Int,
        outputStream: OutputStream,
    ) {
        val out = outputStream.buffered(64 * 1024)
        // Header: GIF89a
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical Screen Descriptor (width, height, packed=GCT 8-bit 256 colors, bg, aspect)
        writeShortLE(out, width)
        writeShortLE(out, height)
        out.write(0xF7) // Global Color Table flag=1, color res=7, sort=0, size=7 (2^(7+1) = 256)
        out.write(0)
        out.write(0)

        // Global Color Table: 6×6×6 RGB cube (216 colors) + 40 grayscale shades = 256 entries
        val palette = IntArray(256)
        var pIdx = 0
        val levels = intArrayOf(0, 51, 102, 153, 204, 255)
        for (r in levels) {
            for (g in levels) {
                for (b in levels) {
                    out.write(r)
                    out.write(g)
                    out.write(b)
                    palette[pIdx++] = Color.rgb(r, g, b)
                }
            }
        }
        for (i in 0 until 40) {
            val v = (i * 255) / 39
            out.write(v)
            out.write(v)
            out.write(v)
            palette[pIdx++] = Color.rgb(v, v, v)
        }

        // NETSCAPE2.0 looping extension (infinite loop)
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))

        val pixels = IntArray(width * height)
        val indices = ByteArray(width * height)
        for (bmp in frames) {
            // Graphics Control Extension
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04))
            writeShortLE(out, delayCs)
            out.write(byteArrayOf(0x00, 0x00))

            // Image Descriptor
            out.write(0x2C)
            writeShortLE(out, 0)
            writeShortLE(out, 0)
            writeShortLE(out, width)
            writeShortLE(out, height)
            out.write(0x00)

            bmp.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                // Fast nearest index in 6×6×6 cube (or gray ramp if neutral)
                val spread = maxOf(abs(r - g), abs(g - b), abs(r - b))
                indices[i] = if (spread <= 14) {
                    val luma = (r * 30 + g * 59 + b * 11) / 100
                    (216 + ((luma * 39) / 255).coerceIn(0, 39)).toByte()
                } else {
                    val ri = ((r + 25) / 51).coerceIn(0, 5)
                    val gi = ((g + 25) / 51).coerceIn(0, 5)
                    val bi = ((b + 25) / 51).coerceIn(0, 5)
                    (ri * 36 + gi * 6 + bi).toByte()
                }
            }
            writeLzwImage(out, indices, 8)
        }

        // Trailer
        out.write(0x3B)
        out.flush()
    }

    private fun writeShortLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    /** Simple, spec-compliant GIF LZW encoder emitting 12-bit variable-width codes. */
    private fun writeLzwImage(out: OutputStream, pixels: ByteArray, minCodeSize: Int) {
        out.write(minCodeSize)
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        val maxTableSize = 4096

        val subBuf = ByteArray(255)
        var subLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushSub() {
            if (subLen > 0) {
                out.write(subLen)
                out.write(subBuf, 0, subLen)
                subLen = 0
            }
        }

        fun emitCode(code: Int, codeSize: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                subBuf[subLen++] = (bitBuf and 0xFF).toByte()
                if (subLen == 255) flushSub()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        val table = HashMap<Int, Int>(4096)
        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1

        emitCode(clearCode, codeSize)
        var prefix = pixels[0].toInt() and 0xFF
        for (i in 1 until pixels.size) {
            val k = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val existing = table[key]
            if (existing != null) {
                prefix = existing
            } else {
                emitCode(prefix, codeSize)
                if (nextCode < maxTableSize) {
                    table[key] = nextCode++
                    if (nextCode > (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                } else {
                    emitCode(clearCode, codeSize)
                    table.clear()
                    codeSize = minCodeSize + 1
                    nextCode = eoiCode + 1
                }
                prefix = k
            }
        }
        emitCode(prefix, codeSize)
        emitCode(eoiCode, codeSize)
        if (bitCount > 0) {
            subBuf[subLen++] = (bitBuf and 0xFF).toByte()
        }
        flushSub()
        out.write(0) // Block terminator
    }

    /** Decodes an audio track into uncompressed 16-bit PCM WAV using MediaExtractor + MediaCodec. */
    fun convertToWav(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val tempWav = File(context.cacheDir, "lemonn_wav_${System.nanoTime()}.wav")
        val tempPcm = File(context.cacheDir, "lemonn_pcm_tmp_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, tempPcm, 250L * 1024L * 1024L)
            tempWav.outputStream().buffered(64 * 1024).use { out ->
                out.write(buildWavHeader(pcmBytes, sampleRate, channels, 16))
                tempPcm.inputStream().use { it.copyTo(out, 64 * 1024) }
                out.flush()
            }
            tempWav.inputStream().use { it.copyTo(outputStream, 64 * 1024) }
            outputStream.flush()
        } finally {
            tempPcm.delete()
            tempWav.delete()
        }
    }

    /** Trims an audio clip precisely to [startMs..endMs] with smooth 15 ms fade-in/fade-out (zero pops/clicks). */
    fun trimAudioToWav(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        outputStream: OutputStream,
    ) {
        val tempPcm = File(context.cacheDir, "lemonn_trim_pcm_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(
                context = context,
                inputUri = inputUri,
                tempFile = tempPcm,
                maxBytes = 200L * 1024L * 1024L,
                clipStartUs = startMs.coerceAtLeast(0L) * 1000L,
                clipEndUs = endMs.coerceAtLeast(startMs + 500L) * 1000L,
            )
            val frameSize = channels * 2
            val totalFrames = pcmBytes / frameSize
            val fadeFrames = ((sampleRate * 0.015).toLong()).coerceAtMost(totalFrames / 2)
            outputStream.write(buildWavHeader(pcmBytes, sampleRate, channels, 16))
            val buf = ByteArray(frameSize * 2048)
            var frameIndex = 0L
            tempPcm.inputStream().buffered(64 * 1024).use { input ->
                while (true) {
                    var readTotal = 0
                    while (readTotal < buf.size) {
                        val r = input.read(buf, readTotal, buf.size - readTotal)
                        if (r <= 0) break
                        readTotal += r
                    }
                    val frames = readTotal / frameSize
                    if (frames <= 0) break
                    if (fadeFrames > 0L) {
                        for (f in 0 until frames) {
                            val absF = frameIndex + f
                            val gain = when {
                                absF < fadeFrames -> absF.toFloat() / fadeFrames
                                absF > totalFrames - fadeFrames -> (totalFrames - absF).toFloat() / fadeFrames
                                else -> 1f
                            }
                            if (gain < 0.999f) {
                                val base = f * frameSize
                                for (c in 0 until channels) {
                                    val lo = buf[base + c * 2].toInt() and 0xFF
                                    val hi = buf[base + c * 2 + 1].toInt()
                                    val sample = ((hi shl 8) or lo).toShort()
                                    val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                    buf[base + c * 2] = (scaled and 0xFF).toByte()
                                    buf[base + c * 2 + 1] = ((scaled ushr 8) and 0xFF).toByte()
                                }
                            }
                        }
                    }
                    outputStream.write(buf, 0, frames * frameSize)
                    frameIndex += frames
                    if (readTotal < buf.size) break
                }
            }
            outputStream.flush()
        } finally {
            tempPcm.delete()
        }
    }

    internal fun buildWavHeader(pcmDataSize: Long, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate.toLong() * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val riffChunkSize = (36L + pcmDataSize).toInt()
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate.toInt())
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcmDataSize.toInt())
        return buf.array()
    }

    private fun decodeToRawPcm(
        context: Context,
        inputUri: Uri,
        tempFile: File,
        maxBytes: Long,
        clipStartUs: Long? = null,
        clipEndUs: Long? = null,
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
            if (clipStartUs != null && clipStartUs > 0L) {
                extractor.seekTo(clipStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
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
                                val sampleTime = extractor.sampleTime
                                if (sampleSize < 0 || (clipEndUs != null && sampleTime > clipEndUs + 250_000L)) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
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
                            val pts = info.presentationTimeUs
                            val inWindow = (clipStartUs == null || pts >= clipStartUs) &&
                                (clipEndUs == null || pts <= clipEndUs)
                            if (outBuf != null && info.size > 0 && inWindow) {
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
                            if (clipEndUs != null && pts > clipEndUs) outputDone = true
                        }
                    }
                }
                out.flush()
            }
            if (totalPcmBytes <= 0L) throw IllegalStateException("Decoded audio clip was empty.")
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

    /** Converts audio to mono 16-bit PCM WAV. */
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

    /** Encodes lossless 16-bit big-endian AIFF. */
    fun convertToAiff(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val temp = File(context.cacheDir, "lemonn_aiff_${System.nanoTime()}.pcm")
        try {
            val (pcmBytes, sampleRate, channels) = decodeToRawPcm(context, inputUri, temp, 200L * 1024L * 1024L)
            val numFrames = (pcmBytes / (channels * 2L)).toInt()
            outputStream.write(buildAiffHeader(pcmBytes, sampleRate, channels, numFrames))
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

    internal fun buildAiffHeader(pcmDataSize: Long, sampleRate: Int, channels: Int, numSampleFrames: Int): ByteArray {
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
        buf.putShort(16)
        buf.put(toExtended80(sampleRate))
        buf.put("SSND".toByteArray(Charsets.US_ASCII))
        buf.putInt(ssndDataSize + 8)
        buf.putInt(0)
        buf.putInt(0)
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
                        System.arraycopy(buf, (frames - 1 - f) * frameSize, out, f * frameSize, frameSize)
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
