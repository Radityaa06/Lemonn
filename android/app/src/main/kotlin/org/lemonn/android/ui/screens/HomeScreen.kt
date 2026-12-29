// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.lemonn.android.ads.LemonnBannerAd
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.model.BatchProgress
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.SliceSpec
import org.lemonn.android.model.SliceSubfolder
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.LemonnCircleCanvas
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.ModeTabRow
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.sliceAtRootPoint
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.LocalLemonnStrings
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    selectedMode: CircleMode,
    selectedSubfolder: SliceSubfolder?,
    pickedFile: PickedFileInfo?,
    fileCount: Int,
    selectedSliceId: String?,
    isWorking: Boolean,
    batchProgress: BatchProgress? = null,
    recentEntries: List<HistoryEntry> = emptyList(),
    hasActiveNotifications: Boolean = false,
    onSelectMode: (CircleMode) -> Unit,
    onExitSubfolder: () -> Unit = {},
    onSliceTap: (SliceSpec) -> Unit,
    onChooseFile: () -> Unit,
    onClearFile: () -> Unit = {},
    onCancelWork: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onRecentClick: (HistoryEntry) -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onTourAnchor: (TourTarget, Rect) -> Unit = { _, _ -> },
    onSelectTab: (BottomTab) -> Unit,
) {
    val strings = LocalLemonnStrings.current
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    var circleBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var chipTopLeftInRoot by remember { mutableStateOf(Offset.Zero) }
    var dragStartInRoot by remember { mutableStateOf(Offset.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var hoveredSlice by remember { mutableStateOf<SliceSpec?>(null) }
    var hasDraggedOnce by remember { mutableStateOf(false) }

    val activeSlices = remember(selectedMode, pickedFile?.category, selectedSubfolder) {
        SliceCatalog.slicesFor(selectedMode, pickedFile, selectedSubfolder)
    }

    // Subtle looping upward arrow/ring animation teaching drag-to-slice right after picking a file
    val hintTransition = rememberInfiniteTransition(label = "dragHint")
    val hintProgress by hintTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hintProgress",
    )

    val subtitleText = when {
        batchProgress != null -> "Batch converting ${batchProgress.current} of ${batchProgress.total}…"
        isWorking -> "Working on your file locally..."
        isDragging && hoveredSlice != null && hoveredSlice!!.enabled -> "Release to run: ${hoveredSlice!!.label}"
        isDragging -> "Drag onto any slice of the Circle ↑"
        pickedFile != null && !hasDraggedOnce -> "Drag your file up onto any slice — or tap a slice"
        pickedFile != null && fileCount > 1 -> "${pickedFile.displayName} + ${fileCount - 1} more"
        pickedFile != null -> "${pickedFile.displayName} · ${pickedFile.formattedSize}"
        selectedSubfolder != null -> "${selectedSubfolder.label} · tap center ← to go back"
        else -> SliceCatalog.emptyHintFor(selectedMode)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = appeared,
                enter = fadeIn(tween(260)) + slideInVertically { -it / 2 },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LemonHeaderLogo(modifier = Modifier.size(34.dp))
                            Text(
                                text = "Lemonn",
                                style = MaterialTheme.typography.displayLarge,
                                color = LemonInk,
                            )
                        }
                        AnimatedContent(
                            targetState = subtitleText,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                            label = "homeSubtitle",
                        ) { text ->
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isWorking || pickedFile != null || isDragging) LemonInk else LemonInkMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchIconButton(onClick = onSearchClick)
                        NotificationBellButton(
                            hasBadge = hasActiveNotifications,
                            modifier = Modifier.tourAnchor(TourTarget.BELL, onTourAnchor),
                            onClick = onNotificationsClick,
                        )
                    }
                }
            }

            ModeTabRow(
                selectedMode = selectedMode,
                onSelectMode = onSelectMode,
                modifier = Modifier.tourAnchor(TourTarget.MODE_TABS, onTourAnchor),
            )

            AnimatedContent(
                targetState = Triple(selectedMode, pickedFile?.category, selectedSubfolder),
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(
                        initialScale = 0.90f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    )) togetherWith (fadeOut(tween(120)) + scaleOut(targetScale = 0.94f))
                },
                label = "circleModeSwap",
            ) { (mode, _, subfolder) ->
                val slices = SliceCatalog.slicesFor(mode, pickedFile, subfolder)
                LemonnCircleCanvas(
                    slices = slices,
                    selectedSliceId = selectedSliceId,
                    hoveredSliceId = if (isDragging) hoveredSlice?.id else null,
                    centerLabel = if (isDragging && hoveredSlice != null && hoveredSlice!!.enabled) {
                        "→ ${hoveredSlice!!.label}"
                    } else {
                        null
                    },
                    isInSubfolder = subfolder != null && pickedFile == null,
                    onCenterTap = onExitSubfolder,
                    showDragTargetPulse = pickedFile != null && !isWorking && (!hasDraggedOnce || isDragging),
                    onSliceTap = onSliceTap,
                    isWorking = isWorking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            circleBoundsInRoot = coords.boundsInRoot()
                        }
                        .tourAnchor(TourTarget.CIRCLE, onTourAnchor),
                )
            }

            // Batch progress bar + cancel button when running multiple files
            if (batchProgress != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(LemonCream)
                        .border(2.dp, LemonInk, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Converting ${batchProgress.current} of ${batchProgress.total}",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = LemonInk,
                        )
                        Text(
                            text = "${((batchProgress.current.toFloat() / batchProgress.total.coerceAtLeast(1)) * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonInk,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (batchProgress.current.toFloat() / batchProgress.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = LemonGreen,
                        trackColor = LemonInk.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    )
                    Text(
                        text = batchProgress.currentName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LemonInkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Animated upward drag-guide cue right after picking a file
            if (pickedFile != null && !isWorking) {
                if (!isDragging) {
                    DragGuideArrow(
                        progress = hintProgress,
                        label = if (!hasDraggedOnce) "Drag file up to any slice" else "Drag up to convert again",
                    )
                } else {
                    Spacer(modifier = Modifier.height(22.dp))
                }

                // Draggable File Chip (follows finger smoothly onto the 6-slice Circle!)
                DraggableFileChip(
                    file = pickedFile,
                    fileCount = fileCount,
                    isDragging = isDragging,
                    onClear = onClearFile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            chipTopLeftInRoot = coords.boundsInRoot().topLeft
                        }
                        .pointerInput(pickedFile.uri, activeSlices, circleBoundsInRoot) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    isDragging = true
                                    dragStartInRoot = chipTopLeftInRoot + startOffset
                                    dragDelta = Offset.Zero
                                    hoveredSlice = null
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                },
                                onDragEnd = {
                                    val target = hoveredSlice
                                    isDragging = false
                                    dragDelta = Offset.Zero
                                    hoveredSlice = null
                                    if (target != null) {
                                        hasDraggedOnce = true
                                        if (target.enabled) {
                                            LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                                            onSliceTap(target)
                                        } else {
                                            LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
                                        }
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragDelta = Offset.Zero
                                    hoveredSlice = null
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragDelta += amount
                                    val fingerPoint = dragStartInRoot + dragDelta
                                    val next = sliceAtRootPoint(fingerPoint, circleBoundsInRoot, activeSlices)
                                    if (next?.id != hoveredSlice?.id) {
                                        hoveredSlice = next
                                        if (next != null) {
                                            if (next.enabled) {
                                                LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.TAB_SNAP)
                                            } else {
                                                LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
                                            }
                                        }
                                    }
                                },
                            )
                        },
                )
            }

            LemonnPillButton(
                text = when {
                    isWorking -> strings.cancel
                    pickedFile != null -> strings.chooseAnother
                    else -> strings.chooseFile
                },
                onClick = { if (isWorking) onCancelWork() else onChooseFile() },
                enabled = true,
                containerColor = if (isWorking || pickedFile != null) LemonCream else LemonInk,
                contentColor = if (isWorking || pickedFile != null) LemonInk else LemonCream,
                borderColor = LemonInk,
                modifier = Modifier.tourAnchor(TourTarget.CHOOSE_FILE, onTourAnchor),
            )

            // Compact Recent files strip when idle
            if (pickedFile == null && !isWorking && recentEntries.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.recentFiles,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = LemonInkMuted,
                    )
                    recentEntries.take(2).forEach { entry ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(LemonCream.copy(alpha = 0.85f))
                                .border(1.dp, LemonInk.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button) { onRecentClick(entry) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = entry.outputName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = LemonInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            LemonnBannerAd(modifier = Modifier.fillMaxWidth())

            BottomPillNav(
                activeTab = BottomTab.CIRCLE,
                onSelectTab = onSelectTab,
            )
        }

        // Floating dragged file puck following the user's finger in screen space
        if (isDragging && pickedFile != null) {
            val ext = pickedFile.displayName.substringAfterLast('.', "").uppercase().take(4)
                .ifEmpty { pickedFile.category.label.uppercase().take(4) }
            Box(
                modifier = Modifier
                    .zIndex(50f)
                    .offset {
                        val x = (dragStartInRoot.x + dragDelta.x).roundToInt() - 150
                        val y = (dragStartInRoot.y + dragDelta.y).roundToInt() - 56
                        IntOffset(x, y)
                    }
                    .shadow(14.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (hoveredSlice?.enabled == true) LemonGreen else LemonInk)
                    .border(2.5.dp, LemonYellow, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(LemonYellow)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = ext,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonInk,
                        )
                    }
                    Text(
                        text = if (hoveredSlice?.enabled == true) "Drop → ${hoveredSlice!!.label}" else pickedFile.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hoveredSlice?.enabled == true) LemonInk else LemonCream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DragGuideArrow(
    progress: Float,
    label: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val lift = (1f - progress) * 8f - 4f
        val alpha = (1f - kotlin.math.abs(progress - 0.5f) * 2f).coerceIn(0.3f, 1f)
        Text(
            text = "↑",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = LemonInk.copy(alpha = alpha),
            modifier = Modifier.offset(y = lift.dp).padding(end = 6.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = LemonInk.copy(alpha = 0.85f),
        )
        Text(
            text = "↑",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = LemonInk.copy(alpha = alpha),
            modifier = Modifier.offset(y = lift.dp).padding(start = 6.dp),
        )
    }
}

@Composable
private fun DraggableFileChip(
    file: PickedFileInfo,
    fileCount: Int,
    isDragging: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = file.displayName.substringAfterLast('.', "").uppercase().take(5)
        .ifEmpty { file.category.label.uppercase().take(5) }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (isDragging) LemonCream.copy(alpha = 0.45f) else LemonCream)
            .border(
                width = 2.dp,
                color = if (isDragging) LemonInk.copy(alpha = 0.35f) else LemonInk,
                shape = RoundedCornerShape(18.dp),
            )
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Extension badge
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(LemonInk)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Text(
                text = ext,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = LemonYellow,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = if (fileCount > 1) "${file.displayName} + ${fileCount - 1} more" else file.displayName,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = LemonInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${file.formattedSize} · Hold & drag to a slice",
                style = MaterialTheme.typography.bodyMedium,
                color = LemonInkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Tactile drag handle dots + clear button
        Text(
            text = "⋮⋮",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = LemonInk.copy(alpha = 0.65f),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClear)
                .semantics { contentDescription = "Remove selected file" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✕",
                style = MaterialTheme.typography.labelMedium,
                color = LemonInkMuted,
            )
        }
    }
}

