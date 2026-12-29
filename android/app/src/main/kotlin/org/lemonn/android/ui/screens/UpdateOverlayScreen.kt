// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.app.Activity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.update.UpdateState
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen CGI Lemon updater overlay.
 * Shown ONLY while a GitHub Releases APK is actively downloading, ready to install,
 * or handing off to Android's package installer.
 */
@Composable
fun UpdateOverlayScreen(
    state: UpdateState,
    onInstallNow: (File) -> Unit,
    onDismissToBackground: () -> Unit,
) {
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

    val infinite = rememberInfiniteTransition(label = "cgiUpdate")
    val orbitAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "orbitAngle",
    )
    val lemonBob by infinite.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "lemonBob",
    )
    val lemonTilt by infinite.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "lemonTilt",
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )

    val rawProgress = when (state) {
        is UpdateState.Downloading -> (state.progressPercent.coerceIn(0, 100) / 100f)
        is UpdateState.ReadyToInstall -> 1f
        is UpdateState.Installing -> 1f
        else -> 0f
    }
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "smoothUpdateProgress",
    )

    val versionTag = when (state) {
        is UpdateState.Downloading -> state.version
        is UpdateState.ReadyToInstall -> state.version
        is UpdateState.Installing -> state.version
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF3E3818), Color(0xFF1F1D18), Color(0xFF12110E)),
                    radius = 1200f,
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 28.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LemonYellow.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "GITHUB APK UPDATE",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        fontSize = 11.sp,
                    ),
                    color = LemonYellow,
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // CGI 3D-shaded rotating Lemon + glowing energy ring + floating citrus droplets
            Box(
                modifier = Modifier.size(270.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val outerR = size.minDimension * 0.44f

                    // Outer ambient radial glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                (if (state is UpdateState.ReadyToInstall) LemonGreen else LemonYellow).copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = outerR * 1.25f * pulse,
                        ),
                        radius = outerR * 1.25f * pulse,
                        center = Offset(cx, cy),
                    )

                    // Orbiting energy sparkles / juice droplets
                    for (i in 0 until 8) {
                        val aRad = ((orbitAngle + i * 45f) * PI / 180.0).toFloat()
                        val dist = outerR * (1.06f + if (i % 2 == 0) 0.08f else -0.02f)
                        val px = cx + cos(aRad) * dist
                        val py = cy + sin(aRad) * dist
                        val dotColor = when {
                            i % 3 == 0 -> LemonGreen
                            i % 2 == 0 -> Color(0xFFFFF6A8)
                            else -> LemonYellow
                        }
                        drawCircle(
                            color = dotColor.copy(alpha = 0.78f),
                            radius = if (i % 2 == 0) 6.5f else 4f,
                            center = Offset(px, py),
                        )
                    }

                    // Background track ring
                    drawArc(
                        color = LemonCream.copy(alpha = 0.14f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(cx - outerR, cy - outerR),
                        size = Size(outerR * 2f, outerR * 2f),
                        style = Stroke(width = 16f, cap = StrokeCap.Round),
                    )

                    // Live download / ready progress arc
                    val arcColor = if (state is UpdateState.ReadyToInstall || state is UpdateState.Installing) {
                        LemonGreen
                    } else {
                        LemonYellow
                    }
                    val sweep = (smoothProgress * 360f).coerceAtLeast(18f)
                    drawArc(
                        color = arcColor,
                        startAngle = -90f + if (state is UpdateState.Installing) orbitAngle else 0f,
                        sweepAngle = if (state is UpdateState.Installing) 240f else sweep,
                        useCenter = false,
                        topLeft = Offset(cx - outerR, cy - outerR),
                        size = Size(outerR * 2f, outerR * 2f),
                        style = Stroke(width = 16f, cap = StrokeCap.Round),
                    )

                    // Glossy 3D-shaded CGI Lemon floating in the center
                    rotate(degrees = lemonTilt, pivot = Offset(cx, cy + lemonBob)) {
                        val lcy = cy + lemonBob
                        val r = outerR * 0.56f
                        val w = r * 1.16f
                        val h = r * 0.85f

                        // Soft drop shadow inside ring
                        drawOval(
                            color = Color.Black.copy(alpha = 0.32f),
                            topLeft = Offset(cx - r * 0.7f, lcy + h * 0.85f),
                            size = Size(r * 1.4f, r * 0.24f),
                        )

                        // Lemon body path
                        val body = Path().apply {
                            moveTo(cx - w, lcy)
                            cubicTo(cx - w * 0.88f, lcy - h * 0.88f, cx - r * 0.44f, lcy - h, cx, lcy - h)
                            cubicTo(cx + r * 0.44f, lcy - h, cx + w * 0.88f, lcy - h * 0.88f, cx + w, lcy)
                            cubicTo(cx + w * 0.88f, lcy + h * 0.88f, cx + r * 0.44f, lcy + h, cx, lcy + h)
                            cubicTo(cx - r * 0.44f, lcy + h, cx - w * 0.88f, lcy + h * 0.88f, cx - w, lcy)
                            close()
                        }
                        drawPath(
                            path = body,
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFFFFCE0), Color(0xFFFFE11A), Color(0xFFE09F00), Color(0xFFAA6800)),
                                center = Offset(cx - r * 0.32f, lcy - r * 0.36f),
                                radius = r * 1.65f,
                            ),
                        )
                        drawPath(
                            path = body,
                            color = Color(0xFF2B2410),
                            style = Stroke(width = 5f, join = StrokeJoin.Round),
                        )

                        // Specular CGI highlight
                        drawOval(
                            color = Color.White.copy(alpha = 0.78f),
                            topLeft = Offset(cx - r * 0.56f, lcy - r * 0.52f),
                            size = Size(r * 0.58f, r * 0.24f),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.55f),
                            radius = r * 0.08f,
                            center = Offset(cx + r * 0.14f, lcy - r * 0.36f),
                        )

                        // Stem & glossy leaf
                        drawLine(
                            color = Color(0xFF5E3A1E),
                            start = Offset(cx + r * 0.04f, lcy - h * 0.88f),
                            end = Offset(cx + r * 0.16f, lcy - h * 1.32f),
                            strokeWidth = 7f,
                            cap = StrokeCap.Round,
                        )
                        val leaf = Path().apply {
                            moveTo(cx + r * 0.12f, lcy - h * 1.04f)
                            quadraticTo(cx + r * 0.58f, lcy - h * 1.78f, cx + r * 0.96f, lcy - h * 1.24f)
                            quadraticTo(cx + r * 0.54f, lcy - h * 0.74f, cx + r * 0.12f, lcy - h * 1.04f)
                            close()
                        }
                        drawPath(
                            path = leaf,
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFF54E88E), LemonGreen, Color(0xFF1C8B48)),
                                start = Offset(cx + r * 0.15f, lcy - h * 1.5f),
                                end = Offset(cx + r * 0.95f, lcy - h * 1.1f),
                            ),
                        )
                        drawPath(path = leaf, color = LemonInk, style = Stroke(width = 3.5f, join = StrokeJoin.Round))
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            val headline = when (state) {
                is UpdateState.Downloading -> "Updating Lemonn…"
                is UpdateState.ReadyToInstall -> "Update ready"
                is UpdateState.Installing -> "Installing $versionTag…"
                else -> "Updating…"
            }
            val subline = when (state) {
                is UpdateState.Downloading -> "Downloading $versionTag safely from GitHub (${state.progressPercent}%)"
                is UpdateState.ReadyToInstall -> "Verified $versionTag APK is ready to install on your phone."
                is UpdateState.Installing -> "Opening Android's package installer…"
                else -> ""
            }

            Text(
                text = headline,
                style = MaterialTheme.typography.headlineLarge,
                color = LemonCream,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subline,
                style = MaterialTheme.typography.bodyLarge,
                color = LemonCream.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (state is UpdateState.Downloading) {
                LinearProgressIndicator(
                    progress = { smoothProgress.coerceIn(0f, 1f) },
                    color = LemonYellow,
                    trackColor = LemonCream.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${state.progressPercent}%",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = LemonYellow,
                )
            } else if (state is UpdateState.ReadyToInstall) {
                Button(
                    onClick = { onInstallNow(state.apkFile) },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonGreen,
                        contentColor = LemonInk,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                ) {
                    Text(
                        text = "Install $versionTag",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(
                onClick = onDismissToBackground,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = if (state is UpdateState.Downloading) "Continue in background" else "Later",
                    style = MaterialTheme.typography.labelLarge,
                    color = LemonCream.copy(alpha = 0.72f),
                )
            }
        }
    }
}
