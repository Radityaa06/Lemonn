// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow

enum class TourDestination { HOME, HISTORY, SETTINGS, GUIDE }

data class TourStep(
    val title: String,
    val description: String,
    val destination: TourDestination,
    val placeAtTop: Boolean = false,
)

object AppTourCatalog {
    val steps: List<TourStep> = listOf(
        TourStep(
            title = "Switch modes",
            description = "Use Convert, Tools, and Actions tabs at the top to switch between file conversion, editing utilities, and quick actions.",
            destination = TourDestination.HOME,
            placeAtTop = false,
        ),
        TourStep(
            title = "The Lemonn Circle",
            description = "Tap any slice on the 6-slice Circle to convert, clean, scan QR, read text (OCR), hash, or compress — all on your phone.",
            destination = TourDestination.HOME,
            placeAtTop = false,
        ),
        TourStep(
            title = "Pick files & cancel anytime",
            description = "Tap Choose a file to pick one or multiple files. While a conversion runs, this button becomes Cancel.",
            destination = TourDestination.HOME,
            placeAtTop = true,
        ),
        TourStep(
            title = "Notifications bell",
            description = "Tap the bell icon at the top right to view conversion and update alerts, or clear them all in one tap.",
            destination = TourDestination.HOME,
            placeAtTop = false,
        ),
        TourStep(
            title = "Conversion history",
            description = "Every completed file is listed here with size, date, and search. Tap an entry to share, open, or rename it.",
            destination = TourDestination.HISTORY,
            placeAtTop = false,
        ),
        TourStep(
            title = "Settings & updates",
            description = "Pick your save folder, manage notification settings, check updates, or copy diagnostics.",
            destination = TourDestination.SETTINGS,
            placeAtTop = false,
        ),
        TourStep(
            title = "Format & tool guide",
            description = "Not sure what PNG, WebP, EXIF, or SHA-256 means? Search plain-English notes right here anytime.",
            destination = TourDestination.GUIDE,
            placeAtTop = false,
        ),
    )
}

/**
 * Interactive floating coachmark card that guides first-time users across
 * Circle, History, Settings, and Format guide while keeping each real screen visible.
 */
@Composable
fun AppTourOverlay(
    stepIndex: Int,
    totalSteps: Int,
    step: TourStep,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = (stepIndex + 1).toFloat() / totalSteps.toFloat(),
        animationSpec = tween(260),
        label = "tourProgress",
    )
    val isFirst = stepIndex == 0
    val isLast = stepIndex == totalSteps - 1

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        AnimatedContent(
            targetState = stepIndex to step,
            modifier = Modifier
                .align(if (step.placeAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(bottom = if (step.placeAtTop) 0.dp else 72.dp, top = if (step.placeAtTop) 12.dp else 0.dp)
                .fillMaxWidth(),
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(220)) { if (step.placeAtTop) -it / 4 else it / 4 }) togetherWith
                    fadeOut(tween(120))
            },
            label = "tourCard",
        ) { (_, current) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(LemonInk)
                    .border(2.dp, LemonYellow, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Tour ${stepIndex + 1} of $totalSteps",
                        style = MaterialTheme.typography.labelMedium,
                        color = LemonYellow,
                    )
                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Skip",
                            style = MaterialTheme.typography.labelMedium,
                            color = LemonCream.copy(alpha = 0.85f),
                        )
                    }
                }

                // Animated progress bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(LemonCream.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(LemonGreen),
                    )
                }

                Text(
                    text = current.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonCream,
                )
                Text(
                    text = current.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonCream.copy(alpha = 0.92f),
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
                                color = LemonCream,
                            )
                        }
                    } else {
                        Box(modifier = Modifier.heightIn(min = 48.dp))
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
                            text = if (isLast) "Finish" else "Next",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}
