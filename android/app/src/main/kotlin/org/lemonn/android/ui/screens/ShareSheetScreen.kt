// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.LemonnPreset
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.SliceSpec
import org.lemonn.android.ui.components.LemonnCircleCanvas
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.ModeTabRow
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonScrim
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.StudioBgMid
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted

@Composable
fun ShareSheetScreen(
    file: PickedFileInfo?,
    fileCount: Int,
    selectedMode: CircleMode,
    selectedSliceId: String?,
    isWorking: Boolean,
    presets: List<LemonnPreset> = emptyList(),
    onPresetTap: (LemonnPreset) -> Unit = {},
    onSelectMode: (CircleMode) -> Unit,
    onSliceTap: (SliceSpec) -> Unit,
    onPrimaryAction: (SliceSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val slices = SliceCatalog.slicesFor(selectedMode, file)
    val selectedSlice = slices.firstOrNull { it.enabled && it.id == selectedSliceId }
    val hasEnabledSlices = slices.any { it.enabled }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonScrim.copy(alpha = 0.88f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + slideInVertically(
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it / 2 },
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(StudioBgMid)
                    .border(1.dp, StudioBorder, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = when {
                        file == null -> "Shared item"
                        fileCount > 1 -> "${file.displayName} + ${fileCount - 1} more"
                        else -> file.displayName
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = StudioText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = if (file != null) {
                        "${file.typeBadge} · ${file.formattedSize}"
                    } else {
                        "Unsupported or unreadable share"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = StudioTextMuted,
                )

                // Saved presets shown FIRST for 1-tap share conversions
                if (presets.isNotEmpty() && file != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "SAVED PRESETS",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonYellow,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(StudioGlass)
                                        .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                                        .clickable(enabled = !isWorking) { onPresetTap(preset) }
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                ) {
                                    Text(
                                        text = "★ ${preset.label}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = StudioText,
                                    )
                                }
                            }
                        }
                    }
                }

                ModeTabRow(
                    selectedMode = selectedMode,
                    onSelectMode = onSelectMode,
                )

                AnimatedContent(
                    targetState = selectedMode,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(120))
                    },
                    label = "shareCircleSwap",
                ) { mode ->
                    LemonnCircleCanvas(
                        slices = SliceCatalog.slicesFor(mode, file),
                        selectedSliceId = selectedSliceId,
                        onSliceTap = onSliceTap,
                        isWorking = isWorking,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (selectedSlice != null) {
                    LemonnPillButton(
                        text = if (isWorking) "Working..." else selectedSlice.actionLabel.ifEmpty { "Run ${selectedSlice.label}" },
                        onClick = { onPrimaryAction(selectedSlice) },
                        enabled = !isWorking && file != null,
                    )
                } else {
                    Text(
                        text = if (hasEnabledSlices) "Tap a slice above to continue." else SliceCatalog.emptyHintFor(selectedMode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LemonInkMuted,
                    )
                    LemonnPillButton(
                        text = "Close",
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}
