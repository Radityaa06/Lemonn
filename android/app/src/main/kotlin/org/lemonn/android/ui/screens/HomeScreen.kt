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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.ads.LemonnBannerAd
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.SliceSpec
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.LemonnCircleCanvas
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.ModeTabRow
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun HomeScreen(
    selectedMode: CircleMode,
    pickedFile: PickedFileInfo?,
    fileCount: Int,
    selectedSliceId: String?,
    isWorking: Boolean,
    hasActiveNotifications: Boolean = false,
    onSelectMode: (CircleMode) -> Unit,
    onSliceTap: (SliceSpec) -> Unit,
    onChooseFile: () -> Unit,
    onCancelWork: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onTourAnchor: (TourTarget, Rect) -> Unit = { _, _ -> },
    onSelectTab: (BottomTab) -> Unit,
) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val subtitleText = when {
        isWorking -> "Working on your file locally..."
        pickedFile != null && fileCount > 1 -> "${pickedFile.displayName} + ${fileCount - 1} more"
        pickedFile != null -> "${pickedFile.displayName} · ${pickedFile.formattedSize}"
        SliceCatalog.slicesFor(selectedMode, pickedFile).any { it.enabled } -> SliceCatalog.emptyHintFor(selectedMode)
        else -> SliceCatalog.emptyHintFor(selectedMode)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "homeSubtitle",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isWorking || pickedFile != null) LemonInk else LemonInkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                NotificationBellButton(
                    hasBadge = hasActiveNotifications,
                    modifier = Modifier.tourAnchor(TourTarget.BELL, onTourAnchor),
                    onClick = onNotificationsClick,
                )
            }
        }

        ModeTabRow(
            selectedMode = selectedMode,
            onSelectMode = onSelectMode,
            modifier = Modifier.tourAnchor(TourTarget.MODE_TABS, onTourAnchor),
        )

        AnimatedContent(
            targetState = selectedMode to pickedFile?.category,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                )) togetherWith (fadeOut(tween(120)) + scaleOut(targetScale = 0.94f))
            },
            label = "circleModeSwap",
        ) { (mode, _) ->
            val slices = SliceCatalog.slicesFor(mode, pickedFile)
            LemonnCircleCanvas(
                slices = slices,
                selectedSliceId = selectedSliceId,
                onSliceTap = onSliceTap,
                isWorking = isWorking,
                modifier = Modifier
                    .fillMaxWidth()
                    .tourAnchor(TourTarget.CIRCLE, onTourAnchor),
            )
        }

        LemonnPillButton(
            text = when {
                isWorking -> "Cancel"
                pickedFile != null -> "Choose another file"
                else -> "Choose a file"
            },
            onClick = { if (isWorking) onCancelWork() else onChooseFile() },
            enabled = true,
            containerColor = if (isWorking) LemonCream else LemonInk,
            contentColor = if (isWorking) LemonInk else LemonCream,
            borderColor = LemonInk,
            modifier = Modifier.tourAnchor(TourTarget.CHOOSE_FILE, onTourAnchor),
        )

        Spacer(modifier = Modifier.weight(1f))

        LemonnBannerAd(modifier = Modifier.fillMaxWidth())

        BottomPillNav(
            activeTab = BottomTab.CIRCLE,
            onSelectTab = onSelectTab,
        )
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

        // Glossy specular highlight
        drawOval(
            color = Color.White.copy(alpha = 0.72f),
            topLeft = Offset(cx - r * 0.55f, cy - r * 0.50f),
            size = Size(r * 0.52f, r * 0.24f),
        )

        // Stem + vibrant green leaf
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
            // Small top finial & bottom clapper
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
                size = androidx.compose.ui.geometry.Size(w * 0.20f, h * 0.18f),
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
