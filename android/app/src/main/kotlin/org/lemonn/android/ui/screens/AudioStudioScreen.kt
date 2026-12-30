// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.LemonnStudioBackdrop
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted

@Composable
fun AudioStudioScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onProcess: (gain: Float, normalize: Boolean, speed: Float) -> Unit,
    onBack: () -> Unit,
) {
    var volumePct by remember { mutableFloatStateOf(150f) }
    var normalize by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(1.0f) }

    val speedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    Box(modifier = Modifier.fillMaxSize()) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Audio Studio", style = MaterialTheme.typography.headlineLarge, color = StudioText)
                    Text(
                        text = file.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "← Back",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(StudioGlass)
                        .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioGlass.copy(alpha = 0.94f))
                    .border(1.dp, StudioBorder, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Volume Boost", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = StudioText)
                    Text("${volumePct.toInt()}%", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = LemonYellow)
                }
                Slider(
                    value = volumePct,
                    onValueChange = { volumePct = it },
                    valueRange = 50f..300f,
                    colors = SliderDefaults.colors(thumbColor = LemonYellow, activeTrackColor = LemonYellow, inactiveTrackColor = StudioGlassElevated),
                )
                Text(
                    text = "Built-in soft limiter prevents harsh distortion when boosting quiet voice notes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextMuted,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioGlassElevated)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                        .clickable { normalize = !normalize }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = normalize,
                        onCheckedChange = { normalize = it },
                        colors = CheckboxDefaults.colors(checkedColor = LemonYellow, checkmarkColor = LemonInk, uncheckedColor = StudioTextMuted),
                    )
                    Column {
                        Text("Auto-normalize loudness", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = StudioText)
                        Text("Brings peak volume evenly to studio level", style = MaterialTheme.typography.bodyMedium, color = StudioTextMuted)
                    }
                }

                Text("Playback Speed", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = StudioText)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    speedOptions.forEach { opt ->
                        val active = speed == opt
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) LemonYellow else StudioGlassElevated)
                                .border(1.dp, if (active) LemonYellow else StudioBorder, RoundedCornerShape(999.dp))
                                .clickable { speed = opt }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${opt}×",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (active) LemonInk else StudioText,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            LemonnPillButton(
                text = if (isWorking) "Processing…" else "Export boosted WAV",
                onClick = { onProcess(volumePct / 100f, normalize, speed) },
                enabled = !isWorking,
                containerColor = LemonYellow,
                contentColor = LemonInk,
            )
        }
    }
}
