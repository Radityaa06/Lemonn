// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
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
import org.lemonn.android.ui.components.LemonnStudioBackdrop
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
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted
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
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    // Measured window-root coordinates so drag tracking works identically across all DPIs & cutouts
    var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var circleBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var chipBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var puckSize by remember { mutableStateOf(IntSize.Zero) }

    var isDragging by remember { mutableStateOf(false) }
    var fingerInRoot by remember { mutableStateOf(Offset.Zero) }
    var rawDragTilt by remember { mutableFloatStateOf(0f) }
    var hoveredSlice by remember { mutableStateOf<SliceSpec?>(null) }
    var hasDraggedOnce by remember { mutableStateOf(false) }

    // Post-release animation (either magnet-absorb burst onto slice or smooth snap-back to chip dock)
    var ghostActive by remember { mutableStateOf(false) }
    var ghostStart by remember { mutableStateOf(Offset.Zero) }
    var ghostEnd by remember { mutableStateOf(Offset.Zero) }
    var ghostAbsorb by remember { mutableStateOf(false) }
    var ghostLabel by remember { mutableStateOf("") }
    var burstCenterInRoot by remember { mutableStateOf<Offset?>(null) }
    val ghostProgress = remember { Animatable(0f) }
    val burstProgress = remember { Animatable(0f) }

    val activeSlices = remember(selectedMode, pickedFile?.category, selectedSubfolder) {
        SliceCatalog.slicesFor(selectedMode, pickedFile, selectedSubfolder)
    }

    // Keep fresh references for pointerInput WITHOUT restarting the drag gesture mid-flight!
    val latestSlices by rememberUpdatedState(activeSlices)
    val latestCircleBounds by rememberUpdatedState(circleBoundsInRoot)
    val latestChipBounds by rememberUpdatedState(chipBoundsInRoot)
    val latestOnSliceTap by rememberUpdatedState(onSliceTap)

    val puckScale by animateFloatAsState(
        targetValue = when {
            isDragging && hoveredSlice?.enabled == true -> 1.12f
            isDragging -> 1.05f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "puckScale",
    )
    val puckTilt by animateFloatAsState(
        targetValue = if (isDragging) rawDragTilt else 0f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "puckTilt",
    )

    // Looping shimmer/wave transitions for idle guide & live magnetic tether
    val hintTransition = rememberInfiniteTransition(label = "dragHint")
    val hintProgress by hintTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hintProgress",
    )
    val tetherPhase by hintTransition.animateFloat(
        initialValue = 0f,
        targetValue = -80f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tetherPhase",
    )

    val subtitleText = when {
        batchProgress != null -> "Batch converting ${batchProgress.current} of ${batchProgress.total}…"
        isWorking -> "Working on your file locally..."
        isDragging && hoveredSlice != null && hoveredSlice!!.enabled -> "Release to run: ${hoveredSlice!!.label}"
        isDragging && hoveredSlice != null -> "${hoveredSlice!!.label} isn't available for this file"
        isDragging -> "Aim onto any slice of the Circle ↑"
        pickedFile != null && !hasDraggedOnce -> "Drag your file up onto any slice — or tap a slice"
        pickedFile != null && fileCount > 1 -> "${pickedFile.displayName} + ${fileCount - 1} more"
        pickedFile != null -> "${pickedFile.displayName} · ${pickedFile.formattedSize}"
        selectedSubfolder != null -> "${selectedSubfolder.label} · tap center ← to go back"
        else -> SliceCatalog.emptyHintFor(selectedMode)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootOriginInRoot = coords.boundsInRoot().topLeft
            },
    ) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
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
                                color = StudioText,
                            )
                        }
                        AnimatedContent(
                            targetState = subtitleText,
                            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(90)) },
                            label = "homeSubtitle",
                        ) { text ->
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isWorking || pickedFile != null || isDragging) LemonYellow else StudioTextMuted,
                                maxLines = 1,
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
                    centerLabel = if (isDragging && hoveredSlice != null) {
                        hoveredSlice!!.label
                    } else {
                        null
                    },
                    isInSubfolder = subfolder != null && pickedFile == null,
                    onCenterTap = onExitSubfolder,
                    showDragTargetPulse = pickedFile != null && !isWorking && (!hasDraggedOnce || isDragging),
                    isDraggingFile = isDragging,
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
                        .background(StudioGlass)
                        .border(1.dp, StudioBorder, RoundedCornerShape(18.dp))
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
                            color = StudioText,
                        )
                        Text(
                            text = "${((batchProgress.current.toFloat() / batchProgress.total.coerceAtLeast(1)) * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonYellow,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (batchProgress.current.toFloat() / batchProgress.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = LemonGreen,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    )
                    Text(
                        text = batchProgress.currentName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Animated magnetic chevron rail teaching drag-to-slice right after picking a file
            if (pickedFile != null && !isWorking) {
                DragGuideRail(
                    progress = hintProgress,
                    isDragging = isDragging,
                    hoveredLabel = hoveredSlice?.label,
                    hoveredEnabled = hoveredSlice?.enabled == true,
                    label = if (!hasDraggedOnce) "Drag up onto any slice" else "Drag up to run again",
                )

                // Draggable File Chip (keyed ONLY on pickedFile.uri so mid-drag layout updates never cancel!)
                DraggableFileChip(
                    file = pickedFile,
                    fileCount = fileCount,
                    isDragging = isDragging,
                    onClear = onClearFile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            chipBoundsInRoot = coords.boundsInRoot()
                        }
                        .pointerInput(pickedFile.uri) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    isDragging = true
                                    ghostActive = false
                                    val startPt = latestChipBounds.topLeft + startOffset
                                    fingerInRoot = startPt
                                    rawDragTilt = 0f
                                    hoveredSlice = sliceAtRootPoint(startPt, latestCircleBounds, latestSlices)
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                },
                                onDragEnd = {
                                    val target = hoveredSlice
                                    val releasePt = fingerInRoot
                                    val dockCenter = if (latestChipBounds.width > 0f) {
                                        latestChipBounds.center
                                    } else {
                                        releasePt
                                    }
                                    isDragging = false
                                    rawDragTilt = 0f
                                    hoveredSlice = null

                                    if (target != null && target.enabled) {
                                        hasDraggedOnce = true
                                        val cBounds = latestCircleBounds
                                        val absorbDest = if (cBounds.width > 0f) cBounds.center else releasePt
                                        ghostStart = releasePt
                                        ghostEnd = absorbDest
                                        ghostAbsorb = true
                                        ghostLabel = target.label
                                        ghostActive = true
                                        burstCenterInRoot = absorbDest
                                        LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                                        scope.launch {
                                            ghostProgress.snapTo(0f)
                                            burstProgress.snapTo(0f)
                                            launch {
                                                burstProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                                                burstCenterInRoot = null
                                            }
                                            ghostProgress.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                                            ghostActive = false
                                        }
                                        latestOnSliceTap(target)
                                    } else {
                                        if (target != null) {
                                            LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
                                        }
                                        ghostStart = releasePt
                                        ghostEnd = dockCenter
                                        ghostAbsorb = false
                                        ghostLabel = ""
                                        ghostActive = true
                                        scope.launch {
                                            ghostProgress.snapTo(0f)
                                            ghostProgress.animateTo(
                                                1f,
                                                tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                            )
                                            ghostActive = false
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val releasePt = fingerInRoot
                                    val dockCenter = if (latestChipBounds.width > 0f) latestChipBounds.center else releasePt
                                    isDragging = false
                                    rawDragTilt = 0f
                                    hoveredSlice = null
                                    ghostStart = releasePt
                                    ghostEnd = dockCenter
                                    ghostAbsorb = false
                                    ghostLabel = ""
                                    ghostActive = true
                                    scope.launch {
                                        ghostProgress.snapTo(0f)
                                        ghostProgress.animateTo(
                                            1f,
                                            tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                        )
                                        ghostActive = false
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val currentPt = latestChipBounds.topLeft + change.position
                                    fingerInRoot = currentPt
                                    rawDragTilt = (rawDragTilt * 0.55f + dragAmount.x * 0.42f).coerceIn(-11f, 11f)
                                    val next = sliceAtRootPoint(currentPt, latestCircleBounds, latestSlices)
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
                containerColor = if (isWorking || pickedFile != null) StudioGlassElevated else LemonYellow,
                contentColor = if (isWorking || pickedFile != null) StudioText else LemonInk,
                borderColor = if (isWorking || pickedFile != null) StudioBorder else Color(0x66FFFFFF),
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
                        color = StudioTextMuted,
                    )
                    recentEntries.take(2).forEach { entry ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(StudioGlass.copy(alpha = 0.88f))
                                .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button) { onRecentClick(entry) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = entry.outputName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = StudioText,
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

        // Elastic magnetic energy tether + target burst ring overlay
        val showTether = isDragging && chipBoundsInRoot.width > 0f
        val activeBurst = burstCenterInRoot
        if (showTether || activeBurst != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(45f),
            ) {
                if (showTether) {
                    val startLocal = Offset(chipBoundsInRoot.center.x, chipBoundsInRoot.top) - rootOriginInRoot
                    val fingerLocal = fingerInRoot - rootOriginInRoot
                    val liftPx = with(density) { 26.dp.toPx() }
                    val endLocal = Offset(fingerLocal.x, fingerLocal.y - liftPx)
                    val ctrlX = (startLocal.x + endLocal.x) * 0.5f + (endLocal.x - startLocal.x) * 0.14f
                    val ctrlY = minOf(startLocal.y, endLocal.y) + kotlin.math.abs(startLocal.y - endLocal.y) * 0.22f
                    val tetherPath = Path().apply {
                        moveTo(startLocal.x, startLocal.y)
                        quadraticTo(ctrlX, ctrlY, endLocal.x, endLocal.y)
                    }
                    val lockedValid = hoveredSlice?.enabled == true
                    val lockedInvalid = hoveredSlice != null && !hoveredSlice!!.enabled
                    val outerColor = when {
                        lockedValid -> LemonGreen.copy(alpha = 0.36f)
                        lockedInvalid -> Color(0xFFEF6C57).copy(alpha = 0.32f)
                        else -> LemonYellow.copy(alpha = 0.28f)
                    }
                    val coreColor = when {
                        lockedValid -> LemonGreen
                        lockedInvalid -> Color(0xFFEF6C57)
                        else -> LemonYellow
                    }
                    // Soft glow ribbon
                    drawPath(
                        path = tetherPath,
                        color = outerColor,
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round),
                    )
                    // Animated traveling energy dashes
                    drawPath(
                        path = tetherPath,
                        color = coreColor,
                        style = Stroke(
                            width = 3.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(18.dp.toPx(), 12.dp.toPx()),
                                phase = tetherPhase,
                            ),
                        ),
                    )
                    // Anchor ring on chip dock & live pointer dot under puck
                    drawCircle(color = coreColor, radius = 6.dp.toPx(), center = startLocal)
                    drawCircle(color = LemonYellow, radius = 3.dp.toPx(), center = startLocal)
                    drawCircle(color = coreColor, radius = 7.dp.toPx(), center = fingerLocal)
                    drawCircle(color = LemonYellow, radius = 3.5.dp.toPx(), center = fingerLocal)
                }

                // Expanding shockwave ring on valid slice drop
                if (activeBurst != null) {
                    val p = burstProgress.value
                    val centerLocal = activeBurst - rootOriginInRoot
                    val radius = (36.dp.toPx() + p * 175.dp.toPx())
                    drawCircle(
                        color = LemonGreen.copy(alpha = (1f - p).coerceIn(0f, 1f) * 0.9f),
                        radius = radius,
                        center = centerLocal,
                        style = Stroke(width = (10f * (1f - p)).coerceAtLeast(1.5f).dp.toPx()),
                    )
                    drawCircle(
                        color = LemonCream.copy(alpha = (1f - p).coerceIn(0f, 1f) * 0.7f),
                        radius = radius * 0.72f,
                        center = centerLocal,
                        style = Stroke(width = (4f * (1f - p)).coerceAtLeast(1f).dp.toPx()),
                    )
                }
            }
        }

        // Measured, velocity-tilted floating file puck (or release absorb / snap-back ghost)
        if ((isDragging || ghostActive) && pickedFile != null) {
            val ext = pickedFile.displayName.substringAfterLast('.', "").uppercase().take(4)
                .ifEmpty { pickedFile.category.label.uppercase().take(4) }
            val p = ghostProgress.value
            val currentRootPt = if (isDragging) {
                fingerInRoot
            } else {
                Offset(
                    x = ghostStart.x + (ghostEnd.x - ghostStart.x) * p,
                    y = ghostStart.y + (ghostEnd.y - ghostStart.y) * p,
                )
            }
            val liftAboveThumbPx = with(density) { if (isDragging) 34.dp.toPx() else (34f * (1f - p)).dp.toPx() }
            val activeLocked = (isDragging && hoveredSlice?.enabled == true) || (!isDragging && ghostAbsorb)
            val activeInvalid = isDragging && hoveredSlice != null && !hoveredSlice!!.enabled
            val activeScale = if (isDragging) {
                puckScale
            } else if (ghostAbsorb) {
                (1.14f - p * 0.88f).coerceAtLeast(0.2f)
            } else {
                (1.04f - p * 0.08f).coerceAtLeast(0.92f)
            }
            val activeAlpha = if (isDragging) 1f else (1f - p).coerceIn(0f, 1f)
            val labelText = when {
                isDragging && hoveredSlice?.enabled == true -> "Drop → ${hoveredSlice!!.label}"
                isDragging && hoveredSlice != null -> "Unavailable"
                !isDragging && ghostAbsorb && ghostLabel.isNotBlank() -> ghostLabel
                else -> pickedFile.displayName
            }

            Box(
                modifier = Modifier
                    .zIndex(50f)
                    .onSizeChanged { puckSize = it }
                    .offset {
                        val localPt = currentRootPt - rootOriginInRoot
                        val halfW = (puckSize.width / 2f).roundToInt()
                        val fullH = puckSize.height
                        IntOffset(
                            x = localPt.x.roundToInt() - halfW,
                            y = (localPt.y - fullH - liftAboveThumbPx).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        scaleX = activeScale
                        scaleY = activeScale
                        rotationZ = puckTilt
                        alpha = activeAlpha
                    }
                    .shadow(if (activeLocked) 18.dp else 12.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        when {
                            activeLocked -> LemonGreen
                            activeInvalid -> Color(0xFF9A3B2E)
                            else -> LemonInk
                        },
                    )
                    .border(
                        width = if (activeLocked) 3.dp else 2.dp,
                        color = if (activeLocked) LemonCream else LemonYellow,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (activeLocked) LemonInk else LemonYellow)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = if (activeLocked) "✓" else ext,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (activeLocked) LemonYellow else LemonInk,
                        )
                    }
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (activeLocked) LemonInk else LemonCream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DragGuideRail(
    progress: Float,
    isDragging: Boolean,
    hoveredLabel: String?,
    hoveredEnabled: Boolean,
    label: String,
) {
    val activeBg = when {
        isDragging && hoveredEnabled -> LemonGreen
        isDragging && hoveredLabel != null -> Color(0xFF9A3B2E)
        isDragging -> StudioGlassElevated
        else -> StudioGlass.copy(alpha = 0.82f)
    }
    val textColor = if (isDragging) {
        if (hoveredEnabled) LemonInk else StudioText
    } else {
        LemonYellow
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(activeBg)
                .border(1.dp, if (isDragging && hoveredEnabled) Color.White.copy(alpha = 0.4f) else StudioBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isDragging) {
                RisingChevrons(progress = progress, color = LemonYellow)
            }
            Text(
                text = when {
                    isDragging && hoveredEnabled && hoveredLabel != null -> "Release to run $hoveredLabel"
                    isDragging && hoveredLabel != null -> "$hoveredLabel unavailable"
                    isDragging -> "Slide onto a slice above"
                    else -> label
                },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 1,
            )
            if (!isDragging) {
                RisingChevrons(progress = progress, color = LemonYellow)
            }
        }
    }
}

@Composable
private fun RisingChevrons(
    progress: Float,
    color: Color,
) {
    Canvas(modifier = Modifier.size(width = 14.dp, height = 16.dp)) {
        val w = size.width
        val h = size.height
        val count = 3
        for (i in 0 until count) {
            val phase = (progress + i * (1f / count)) % 1f
            val y = h * (0.9f - phase * 0.78f)
            val alpha = (1f - kotlin.math.abs(phase - 0.5f) * 2f).coerceIn(0.15f, 1f)
            val path = Path().apply {
                moveTo(w * 0.12f, y + h * 0.16f)
                lineTo(w * 0.5f, y)
                lineTo(w * 0.88f, y + h * 0.16f)
            }
            drawPath(
                path = path,
                color = color.copy(alpha = alpha),
                style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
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
            .background(if (isDragging) StudioGlass.copy(alpha = 0.45f) else StudioGlass.copy(alpha = 0.94f))
            .border(
                width = 1.2.dp,
                color = if (isDragging) StudioBorder else Color.White.copy(alpha = 0.22f),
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
                .background(LemonYellow)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Text(
                text = ext,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = LemonInk,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = if (fileCount > 1) "${file.displayName} + ${fileCount - 1} more" else file.displayName,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = StudioText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${file.formattedSize} · Hold & drag to a slice",
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Tactile drag handle dots + clear button
        Text(
            text = "⋮⋮",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = StudioTextMuted,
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
                color = StudioTextMuted,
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
            .size(46.dp)
            .clip(CircleShape)
            .background(StudioGlass.copy(alpha = 0.9f))
            .border(1.dp, StudioBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Search tools" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val w = size.width
            val h = size.height
            val sw = w * 0.12f
            drawCircle(
                color = StudioText,
                radius = w * 0.30f,
                center = Offset(w * 0.42f, h * 0.42f),
                style = Stroke(width = sw),
            )
            drawLine(
                color = StudioText,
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
            .size(46.dp)
            .clip(CircleShape)
            .background(StudioGlass.copy(alpha = 0.9f))
            .border(1.dp, StudioBorder, CircleShape)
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
            drawPath(bell, color = StudioText, style = stroke)
            drawLine(
                color = StudioText,
                start = Offset(w * 0.50f, h * 0.08f),
                end = Offset(w * 0.50f, h * 0.16f),
                strokeWidth = w * 0.1f,
                cap = StrokeCap.Round,
            )
            drawArc(
                color = StudioText,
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
                    .border(1.5.dp, StudioGlass, CircleShape),
            )
        }
    }
}