@Composable
private fun LemonHeaderLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height * 0.56f
        val r = minOf(size.width, size.height) * 0.42f
        val w = r * 1.12f
        val h = r * 0.84f

        val body = Path().apply {
            moveTo(cx - w, cy)
            cubicTo(cx - w * 0.88f, cy - h * 0.85f, cx - r * 0.45f, cy - h, cx, cy - h)
            cubicTo(cx + r * 0.45f, cy - h, cx + w * 0.88f, cy - h * 0.85f, cx + w, cy)
            cubicTo(cx + w * 0.88f, cy + h * 0.85f, cx + r * 0.45f, cy + h, cx, cy + h)
            cubicTo(cx - r * 0.45f, cy + h, cx - w * 0.88f, cy + h * 0.85f, cx - w, cy)
            close()
        }
        drawPath(
            path = body,
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFF58A), Color(0xFFFFD000), Color(0xFFDC8F00)),
                center = Offset(cx - r * 0.3f, cy - r * 0.3f),
                radius = r * 1.55f,
            ),
        )
        drawPath(path = body, color = LemonInk, style = Stroke(width = r * 0.14f, join = StrokeJoin.Round))

        drawOval(
            color = Color.White.copy(alpha = 0.72f),
            topLeft = Offset(cx - r * 0.55f, cy - r * 0.50f),
            size = Size(r * 0.52f, r * 0.24f),
        )

        drawLine(
            color = Color(0xFF5E3A1E),
            start = Offset(cx + r * 0.04f, cy - h * 0.88f),
            end = Offset(cx + r * 0.14f, cy - h * 1.30f),
            strokeWidth = r * 0.12f,
            cap = StrokeCap.Round,
        )
        val leaf = Path().apply {
            moveTo(cx + r * 0.12f, cy - h * 1.02f)
            quadraticTo(cx + r * 0.52f, cy - h * 1.72f, cx + r * 0.90f, cy - h * 1.24f)
            quadraticTo(cx + r * 0.52f, cy - h * 0.76f, cx + r * 0.12f, cy - h * 1.02f)
            close()
        }
        drawPath(path = leaf, color = LemonGreen)
        drawPath(path = leaf, color = LemonInk, style = Stroke(width = r * 0.08f, join = StrokeJoin.Round))
    }
}

