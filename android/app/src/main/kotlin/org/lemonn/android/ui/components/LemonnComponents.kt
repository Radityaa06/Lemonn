// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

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

    val slicePopFractions = slices.map { slice ->
        val highlighted = slice.enabled && (slice.id == selectedSliceId || slice.id == hoveredSliceId)
        val pop by animateFloatAsState(
            targetValue = if (highlighted) 1f else 0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            label = "slicePop_${slice.id}",
        )
        pop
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

            // Pulsing target ring around the Circle while inviting the user to drag a file in
            if (showDragTargetPulse) {
                drawCircle(
                    color = LemonGreen.copy(alpha = dropGlowAlpha),
                    radius = 176f * unit,
                    center = Offset(cx, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.5f * unit),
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
                val outerR = baseOuterR + (pop * 10f * unit)
                val outerRect = Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR)

                val path = Path().apply {
                    arcTo(outerRect, startDeg, sweepDeg, forceMoveTo = true)
                    arcTo(innerRect, endDeg, -sweepDeg, forceMoveTo = false)
                    close()
                }

                val isHighlighted = slice.enabled && (slice.id == selectedSliceId || slice.id == hoveredSliceId)
                val fillColor = when {
                    isHighlighted -> LemonGreen
                    slice.enabled -> LemonInk
                    else -> LemonInk.copy(alpha = 0.24f)
                }
                drawPath(path = path, color = fillColor)

                val rad = centerDeg * (PI / 180.0)
                val labelR = (122f + pop * 5f) * unit
                val tx = cx + (cos(rad) * labelR).toFloat()
                val ty = cy + (sin(rad) * labelR).toFloat() - (textPaint.ascent() + textPaint.descent()) / 2f

                textPaint.color = when {
                    isHighlighted -> LemonInk.toArgb()
                    slice.enabled -> LemonCream.toArgb()
                    else -> LemonInk.copy(alpha = 0.65f).toArgb()
                }
                drawContext.canvas.nativeCanvas.drawText(slice.label, tx, ty, textPaint)
            }

            // Center hub + back arrow / live hover label / animated working core
            drawCircle(color = LemonInk, radius = 58f * unit, center = Offset(cx, cy))
            when {
                centerLabel != null -> {
                    val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 15f * unit
                        typeface = labelTypeface
                        color = LemonYellow.toArgb()
                    }
                    val hy = cy - (hubPaint.ascent() + hubPaint.descent()) / 2f
                    drawContext.canvas.nativeCanvas.drawText(centerLabel, cx, hy, hubPaint)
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
                    drawCircle(color = LemonYellow, radius = 20f * unit * activeCoreScale, center = Offset(cx, cy))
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
    val innerR = 64f * unit
    val outerR = 186f * unit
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
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircleMode.entries.forEach { mode ->
            val modeLabel = when (mode) {
                CircleMode.CONVERT -> strings.convert
                CircleMode.TOOLS -> strings.tools
                CircleMode.ACTIONS -> strings.actions
            }
            val isSelected = mode == selectedMode
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) LemonInk else Color.Transparent,
                animationSpec = tween(180),
                label = "modeTabBg_${mode.name}",
            )
            val txtColor by animateColorAsState(
                targetValue = if (isSelected) LemonYellow else LemonInk,
                animationSpec = tween(180),
                label = "modeTabTxt_${mode.name}",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(bgColor)
                    .border(2.dp, LemonInk, RoundedCornerShape(24.dp))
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
                    style = MaterialTheme.typography.labelMedium,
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
            .clip(RoundedCornerShape(28.dp))
            .background(LemonInk)
            .padding(6.dp),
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
            val txtColor by animateColorAsState(
                targetValue = if (isActive) LemonYellow else LemonCream,
                animationSpec = tween(180),
                label = "navTxt_${tab.name}",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(22.dp))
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
                    style = MaterialTheme.typography.labelMedium,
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
    containerColor: Color = LemonInk,
    contentColor: Color = LemonCream,
    borderColor: Color = LemonInk,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "pillBtnScale",
    )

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
        border = BorderStroke(2.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.5f),
            disabledContentColor = contentColor.copy(alpha = 0.6f),
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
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
        .background(LemonCream)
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
            color = LemonInk,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = LemonInk,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
