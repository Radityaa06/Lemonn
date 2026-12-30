// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import org.lemonn.android.R
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.SliceSpec
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.LocalLemonnStrings
import org.lemonn.android.ui.theme.StudioAuraAmber
import org.lemonn.android.ui.theme.StudioAuraGold
import org.lemonn.android.ui.theme.StudioAuraGreen
import org.lemonn.android.ui.theme.StudioBgBottom
import org.lemonn.android.ui.theme.StudioBgMid
import org.lemonn.android.ui.theme.StudioBgTop
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioSliceBottom
import org.lemonn.android.ui.theme.StudioSliceEdge
import org.lemonn.android.ui.theme.StudioSliceMid
import org.lemonn.android.ui.theme.StudioSliceTop
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Atmospheric Obsidian Citrus CGI backdrop with smoked OLED graphite gradient
 * and soft amber/emerald radial studio lighting. Pure Canvas — zero extra deps.
 */
@Composable
fun LemonnStudioBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(StudioBgTop, StudioBgMid, StudioBgBottom),
            ),
        )
        // Top-left warm amber aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(StudioAuraAmber, Color.Transparent),
                center = Offset(size.width * 0.14f, size.height * 0.08f),
                radius = size.width * 0.72f,
            ),
            center = Offset(size.width * 0.14f, size.height * 0.08f),
            radius = size.width * 0.72f,
        )
        // Mid-right fresh emerald aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(StudioAuraGreen, Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.42f),
                radius = size.width * 0.68f,
            ),
            center = Offset(size.width * 0.92f, size.height * 0.42f),
            radius = size.width * 0.68f,
        )
        // Bottom subtle gold aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(StudioAuraGold, Color.Transparent),
                center = Offset(size.width * 0.25f, size.height * 0.92f),
                radius = size.width * 0.62f,
            ),
            center = Offset(size.width * 0.25f, size.height * 0.92f),
            radius = size.width * 0.62f,
        )
    }
}

/**
 * Six-slice Canvas radial Circle with smooth spring pop-out selection,
 * animated color transitions, and an optional subtle pulse while working.
 */
