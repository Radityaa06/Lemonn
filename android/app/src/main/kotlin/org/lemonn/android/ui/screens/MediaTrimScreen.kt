// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.AndroidMediaTarget
import org.lemonn.android.engine.MediaEngine
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val tenths = (ms % 1000L) / 100L
    return if (mins > 0) String.format(java.util.Locale.US, "%d:%02d.%d", mins, secs, tenths)
    else String.format(java.util.Locale.US, "%d.%ds", secs, tenths)
}

/**
 * Precision timeline trimmer supporting BOTH Audio (with live waveform bars)
 * and Video (with frame filmstrip). Includes 15s, 20s, 30s, 60s, Custom, and Full presets
 * plus exact RangeSlider dragging and -1s / +1s fine-nudge controls!
 */
@Composable
fun MediaTrimScreen(
    file: PickedFileInfo,
    isAudioOnly: Boolean,
    isWorking: Boolean,
    onRunTrim: (startMs: Long, endMs: Long, target: AndroidMediaTarget, exportWav: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var durationMs by remember { mutableLongStateOf(0L) }
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var waveform by remember { mutableStateOf<List<Float>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    var startMs by remember { mutableFloatStateOf(0f) }
    var endMs by remember { mutableFloatStateOf(15_000f) }
    var activePreset by remember { mutableStateOf("15s") }
    var selectedTarget by remember {
        mutableStateOf(if (isAudioOnly) AndroidMediaTarget.M4A_AAC else AndroidMediaTarget.MP4_H264)
    }
    var exportWav by remember { mutableStateOf(false) }
    var isPreviewing by remember { mutableStateOf(false) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        isPreviewing = false
        runCatching { previewPlayer?.stop() }
        runCatching { previewPlayer?.release() }
        previewPlayer = null
    }

    DisposableEffect(Unit) {
        onDispose {
            stopPreview()
            thumbs.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(isPreviewing, startMs, endMs) {
        if (!isPreviewing) return@LaunchedEffect
        val mp = previewPlayer ?: return@LaunchedEffect
        while (isPreviewing) {
            val pos = runCatching { mp.currentPosition.toFloat() }.getOrDefault(endMs)
            if (pos >= endMs) {
                stopPreview()
                break
            }
            delay(100)
        }
    }

    LaunchedEffect(file.uri, isAudioOnly) {
        loading = true
        val dur = withContext(Dispatchers.IO) { MediaEngine.getVideoDurationMs(context, file.uri) }
        durationMs = dur.coerceAtLeast(1000L)
        startMs = 0f
        endMs = minOf(durationMs.toFloat(), 15_000f)
        activePreset = if (durationMs <= 15_000L) "Full" else "15s"
        if (isAudioOnly) {
            waveform = withContext(Dispatchers.IO) { MediaEngine.extractAudioWaveform(context, file.uri, bars = 48) }
        } else {
            thumbs = withContext(Dispatchers.IO) { MediaEngine.extractTimelineThumbnails(context, file.uri, count = 8) }
        }
        loading = false
    }

    val safeMax = durationMs.coerceAtLeast(1000L).toFloat()
    val clipMs = (endMs - startMs).toLong().coerceAtLeast(0L)

    fun applyDurationPreset(label: String, lengthMs: Long?) {
        activePreset = label
        if (lengthMs == null) {
            startMs = 0f
            endMs = safeMax
        } else {
            val clampedLen = lengthMs.toFloat().coerceAtMost(safeMax)
            val newEnd = (startMs + clampedLen).coerceAtMost(safeMax)
            val newStart = if (newEnd - clampedLen >= 0f) newEnd - clampedLen else 0f
            startMs = newStart
            endMs = (newStart + clampedLen).coerceAtMost(safeMax)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        org.lemonn.android.ui.components.LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAudioOnly) "Trim Audio" else "Trim Video",
                        style = MaterialTheme.typography.headlineLarge,
                        color = org.lemonn.android.ui.theme.StudioText,
                    )
                    Text(
                        text = file.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = org.lemonn.android.ui.theme.StudioTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "← Back",
                    style = MaterialTheme.typography.labelLarge,
                    color = org.lemonn.android.ui.theme.StudioText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlass)
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            // Exact duration preset chips: 15s, 20s, 30s, 60s, Custom, Full
            val presets: List<Pair<String, Long?>> = listOf(
                "15s" to 15_000L,
                "20s" to 20_000L,
                "30s" to 30_000L,
                "60s" to 60_000L,
                "Custom" to -1L,
                "Full" to null,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { (label, lenMs) ->
                    val active = activePreset == label
                    val enabled = lenMs == null || lenMs == -1L || lenMs <= durationMs + 500L
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else org.lemonn.android.ui.theme.StudioGlass.copy(alpha = if (enabled) 0.94f else 0.45f))
                            .border(1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                            .clickable(enabled = enabled, role = Role.Button) {
                                if (lenMs == -1L) activePreset = "Custom"
                                else applyDurationPreset(label, lenMs)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonInk else if (enabled) org.lemonn.android.ui.theme.StudioText else org.lemonn.android.ui.theme.StudioTextMuted,
                        )
                    }
                }
            }

            // Visual timeline (waveform for audio / filmstrip for video) + exact RangeSlider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                    .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Start ${formatMs(startMs.toLong())}", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LemonGreen.copy(alpha = 0.22f))
                            .border(1.dp, LemonGreen, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Clip: ${formatMs(clipMs)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonGreen,
                        )
                    }
                    Text("End ${formatMs(endMs.toLong())}", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF121316))
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                if (isAudioOnly) {
                    val bars = if (waveform.isNotEmpty()) waveform else List(48) { idx ->
                        val v = kotlin.math.abs(kotlin.math.sin(idx * 0.45f)) * 0.65f + 0.25f
                        v
                    }
                    val startFrac = (startMs / safeMax).coerceIn(0f, 1f)
                    val endFrac = (endMs / safeMax).coerceIn(0f, 1f)
                    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp)) {
                        val count = bars.size
                        val slotW = size.width / count
                        val barW = (slotW * 0.62f).coerceAtLeast(2f)
                        bars.forEachIndexed { idx, amp ->
                            val frac = (idx + 0.5f) / count
                            val inside = frac in startFrac..endFrac
                            val h = (size.height * amp).coerceAtLeast(6f)
                            drawRoundRect(
                                color = if (inside) LemonYellow else Color.White.copy(alpha = 0.25f),
                                topLeft = Offset(idx * slotW + (slotW - barW) / 2f, (size.height - h) / 2f),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(4f, 4f),
                            )
                        }
                    }
                } else {
                    if (thumbs.isNotEmpty()) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            thumbs.forEach { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                        // Dim excluded regions left and right
                        val startFrac = (startMs / safeMax).coerceIn(0f, 1f)
                        val endFrac = (endMs / safeMax).coerceIn(0f, 1f)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sx = size.width * startFrac
                            val ex = size.width * endFrac
                            if (sx > 0f) drawRect(Color.Black.copy(alpha = 0.62f), Offset.Zero, Size(sx, size.height))
                            if (ex < size.width) drawRect(Color.Black.copy(alpha = 0.62f), Offset(ex, 0f), Size(size.width - ex, size.height))
                            drawRect(LemonYellow, Offset(sx, 0f), Size(4f, size.height))
                            drawRect(LemonYellow, Offset((ex - 4f).coerceAtLeast(0f), 0f), Size(4f, size.height))
                        }
                    } else {
                        Text(
                            text = if (loading) "Loading timeline…" else "Total: ${formatMs(durationMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LemonCream,
                        )
                    }
                }
            }

            RangeSlider(
                value = startMs..endMs,
                onValueChange = { range ->
                    val minGap = 500f.coerceAtMost(safeMax)
                    if (range.endInclusive - range.start >= minGap) {
                        startMs = range.start.coerceIn(0f, safeMax)
                        endMs = range.endInclusive.coerceIn(startMs + minGap, safeMax)
                        activePreset = "Custom"
                    }
                },
                valueRange = 0f..safeMax,
                colors = SliderDefaults.colors(
                    thumbColor = LemonYellow,
                    activeTrackColor = LemonGreen,
                    inactiveTrackColor = org.lemonn.android.ui.theme.StudioGlassElevated,
                ),
            )

            // Precision -1s / +1s fine nudge controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NudgeChip("-1s") {
                        startMs = (startMs - 1000f).coerceAtLeast(0f)
                        activePreset = "Custom"
                    }
                    NudgeChip("+1s") {
                        startMs = (startMs + 1000f).coerceAtMost((endMs - 500f).coerceAtLeast(0f))
                        activePreset = "Custom"
                    }
                }
                Text("Fine-tune", style = MaterialTheme.typography.bodyMedium, color = org.lemonn.android.ui.theme.StudioTextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NudgeChip("-1s") {
                        endMs = (endMs - 1000f).coerceAtLeast((startMs + 500f).coerceAtMost(safeMax))
                        activePreset = "Custom"
                    }
                    NudgeChip("+1s") {
                        endMs = (endMs + 1000f).coerceAtMost(safeMax)
                        activePreset = "Custom"
                    }
                }
            }
        }

        // Output format selector
        Text("Output format", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isAudioOnly) {
                listOf(false to "M4A (AAC)", true to "WAV (Lossless)").forEach { (wavFlag, label) ->
                    val active = exportWav == wavFlag
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                            .border(1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) {
                                exportWav = wavFlag
                                selectedTarget = AndroidMediaTarget.M4A_AAC
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) LemonInk else org.lemonn.android.ui.theme.StudioText)
                    }
                }
            } else {
                listOf(
                    AndroidMediaTarget.MP4_H264 to "MP4",
                    AndroidMediaTarget.MP4_720P to "720p MP4",
                    AndroidMediaTarget.M4A_AAC to "Audio M4A",
                ).forEach { (target, label) ->
                    val active = selectedTarget == target && !exportWav
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                            .border(1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) {
                                exportWav = false
                                selectedTarget = target
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) LemonInk else org.lemonn.android.ui.theme.StudioText)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        LemonnPillButton(
            text = if (isPreviewing) "Stop preview" else "▶ Preview clip (${formatMs(clipMs)})",
            onClick = {
                if (isPreviewing) {
                    stopPreview()
                } else {
                    stopPreview()
                    runCatching {
                        val mp = MediaPlayer().apply {
                            setDataSource(context, file.uri)
                            setVolume(1f, 1f)
                            prepare()
                            seekTo(startMs.toInt().coerceAtLeast(0))
                            setOnCompletionListener { stopPreview() }
                            start()
                        }
                        previewPlayer = mp
                        isPreviewing = true
                    }.onFailure {
                        stopPreview()
                    }
                }
            },
            enabled = !isWorking && clipMs >= 500L && !loading,
            containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
            contentColor = org.lemonn.android.ui.theme.StudioText,
            borderColor = org.lemonn.android.ui.theme.StudioBorder,
        )

        LemonnPillButton(
            text = if (isWorking) "Trimming…" else "Trim & save (${formatMs(clipMs)})",
            onClick = {
                stopPreview()
                onRunTrim(startMs.toLong(), endMs.toLong(), selectedTarget, exportWav)
            },
            enabled = !isWorking && clipMs >= 500L && !loading,
            containerColor = LemonYellow,
            contentColor = LemonInk,
        )
        }
    }
}

@Composable
private fun NudgeChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(org.lemonn.android.ui.theme.StudioGlassElevated)
            .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = LemonYellow,
        )
    }
}
