// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow

enum class TourDestination { HOME, HISTORY, SETTINGS, GUIDE }

enum class TourTarget {
    MODE_TABS,
    CIRCLE,
    CHOOSE_FILE,
    BELL,
    HISTORY_AREA,
    SETTINGS_AREA,
}

data class TourStep(
    val title: String,
    val description: String,
    val destination: TourDestination,
    val target: TourTarget,
    val cornerRadiusDp: Float = 24f,
    val placeAtTop: Boolean = false,
)

object AppTourCatalog {
    val steps: List<TourStep> = listOf(
        TourStep(
            title = "Convert vs Tools",
            description = "Convert changes file formats. Tools edits, trims, cleans, scans, removes backgrounds, and manages PDF pages. Actions hashes & shares.",
            destination = TourDestination.HOME,
            target = TourTarget.MODE_TABS,
            cornerRadiusDp = 28f,
            placeAtTop = false,
        ),
        TourStep(
            title = "Folders & drag-to-slice",
            description = "Tap any category (Images, PDF, Video, Audio, Docs, ZIP) to open all 6 options. After picking a file, drag its chip straight onto any slice.",
            destination = TourDestination.HOME,
            target = TourTarget.CIRCLE,
            cornerRadiusDp = 200f,
            placeAtTop = false,
        ),
        TourStep(
            title = "Batch & Cancel",
            description = "Pick one or multiple files to batch-convert with a single progress bar. While working, this button turns into Cancel.",
            destination = TourDestination.HOME,
            target = TourTarget.CHOOSE_FILE,
            cornerRadiusDp = 30f,
            placeAtTop = true,
        ),
        TourStep(
            title = "Alerts, Search & Recent",
            description = "Tap Search to jump straight to any tool (OCR, Vault, ID Card PDF, Audio Studio), check Recent files below, or tap the bell for alerts.",
            destination = TourDestination.HOME,
            target = TourTarget.BELL,
            cornerRadiusDp = 40f,
            placeAtTop = false,
        ),
        TourStep(
            title = "History: Share, Select & Repeat",
            description = "Use Share or Delete beside any item, tap Select for multi-share or multi-delete, or open an entry to repeat its conversion.",
            destination = TourDestination.HISTORY,
            target = TourTarget.HISTORY_AREA,
            cornerRadiusDp = 20f,
            placeAtTop = false,
        ),
        TourStep(
            title = "Settings, presets & guide",
            description = "Choose your save folder, manage Share-menu presets, toggle sound/haptics, open the Format guide, or check GitHub updates.",
            destination = TourDestination.SETTINGS,
            target = TourTarget.SETTINGS_AREA,
            cornerRadiusDp = 20f,
            placeAtTop = true,
        ),
    )
}

/** Records the exact screen coordinates of a UI element so the tour spotlight wraps it precisely. */
fun Modifier.tourAnchor(
    target: TourTarget,
    onBoundsChanged: (TourTarget, Rect) -> Unit,
): Modifier = this.onGloballyPositioned { coords ->
    val rect = coords.boundsInRoot()
    if (rect.width > 0f && rect.height > 0f) {
        onBoundsChanged(target, rect)
    }
}

/**
 * Real spotlight coachmark tour with a pulsing yellow ring cut directly over
 * each live screen element, step dots, and smooth transitions.
 */
@Composable
fun AppTourOverlay(
    stepIndex: Int,
    totalSteps: Int,
    step: TourStep,
    targetBounds: Rect?,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val isFirst = stepIndex == 0
    val isLast = stepIndex == totalSteps - 1

    val pulse = rememberInfiniteTransition(label = "tourPulse")
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ringAlpha",
    )
    val ringExpand by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ringExpand",
    )

    val fallbackRect = Rect(0f, 0f, 0f, 0f)
    val animatedRect by animateRectAsState(
        targetValue = targetBounds ?: fallbackRect,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "spotlightRect",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Offscreen dimmed scrim with real rounded spotlight cutout + glowing pulsing ring
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            drawRect(color = LemonInk.copy(alpha = 0.66f))
            if (targetBounds != null && animatedRect.width > 4f && animatedRect.height > 4f) {
                val pad = 8.dp.toPx()
                val left = (animatedRect.left - pad).coerceAtLeast(6f)
                val top = (animatedRect.top - pad).coerceAtLeast(6f)
                val right = (animatedRect.right + pad).coerceAtMost(size.width - 6f)
                val bottom = (animatedRect.bottom + pad).coerceAtMost(size.height - 6f)
                val corner = (step.cornerRadiusDp.dp.toPx())
                    .coerceAtMost(minOf(right - left, bottom - top) / 2f)

                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    cornerRadius = CornerRadius(corner, corner),
                    blendMode = BlendMode.Clear,
                )

                // Outer pulsing halo ring
                val halo = ringExpand.dp.toPx()
                drawRoundRect(
                    color = LemonYellow.copy(alpha = ringAlpha * 0.42f),
                    topLeft = Offset(left - halo, top - halo),
                    size = Size((right - left) + halo * 2f, (bottom - top) + halo * 2f),
                    cornerRadius = CornerRadius(corner + halo, corner + halo),
                    style = Stroke(width = 3.dp.toPx()),
                )

                // Crisp inner accent border
                drawRoundRect(
                    color = LemonYellow.copy(alpha = ringAlpha),
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Tactile editorial floating card positioned opposite the spotlight
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            AnimatedContent(
                targetState = stepIndex to step,
                modifier = Modifier
                    .align(if (step.placeAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(
                        bottom = if (step.placeAtTop) 0.dp else 74.dp,
                        top = if (step.placeAtTop) 10.dp else 0.dp,
                    )
                    .fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(220)) { if (step.placeAtTop) -it / 5 else it / 5 }) togetherWith
                        fadeOut(tween(110))
                },
                label = "tourCard",
            ) { (idx, current) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlassElevated)
                        .border(1.5.dp, org.lemonn.android.ui.theme.StudioBorderGold, RoundedCornerShape(22.dp))
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(totalSteps) { dot ->
                                val active = dot == idx
                                val done = dot < idx
                                Box(
                                    modifier = Modifier
                                        .height(7.dp)
                                        .width(if (active) 20.dp else 7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> LemonYellow
                                                done -> LemonGreen
                                                else -> Color.White.copy(alpha = 0.22f)
                                            },
                                        ),
                                )
                            }
                        }

                        TextButton(
                            onClick = onSkip,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelMedium,
                                color = org.lemonn.android.ui.theme.StudioTextMuted,
                            )
                        }
                    }

                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = org.lemonn.android.ui.theme.StudioText,
                    )
                    Text(
                        text = current.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = org.lemonn.android.ui.theme.StudioTextMuted,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isFirst) {
                            TextButton(
                                onClick = onBack,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "Back",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = org.lemonn.android.ui.theme.StudioText,
                                )
                            }
                        } else {
                            Text(
                                text = "${idx + 1} / $totalSteps",
                                style = MaterialTheme.typography.labelMedium,
                                color = org.lemonn.android.ui.theme.StudioTextMuted,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }

                        Button(
                            onClick = onNext,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LemonYellow,
                                contentColor = LemonInk,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = if (isLast) "Start using Lemonn" else "Next →",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}