@Composable
fun LemonnCircleCanvas(
    slices: List<SliceSpec>,
    selectedSliceId: String?,
    onSliceTap: (SliceSpec) -> Unit,
    modifier: Modifier = Modifier,
    isWorking: Boolean = false,
    hoveredSliceId: String? = null,
    centerLabel: String? = null,
    isInSubfolder: Boolean = false,
    onCenterTap: (() -> Unit)? = null,
    showDragTargetPulse: Boolean = false,
    isDraggingFile: Boolean = false,
) {
    require(slices.size == 6) { "LemonnCircleCanvas expects exactly 6 slices" }
    val context = LocalContext.current
    val labelTypeface = remember(context) {
        val base = ResourcesCompat.getFont(context, R.font.bricolage_grotesque) ?: Typeface.DEFAULT
        Typeface.create(base, Typeface.BOLD)
    }

    val pulseTransition = rememberInfiniteTransition(label = "circlePulse")
    val coreScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "coreScale",
    )
    val dropGlowAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dropGlowAlpha",
    )
    val orbitAngle by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbitAngle",
    )

    val slicePopFractions = slices.map { slice ->
        val highlighted = slice.enabled && (slice.id == selectedSliceId || slice.id == hoveredSliceId)
        val pop by animateFloatAsState(
            targetValue = if (highlighted) 1f else 0f,
            animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
            label = "slicePop_${slice.id}",
        )
        pop
    }

    val hoveredSliceObj = remember(slices, hoveredSliceId) {
        slices.firstOrNull { it.id == hoveredSliceId }
    }

    val desc = remember(slices, selectedSliceId) {
        val labels = slices.joinToString(", ") { if (it.enabled) it.label else "empty" }
        "Lemonn Circle with 6 slices: $labels"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics {
                contentDescription = desc
                role = Role.Image
            }
            .pointerInput(slices, isInSubfolder, onCenterTap) {
                detectTapGestures { offset ->
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val unit = minOf(size.width, size.height) / 360f
                    val innerR = 72f * unit
                    val outerR = 178f * unit
                    val dx = offset.x - cx
                    val dy = offset.y - cy
                    val dist = hypot(dx, dy)
                    if (dist < innerR) {
                        if (isInSubfolder && onCenterTap != null) {
                            LemonnSound.play(SoundCue.TAB_SWITCH, HapticCue.TAB_SNAP)
                            onCenterTap()
                        }
                        return@detectTapGestures
                    }
                    if (dist > outerR) return@detectTapGestures

                    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0
                    if (deg < 0) deg += 360.0
                    val adjusted = (deg + 30.0) % 360.0
                    val idx = (adjusted / 60.0).toInt().coerceIn(0, 5)
                    val tapped = slices[idx]
                    if (tapped.enabled) {
                        LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.SLICE_POP)
                    } else {
                        // Clear audio + haptic alert when a slice isn't available for the selected file
                        LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
                    }
                    onSliceTap(tapped)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = minOf(size.width, size.height) / 360f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseOuterR = 170f * unit
            val innerR = 72f * unit
            val gapDeg = 2.8f
            val sweepDeg = 60f - gapDeg

            // Ambient halo bloom underneath the 3D machined dial
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (hoveredSliceObj?.enabled == true) {
                            LemonGreen.copy(alpha = 0.34f)
                        } else {
                            LemonYellow.copy(alpha = if (isDraggingFile) 0.22f else 0.13f)
                        },
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy + 4f * unit),
                    radius = 192f * unit,
                ),
                center = Offset(cx, cy + 4f * unit),
                radius = 192f * unit,
            )

            // Orbiting magnetic reticle ring while inviting/dragging a file
            if (isDraggingFile) {
                val reticleRadius = 179f * unit
                val reticleColor = if (hoveredSliceObj?.enabled == true) {
                    LemonGreen.copy(alpha = 0.95f)
                } else {
                    LemonYellow.copy(alpha = 0.72f)
                }
                drawArc(
                    color = reticleColor,
                    startAngle = orbitAngle,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(cx - reticleRadius, cy - reticleRadius),
                    size = androidx.compose.ui.geometry.Size(reticleRadius * 2f, reticleRadius * 2f),
                    style = Stroke(
                        width = 3.2f * unit,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f * unit, 12f * unit)),
                    ),
                )
            } else if (showDragTargetPulse) {
                drawCircle(
                    color = LemonGreen.copy(alpha = dropGlowAlpha * 0.65f),
                    radius = (173f + dropGlowAlpha * 5f) * unit,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.2f * unit),
                )
            }

            // 3D extruded underside thickness pass for tactile hardware depth
            val extrudeY = 8f * unit
            slices.forEachIndexed { idx, slice ->
                val centerDeg = -90f + idx * 60f
                val startDeg = centerDeg - sweepDeg / 2f
                val endDeg = centerDeg + sweepDeg / 2f
                val pop = slicePopFractions[idx]
                val outerR = baseOuterR + (pop * (if (isDraggingFile) 12f else 9f) * unit)
                val edgeInner = Rect(cx - innerR, cy + extrudeY - innerR, cx + innerR, cy + extrudeY + innerR)
                val edgeOuter = Rect(cx - outerR, cy + extrudeY - outerR, cx + outerR, cy + extrudeY + outerR)
                val edgePath = Path().apply {
                    arcTo(edgeOuter, startDeg, sweepDeg, forceMoveTo = true)
                    arcTo(edgeInner, endDeg, -sweepDeg, forceMoveTo = false)
                    close()
                }
                val isHighlighted = slice.enabled && (slice.id == selectedSliceId || slice.id == hoveredSliceId)
                drawPath(
                    path = edgePath,
                    color = when {
                        isHighlighted -> Color(0xFF14532D)
                        slice.enabled -> StudioSliceEdge
                        else -> Color(0x66090A0C)
                    },
                )
            }

            val innerRect = Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 17f * unit
                typeface = labelTypeface
            }

            slices.forEachIndexed { idx, slice ->
                val centerDeg = -90f + idx * 60f
                val startDeg = centerDeg - sweepDeg / 2f
                val endDeg = centerDeg + sweepDeg / 2f
                val pop = slicePopFractions[idx]
                val liftY = -pop * 3.5f * unit
                val outerR = baseOuterR + (pop * (if (isDraggingFile) 12f else 9f) * unit)
                val outerRect = Rect(cx - outerR, cy + liftY - outerR, cx + outerR, cy + liftY + outerR)
                val faceInnerRect = Rect(cx - innerR, cy + liftY - innerR, cx + innerR, cy + liftY + innerR)

                val path = Path().apply {
                    arcTo(outerRect, startDeg, sweepDeg, forceMoveTo = true)
                    arcTo(faceInnerRect, endDeg, -sweepDeg, forceMoveTo = false)
                    close()
                }

                val isHoveredInvalid = isDraggingFile && slice.id == hoveredSliceId && !slice.enabled
                val isHighlighted = slice.enabled && (slice.id == selectedSliceId || slice.id == hoveredSliceId)
                val sliceBrush = when {
                    isHighlighted -> Brush.linearGradient(
                        colors = listOf(Color(0xFF4ADE80), LemonGreen, Color(0xFF15803D)),
                        start = Offset(cx - outerR, cy - outerR),
                        end = Offset(cx + outerR, cy + outerR),
                    )
                    isHoveredInvalid -> Brush.linearGradient(
                        colors = listOf(Color(0xFFBF4E40), Color(0xFF7D2E25)),
                        start = Offset(cx - outerR, cy - outerR),
                        end = Offset(cx + outerR, cy + outerR),
                    )
                    slice.enabled -> Brush.linearGradient(
                        colors = listOf(StudioSliceTop, StudioSliceMid, StudioSliceBottom),
                        start = Offset(cx - outerR, cy - outerR),
                        end = Offset(cx + outerR, cy + outerR),
                    )
                    else -> Brush.linearGradient(
                        colors = listOf(Color(0x38393C44), Color(0x281B1D22)),
                        start = Offset(cx - outerR, cy - outerR),
                        end = Offset(cx + outerR, cy + outerR),
                    )
                }
                drawPath(path = path, brush = sliceBrush)
                drawPath(
                    path = path,
                    color = when {
                        isHighlighted -> Color.White.copy(alpha = 0.72f)
                        slice.enabled -> Color.White.copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.06f)
                    },
                    style = Stroke(width = (if (isHighlighted) 2.2f else 1.1f) * unit),
                )

                val rad = centerDeg * (PI / 180.0)
                val labelR = (122f + pop * 5f) * unit
                val tx = cx + (cos(rad) * labelR).toFloat()
                val ty = cy + liftY + (sin(rad) * labelR).toFloat() - (textPaint.ascent() + textPaint.descent()) / 2f

                textPaint.color = when {
                    isHighlighted -> Color(0xFF071A0E).toArgb()
                    isHoveredInvalid -> StudioText.toArgb()
                    slice.enabled -> StudioText.toArgb()
                    else -> StudioTextMuted.copy(alpha = 0.55f).toArgb()
                }
                drawContext.canvas.nativeCanvas.drawText(slice.label, tx, ty, textPaint)
            }

            // 3D Center hub + glowing lock ring / auto-fitted drop label / luminous Lemon Core
            drawCircle(color = StudioSliceEdge, radius = 58f * unit, center = Offset(cx, cy + 4f * unit))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF434752), Color(0xFF1E2026), Color(0xFF111216)),
                    center = Offset(cx - 14f * unit, cy - 16f * unit),
                    radius = 74f * unit,
                ),
                radius = 58f * unit,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = when {
                    isDraggingFile && hoveredSliceObj?.enabled == true -> LemonGreen
                    isDraggingFile && hoveredSliceObj != null -> Color(0xFFEF6C57)
                    else -> Color.White.copy(alpha = 0.2f)
                },
                radius = 57f * unit,
                center = Offset(cx, cy),
                style = Stroke(width = (if (isDraggingFile && hoveredSliceObj != null) 3.4f else 1.4f) * unit),
            )
            when {
                centerLabel != null -> {
                    val maxHubWidth = 90f * unit
                    val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 10f * unit
                        typeface = labelTypeface
                        color = StudioText.copy(alpha = 0.72f).toArgb()
                    }
                    val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 16f * unit
                        typeface = labelTypeface
                        color = (if (hoveredSliceObj?.enabled == false) Color(0xFFFFB4A6) else LemonYellow).toArgb()
                    }
                    while (hubPaint.textSize > 10.5f * unit && hubPaint.measureText(centerLabel) > maxHubWidth) {
                        hubPaint.textSize -= 1f * unit
                    }
                    val topTag = if (hoveredSliceObj?.enabled == false) "SKIP" else "DROP ON"
                    drawContext.canvas.nativeCanvas.drawText(topTag, cx, cy - 8f * unit, tagPaint)
                    drawContext.canvas.nativeCanvas.drawText(centerLabel, cx, cy + 12f * unit, hubPaint)
                }
                isInSubfolder -> {
                    val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 20f * unit
                        typeface = labelTypeface
                        color = LemonYellow.toArgb()
                    }
                    val hy = cy - (hubPaint.ascent() + hubPaint.descent()) / 2f
                    drawContext.canvas.nativeCanvas.drawText("←", cx, hy, hubPaint)
                }
                else -> {
                    val activeCoreScale = if (isWorking) coreScale else 1f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFEF9C3), LemonYellow, Color(0xFFCA8A04)),
                            center = Offset(cx - 5f * unit, cy - 6f * unit),
                            radius = 24f * unit * activeCoreScale,
                        ),
                        radius = 20f * unit * activeCoreScale,
                        center = Offset(cx, cy),
                    )
                }
            }
        }
    }
}