@Composable
private fun SearchIconButton(
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(top = 6.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(LemonCream)
            .border(1.5.dp, LemonInk, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Search tools" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val w = size.width
            val h = size.height
            val sw = w * 0.12f
            drawCircle(
                color = LemonInk,
                radius = w * 0.30f,
                center = Offset(w * 0.42f, h * 0.42f),
                style = Stroke(width = sw),
            )
            drawLine(
                color = LemonInk,
                start = Offset(w * 0.65f, h * 0.65f),
                end = Offset(w * 0.90f, h * 0.90f),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun NotificationBellButton(
    hasBadge: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .padding(top = 6.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(LemonCream)
            .border(1.5.dp, LemonInk, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (hasBadge) "Notifications (new)" else "Notifications"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val bell = Path().apply {
                moveTo(w * 0.22f, h * 0.72f)
                lineTo(w * 0.78f, h * 0.72f)
                lineTo(w * 0.70f, h * 0.56f)
                cubicTo(w * 0.70f, h * 0.28f, w * 0.62f, h * 0.16f, w * 0.50f, h * 0.16f)
                cubicTo(w * 0.38f, h * 0.16f, w * 0.30f, h * 0.28f, w * 0.30f, h * 0.56f)
                close()
            }
            drawPath(bell, color = LemonInk, style = stroke)
            drawLine(
                color = LemonInk,
                start = Offset(w * 0.50f, h * 0.08f),
                end = Offset(w * 0.50f, h * 0.16f),
                strokeWidth = w * 0.1f,
                cap = StrokeCap.Round,
            )
            drawArc(
                color = LemonInk,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.40f, h * 0.70f),
                size = Size(w * 0.20f, h * 0.18f),
                style = stroke,
            )
        }
        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(LemonGreen)
                    .border(1.5.dp, LemonCream, CircleShape),
            )
        }
    }
}
