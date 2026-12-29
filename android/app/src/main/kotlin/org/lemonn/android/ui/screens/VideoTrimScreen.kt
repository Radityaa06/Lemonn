// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.AndroidMediaTarget
import org.lemonn.android.engine.MediaEngine
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import java.util.Locale

private fun formatMs(ms: Long): String {
    val totalSec = ms / 1000.0
    val mins = (totalSec / 60).toInt()
    val secs = totalSec - mins * 60
    return String.format(Locale.US, "%d:%04.1f", mins, secs)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoTrimScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onRunTrim: (startMs: Long, endMs: Long, target: AndroidMediaTarget) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var durationMs by remember { mutableStateOf(0L) }
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var sliderRange by remember { mutableStateOf(0f..1f) }
    var selectedTarget by remember { mutableStateOf(AndroidMediaTarget.MP4_H264) }

    LaunchedEffect(file.uri) {
        loading = true
        val (dur, frames) = withContext(Dispatchers.IO) {
            val d = MediaEngine.getVideoDurationMs(context, file.uri)
            val f = if (d > 0L) MediaEngine.extractTimelineThumbnails(context, file.uri, 6) else emptyList()
            d to f
        }
        durationMs = dur
        thumbs = frames
        sliderRange = 0f..dur.coerceAtLeast(1000L).toFloat()
        loading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            thumbs.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    val startMs = sliderRange.start.toLong().coerceIn(0L, durationMs)
    val endMs = sliderRange.endInclusive.toLong().coerceIn(startMs + 500L.coerceAtMost(durationMs), durationMs)
    val clipLenMs = (endMs - startMs).coerceAtLeast(0L)

    val targets = listOf(
        AndroidMediaTarget.MP4_H264 to "MP4",
        AndroidMediaTarget.MP4_720P to "720p",
        AndroidMediaTarget.MP4_480P to "480p",
        AndroidMediaTarget.MP4_MUTED to "Muted",
        AndroidMediaTarget.MP4_GRAY to "B&W",
        AndroidMediaTarget.M4A_AAC to "M4A Audio",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Trim video",
                    style = MaterialTheme.typography.headlineLarge,
                    color = LemonInk,
                )
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LemonInkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Back", style = MaterialTheme.typography.labelLarge, color = LemonInk)
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LemonInk)
            }
        } else if (durationMs <= 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LemonCream)
                    .padding(16.dp),
            ) {
                Text(
                    text = "Could not read video duration. Try another video file.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                )
            }
        } else {
            // Frame strip preview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(LemonCream)
                    .border(1.5.dp, LemonInk.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (thumbs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.5.dp, LemonInk, RoundedCornerShape(12.dp)),
                    ) {
                        thumbs.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxSize(),
                            )
                        }
                    }
                }

                RangeSlider(
                    value = sliderRange,
                    onValueChange = { next ->
                        if (next.endInclusive - next.start >= 500f) {
                            sliderRange = next
                        }
                    },
                    valueRange = 0f..durationMs.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = LemonInk,
                        activeTrackColor = LemonGreen,
                        inactiveTrackColor = LemonInk.copy(alpha = 0.18f),
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Start: ${formatMs(startMs)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LemonInk,
                    )
                    Text(
                        text = "Clip: ${formatMs(clipLenMs)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = LemonInk,
                    )
                    Text(
                        text = "End: ${formatMs(endMs)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LemonInk,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "OUTPUT FORMAT",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = LemonInk.copy(alpha = 0.72f),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    targets.forEach { (target, label) ->
                        val active = target == selectedTarget
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) LemonInk else LemonCream)
                                .border(1.5.dp, LemonInk, RoundedCornerShape(999.dp))
                                .clickable { selectedTarget = target }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (active) LemonYellow else LemonInk,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = { onRunTrim(startMs, endMs, selectedTarget) },
            enabled = durationMs > 0L && clipLenMs >= 300L && !isWorking,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LemonInk, contentColor = LemonCream),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(
                text = if (isWorking) "Trimming..." else "Trim & convert (${formatMs(clipLenMs)})",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
