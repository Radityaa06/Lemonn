// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.ui.components.LemonnInfoCard
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonError
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun ResultScreen(
    result: ResultInfo,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onRename: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onCopyText: ((String) -> Unit)? = null,
    onConvertAnother: () -> Unit,
) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(result.outputName, result.checkPassed) { appeared = true }

    // Switch status/navigation bar icons to light on the dark #33312E Result background.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatusLight = controller?.isAppearanceLightStatusBars ?: true
        val prevNavLight = controller?.isAppearanceLightNavigationBars ?: true
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = prevStatusLight
            controller?.isAppearanceLightNavigationBars = prevNavLight
        }
    }

    val badgeScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.45f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "resultBadgeScale",
    )
    val strokeProgress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 480, delayMillis = 120, easing = FastOutSlowInEasing),
        label = "resultCheckDraw",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonInk)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(modifier = Modifier.height(52.dp))

        Box(
            modifier = Modifier
                .size(120.dp)
                .scale(badgeScale)
                .clip(CircleShape)
                .background(if (result.checkPassed) LemonGreen else LemonError)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(56.dp)) {
                val w = size.width
                val h = size.height
                if (result.checkPassed) {
                    val fullCheck = Path().apply {
                        moveTo(w * 0.17f, h * 0.50f)
                        lineTo(w * 0.38f, h * 0.71f)
                        lineTo(w * 0.83f, h * 0.25f)
                    }
                    val pm = PathMeasure()
                    pm.setPath(fullCheck, false)
                    val partial = Path()
                    pm.getSegment(0f, pm.length * strokeProgress, partial, true)
                    drawPath(
                        path = partial,
                        color = LemonInk,
                        style = Stroke(width = w * 0.125f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                } else {
                    val xPath = Path().apply {
                        moveTo(w * 0.25f, h * 0.25f)
                        lineTo(w * 0.75f, h * 0.75f)
                        moveTo(w * 0.75f, h * 0.25f)
                        lineTo(w * 0.25f, h * 0.75f)
                    }
                    drawPath(
                        path = xPath,
                        color = LemonCream,
                        style = Stroke(width = w * 0.125f, cap = StrokeCap.Round),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = appeared,
            enter = fadeIn(tween(260)) + slideInVertically { it / 3 },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (result.checkPassed) "${result.outputName} is ready" else "Couldn't finish",
                    style = MaterialTheme.typography.headlineLarge,
                    color = LemonCream,
                )

                if (result.errorMessage != null) {
                    LemonnInfoCard(label = "Details", value = result.errorMessage)
                } else if (result.textPayload != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(LemonCream)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = result.textPayloadLabel ?: "Result",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = LemonInk,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = result.textPayload,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LemonInk,
                            )
                        }
                    }
                } else {
                    LemonnInfoCard(label = "Size", value = result.formattedSize)
                    LemonnInfoCard(label = "Saved to", value = result.savedLocation)
                    LemonnInfoCard(label = "Output check", value = result.checkLabel)
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        AnimatedVisibility(
            visible = appeared,
            enter = fadeIn(tween(320, delayMillis = 80)) + slideInVertically { it / 2 },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (result.textPayload != null && onCopyText != null) {
                    LemonnPillButton(
                        text = "Copy result",
                        onClick = { onCopyText(result.textPayload) },
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                        borderColor = LemonInk,
                    )
                } else if (result.outputUri != null) {
                    LemonnPillButton(
                        text = "Share file",
                        onClick = onShare,
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                        borderColor = LemonInk,
                    )
                    LemonnPillButton(
                        text = "Open file",
                        onClick = onOpen,
                        containerColor = LemonCream,
                        contentColor = LemonInk,
                        borderColor = LemonInk,
                    )
                    if (onRename != null) {
                        LemonnPillButton(
                            text = "Rename file",
                            onClick = onRename,
                            containerColor = LemonCream,
                            contentColor = LemonInk,
                            borderColor = LemonInk,
                        )
                    }
                }
                if (onRepeat != null) {
                    LemonnPillButton(
                        text = "Repeat this conversion",
                        onClick = onRepeat,
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                        borderColor = LemonInk,
                    )
                }
                LemonnPillButton(
                    text = "Convert another",
                    onClick = onConvertAnother,
                    containerColor = LemonCream,
                    contentColor = LemonInk,
                    borderColor = LemonInk,
                )
            }
        }
    }
}