/** Hit-tests a root-screen point against the 6-slice Circle, returning the slice underneath or null. */
fun sliceAtRootPoint(
    pointInRoot: Offset,
    circleBoundsInRoot: Rect,
    slices: List<SliceSpec>,
): SliceSpec? {
    if (slices.size != 6 || circleBoundsInRoot.width <= 0f) return null
    val cx = circleBoundsInRoot.center.x
    val cy = circleBoundsInRoot.center.y
    val unit = minOf(circleBoundsInRoot.width, circleBoundsInRoot.height) / 360f
    // Generous magnetic capture band so fast flicks never miss a slice
    val innerR = 46f * unit
    val outerR = 206f * unit
    val dx = pointInRoot.x - cx
    val dy = pointInRoot.y - cy
    val dist = hypot(dx, dy)
    if (dist < innerR || dist > outerR) return null
    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0
    if (deg < 0) deg += 360.0
    val adjusted = (deg + 30.0) % 360.0
    val idx = (adjusted / 60.0).toInt().coerceIn(0, 5)
    return slices[idx]
}

@Composable
fun ModeTabRow(
    selectedMode: CircleMode,
    onSelectMode: (CircleMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalLemonnStrings.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(StudioGlass.copy(alpha = 0.85f))
            .border(1.dp, StudioBorder, RoundedCornerShape(28.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CircleMode.entries.forEach { mode ->
            val modeLabel = when (mode) {
                CircleMode.CONVERT -> strings.convert
                CircleMode.TOOLS -> strings.tools
                CircleMode.ACTIONS -> strings.actions
            }
            val isSelected = mode == selectedMode
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) LemonYellow else Color.Transparent,
                animationSpec = tween(180),
                label = "modeTabBg_${mode.name}",
            )
            val txtColor by animateColorAsState(
                targetValue = if (isSelected) LemonInk else StudioTextMuted,
                animationSpec = tween(180),
                label = "modeTabTxt_${mode.name}",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(bgColor)
                    .clickable(role = Role.Tab) {
                        if (!isSelected) {
                            LemonnSound.play(SoundCue.TAB_SWITCH, HapticCue.TAB_SNAP)
                        }
                        onSelectMode(mode)
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    ),
                    color = txtColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun BottomPillNav(
    activeTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalLemonnStrings.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(StudioGlass.copy(alpha = 0.92f))
            .border(1.dp, StudioBorder, RoundedCornerShape(28.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomTab.entries.forEach { tab ->
            val tabLabel = when (tab) {
                BottomTab.CIRCLE -> strings.circle
                BottomTab.HISTORY -> strings.history
                BottomTab.SETTINGS -> strings.settings
            }
            val isActive = tab == activeTab
            val bgColor by animateColorAsState(
                targetValue = if (isActive) LemonYellow else Color.Transparent,
                animationSpec = tween(180),
                label = "navBg_${tab.name}",
            )
            val txtColor by animateColorAsState(
                targetValue = if (isActive) LemonInk else StudioTextMuted,
                animationSpec = tween(180),
                label = "navTxt_${tab.name}",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(bgColor)
                    .clickable(role = Role.Tab) {
                        if (!isActive) {
                            LemonnSound.play(SoundCue.TAB_SWITCH, HapticCue.TAB_SNAP)
                        }
                        onSelectTab(tab)
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tabLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                    ),
                    color = txtColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun LemonnPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LemonYellow,
    contentColor: Color = LemonInk,
    borderColor: Color = Color.White.copy(alpha = 0.22f),
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "pillBtnScale",
    )
    // Auto-adapt legacy dark-on-yellow call sites to crisp Obsidian Citrus look
    val resolvedContainer = when (containerColor) {
        LemonInk -> LemonYellow
        LemonCream -> StudioGlassElevated
        else -> containerColor
    }
    val resolvedContent = when {
        containerColor == LemonInk && contentColor == LemonCream -> LemonInk
        containerColor == LemonInk && contentColor == LemonYellow -> LemonInk
        containerColor == LemonCream && contentColor == LemonInk -> StudioText
        else -> contentColor
    }
    val resolvedBorder = when {
        resolvedContainer == LemonYellow -> Color(0x55FFFFFF)
        borderColor == LemonInk -> StudioBorder
        else -> borderColor
    }

    OutlinedButton(
        onClick = {
            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .scale(scale),
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.2.dp, if (enabled) resolvedBorder else resolvedBorder.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = resolvedContainer,
            contentColor = resolvedContent,
            disabledContainerColor = resolvedContainer.copy(alpha = 0.45f),
            disabledContentColor = resolvedContent.copy(alpha = 0.55f),
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LemonnInfoCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "infoCardScale",
    )
    val baseMod = modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .scale(scale)
        .clip(RoundedCornerShape(16.dp))
        .background(StudioGlass.copy(alpha = 0.9f))
        .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
    val finalMod = if (onClick != null) {
        baseMod.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    } else {
        baseMod
    }

    Row(
        modifier = finalMod.padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = StudioTextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = StudioText,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
