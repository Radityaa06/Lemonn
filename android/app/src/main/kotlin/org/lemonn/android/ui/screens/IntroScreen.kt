// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class JuiceDroplet(
    val angleRad: Float,
    val speed: Float,
    val radiusFactor: Float,
    val color: Color,
    val delayFraction: Float,
)

private data class AmbientMote(
    val xFraction: Float,
    val yFraction: Float,
    val sizeFactor: Float,
    val speed: Float,
    val alpha: Float,
)

private data class PoreDot(
    val nx: Float,
    val ny: Float,
    val rFactor: Float,
    val light: Boolean,
)

// Rich CGI-inspired citrus palette layered over Lemonn's signature yellow.
private val SunCore = Color(0xFFFFF8B0)
private val SunEdge = Color(0xFFF3B800)
private val LemonHighlight = Color(0xFFFFF58A)
private val LemonGoldMid = Color(0xFFFFD000)
private val LemonAmberDeep = Color(0xFFDC8F00)
private val LemonShadowRim = Color(0xFFA85B00)
private val CitrusPulpLight = Color(0xFFFFF280)
private val CitrusPulpRich = Color(0xFFFFB703)
private val LeafLight = Color(0xFF55EA8E)
private val LeafDark = Color(0xFF158E49)
private val StemBrown = Color(0xFF5E3A1E)
private val SplashLime = Color(0xFF9EF01A)
private val SplashGold = Color(0xFFFFB800)
private val SplashCream = Color(0xFFFFFBE6)
private val InkTopHighlight = Color(0xFF4D4A45)
private val InkDeep = Color(0xFF1F1E1C)
private val GreenGloss = Color(0xFF58EB92)
private val GreenDeep = Color(0xFF1DA257)

/**
 * Full-page two-tone CGI opening & Welcome screen:
 * 1. Sunlit yellow stage plays the 3D lemon drop -> squash bounce -> blade glint ->
 *    katana slice -> split cross-section & 22-droplet splash -> radiance bloom -> beveled Circle,
 *    scored with 8 synchronized movie sound cues & custom haptics.
 * 2. When [showGetStarted] is true, reveals a dramatic full-page yellow-over-obsidian split poster
 *    with a crisp index list (Convert / Tools / Actions) and bright yellow "Get started →" CTA.
 * 3. When [showGetStarted] is false (normal cold reopen), goes straight to Home after the animation.
 */
@Composable
fun IntroScreen(
    showGetStarted: Boolean = true,
    onGetStarted: () -> Unit,
    onSplashFinished: (() -> Unit)? = null,
) {
    var replayKey by remember { mutableIntStateOf(0) }
    var splashDispatched by remember { mutableStateOf(false) }

    val dropProgress = remember { Animatable(0f) }
    val squashProgress = remember { Animatable(0f) }
    val impactWave = remember { Animatable(0f) }
    val slashProgress = remember { Animatable(0f) }
    val shakeProgress = remember { Animatable(0f) }
    val splitProgress = remember { Animatable(0f) }
    val splashProgress = remember { Animatable(0f) }
    val flashProgress = remember { Animatable(0f) }
    val morphProgress = remember { Animatable(0f) }
    var showContent by remember { mutableStateOf(false) }

    // Switch navigation bar icons to light once the dark bottom sheet is visible.
    val view = LocalView.current
    DisposableEffect(view, showGetStarted && showContent) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevNavLight = controller?.isAppearanceLightNavigationBars ?: true
        if (showGetStarted && showContent) {
            controller?.isAppearanceLightNavigationBars = false
        }
        onDispose {
            controller?.isAppearanceLightNavigationBars = prevNavLight
        }
    }

    val infinite = rememberInfiniteTransition(label = "introAmbient")
    val ambientPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientPhase",
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )

    val droplets = remember {
        val count = 22
        List(count) { i ->
            val angle = (i.toFloat() / count) * (2f * PI.toFloat()) + ((i % 3) - 1) * 0.14f
            val speed = 0.72f + ((i * 37) % 100) / 100f * 0.95f
            val size = 0.032f + ((i * 53) % 100) / 100f * 0.056f
            val color = when (i % 4) {
                0 -> SplashGold
                1 -> SplashCream
                2 -> SplashLime
                else -> LemonGoldMid
            }
            val dFrac = ((i * 19) % 100) / 100f * 0.12f
            JuiceDroplet(angle, speed, size, color, dFrac)
        }
    }

    val motes = remember {
        List(16) { i ->
            AmbientMote(
                xFraction = ((i * 61 + 13) % 100) / 100f,
                yFraction = ((i * 43 + 7) % 100) / 100f,
                sizeFactor = 0.008f + (i % 4) * 0.006f,
                speed = 0.35f + (i % 5) * 0.16f,
                alpha = 0.16f + (i % 3) * 0.11f,
            )
        }
    }

    val pores = remember {
        List(34) { i ->
            val a = i * 2.39996f
            val rad = kotlin.math.sqrt((i + 1) / 36f) * 0.82f
            PoreDot(
                nx = cos(a) * rad,
                ny = sin(a) * rad * 0.76f,
                rFactor = 0.014f + (i % 3) * 0.007f,
                light = i % 2 == 0,
            )
        }
    }

    LaunchedEffect(replayKey) {
        dropProgress.snapTo(0f)
        squashProgress.snapTo(0f)
        impactWave.snapTo(0f)
        slashProgress.snapTo(0f)
        shakeProgress.snapTo(0f)
        splitProgress.snapTo(0f)
        splashProgress.snapTo(0f)
        flashProgress.snapTo(0f)
        morphProgress.snapTo(0f)
        if (replayKey == 0) showContent = false

        // 1. High-energy drop from top with Doppler whoosh & rising sub tension
        LemonnSound.play(SoundCue.INTRO_DROP)
        coroutineScope {
            launch { dropProgress.animateTo(1f, tween(580, easing = FastOutLinearInEasing)) }
            launch { squashProgress.animateTo(-0.22f, tween(480, easing = FastOutSlowInEasing)) }
        }

        // 2. Cinema sub-drop impact + elastic squash rebound + heavy haptic thud
        LemonnSound.play(SoundCue.INTRO_BOUNCE, HapticCue.HEAVY_THUD)
        coroutineScope {
            launch {
                squashProgress.animateTo(1f, tween(110, easing = LinearEasing))
                squashProgress.animateTo(
                    0f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            launch { impactWave.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
            launch {
                delay(180)
                LemonnSound.play(SoundCue.INTRO_GLINT)
            }
        }

        // 3. Blockbuster katana slash + camera micro-recoil + double blade haptic snap
        LemonnSound.play(SoundCue.INTRO_SLICE, HapticCue.BLADE_SLASH)
        coroutineScope {
            launch { slashProgress.animateTo(1f, tween(210, easing = FastOutSlowInEasing)) }
            launch {
                delay(70)
                shakeProgress.animateTo(1f, tween(280, easing = LinearEasing))
            }
        }

        // 4. Split apart, juicy 22-droplet splash burst, radiance bloom & grand chord lock-in
        LemonnSound.play(SoundCue.INTRO_SPLASH, HapticCue.SPLASH_BURST)
        coroutineScope {
            launch {
                splitProgress.animateTo(
                    1f,
                    spring(dampingRatio = 0.62f, stiffness = 240f),
                )
            }
            launch { splashProgress.animateTo(1f, tween(760, easing = FastOutSlowInEasing)) }
            launch {
                delay(120)
                LemonnSound.play(SoundCue.INTRO_FLASH)
                flashProgress.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
                flashProgress.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
            }
            launch {
                delay(460)
                LemonnSound.play(SoundCue.INTRO_MORPH, HapticCue.LOCK_IN)
                LemonnSound.playIntroNameSting()
                morphProgress.animateTo(
                    1f,
                    spring(dampingRatio = 0.68f, stiffness = 170f),
                )
            }
        }

        if (showGetStarted) {
            LemonnSound.play(SoundCue.INTRO_REVEAL, HapticCue.LIGHT_TICK)
            showContent = true
        } else if (!splashDispatched) {
            delay(820)
            splashDispatched = true
            onSplashFinished?.invoke()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow),
    ) {
        // Sunlit radial glow + drifting golden bokeh motes across the yellow stage
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(SunCore, LemonYellow, SunEdge),
                    center = Offset(size.width * 0.5f, if (showGetStarted && showContent) size.height * 0.24f else size.height * 0.45f),
                    radius = maxOf(size.width, size.height) * 0.68f,
                ),
            )
            motes.forEach { m ->
                val driftY = (m.yFraction - ambientPhase * m.speed + 2f) % 1f
                val swayX = sin((ambientPhase * 2f * PI + m.yFraction * 6f).toFloat()) * size.width * 0.025f
                val cx = m.xFraction * size.width + swayX
                val cy = driftY * size.height
                drawCircle(
                    color = LemonCream.copy(alpha = m.alpha),
                    radius = minOf(size.width, size.height) * m.sizeFactor,
                    center = Offset(cx, cy),
                )
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top yellow stage: eyebrow bar + big interactive CGI Lemonn Circle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (showGetStarted && showContent) 0.46f else 1f)
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (showGetStarted && showContent) Arrangement.SpaceBetween else Arrangement.Center,
            ) {
                if (showGetStarted && showContent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "LEMONN",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 2.2.sp,
                            ),
                            color = LemonInk,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(LemonGreen),
                            )
                            Text(
                                text = "ON-DEVICE",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.1.sp,
                                ),
                                color = LemonInk,
                            )
                        }
                    }
                }

                val heroSize = if (showGetStarted && showContent) 220.dp else 288.dp
                Box(
                    modifier = Modifier
                        .size(heroSize)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (showGetStarted) replayKey += 1
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val baseR = minOf(size.width, size.height) * 0.31f

                        val shake = shakeProgress.value
                        val shakeAmp = if (shake in 0.01f..0.99f) (1f - shake) * baseR * 0.09f else 0f
                        val shakeX = sin(shake * 38f) * shakeAmp
                        val shakeY = cos(shake * 44f) * shakeAmp * 0.65f

                        val drop = dropProgress.value
                        val dropY = (-size.height * 0.92f) * (1f - drop)
                        val squash = squashProgress.value
                        val scaleX = 1f + squash * 0.22f
                        val scaleY = 1f - squash * 0.19f
                        val split = splitProgress.value
                        val morph = morphProgress.value.coerceIn(0f, 1.15f)
                        val morphClamped = morph.coerceIn(0f, 1f)
                        val splash = splashProgress.value
                        val slash = slashProgress.value
                        val flash = flashProgress.value
                        val wave = impactWave.value

                        translate(left = shakeX, top = shakeY) {
                            // Subtle architectural dial ring once settled on the poster stage
                            if (showGetStarted && showContent) {
                                val dialR = minOf(size.width, size.height) * 0.485f
                                drawCircle(
                                    color = LemonInk.copy(alpha = 0.14f),
                                    radius = dialR,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                                for (k in 0 until 12) {
                                    val ang = (k * 30f + ambientPhase * 15f) * (PI.toFloat() / 180f)
                                    val tIn = dialR - (if (k % 3 == 0) 8.dp.toPx() else 4.dp.toPx())
                                    drawLine(
                                        color = LemonInk.copy(alpha = if (k % 3 == 0) 0.42f else 0.18f),
                                        start = Offset(cx + cos(ang) * tIn, cy + sin(ang) * tIn),
                                        end = Offset(cx + cos(ang) * dialR, cy + sin(ang) * dialR),
                                        strokeWidth = if (k % 3 == 0) 2.dp.toPx() else 1.2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }

                            // Ambient radial halo behind the hero object
                            val haloR = baseR * (1.55f + flash * 0.65f) * glowPulse
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        LemonCream.copy(alpha = 0.55f + flash * 0.35f),
                                        LemonGreen.copy(alpha = 0.14f * morphClamped),
                                        Color.Transparent,
                                    ),
                                    center = Offset(cx, cy),
                                    radius = haloR,
                                ),
                                radius = haloR,
                                center = Offset(cx, cy),
                            )

                            if (morphClamped < 0.95f) {
                                val shadowAlpha = (0.14f + drop * 0.22f) * (1f - morphClamped)
                                val shadowW = baseR * (0.95f + drop * 0.85f + split * 0.35f) * scaleX
                                val shadowH = baseR * (0.18f + drop * 0.14f)
                                drawOval(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            LemonShadowRim.copy(alpha = shadowAlpha),
                                            Color.Transparent,
                                        ),
                                        center = Offset(cx, cy + baseR * 0.96f),
                                        radius = shadowW * 0.55f,
                                    ),
                                    topLeft = Offset(cx - shadowW / 2f, cy + baseR * 0.96f - shadowH / 2f),
                                    size = Size(shadowW, shadowH),
                                )
                            }

                            if (drop in 0.05f..0.95f) {
                                val lineAlpha = (1f - drop).coerceIn(0f, 1f) * 0.65f
                                val offsets = floatArrayOf(-0.78f, -0.34f, 0.34f, 0.78f)
                                offsets.forEachIndexed { idx, ox ->
                                    val lx = cx + ox * baseR
                                    val topY = cy + dropY - baseR * (1.85f + (idx % 2) * 0.55f)
                                    val botY = cy + dropY - baseR * 0.65f
                                    drawLine(
                                        color = LemonCream.copy(alpha = lineAlpha),
                                        start = Offset(lx, topY),
                                        end = Offset(lx, botY),
                                        strokeWidth = baseR * 0.045f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }

                            if (wave in 0.01f..0.99f) {
                                val waveAlpha = (1f - wave) * 0.72f
                                val wr = baseR * (0.8f + wave * 1.45f)
                                drawOval(
                                    color = LemonCream.copy(alpha = waveAlpha),
                                    topLeft = Offset(cx - wr, cy + baseR * 0.9f - wr * 0.2f),
                                    size = Size(wr * 2f, wr * 0.4f),
                                    style = Stroke(width = baseR * 0.07f * (1f - wave * 0.6f)),
                                )
                            }

                            if (splash in 0.02f..0.98f) {
                                val ringAlpha = (1f - splash) * 0.55f
                                drawCircle(
                                    color = SplashCream.copy(alpha = ringAlpha),
                                    radius = baseR * (0.65f + splash * 1.55f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = baseR * 0.09f * (1f - splash * 0.7f)),
                                )
                                drawCircle(
                                    color = SplashLime.copy(alpha = ringAlpha * 0.65f),
                                    radius = baseR * (0.45f + splash * 1.2f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = baseR * 0.045f * (1f - splash * 0.65f)),
                                )
                            }

                            if (splash > 0.01f && splash < 0.99f) {
                                droplets.forEach { d ->
                                    val t = ((splash - d.delayFraction) / (1f - d.delayFraction)).coerceIn(0f, 1f)
                                    if (t > 0f && t < 1f) {
                                        val dist = baseR * d.speed * 1.75f * t
                                        val gravity = baseR * 0.95f * t * t
                                        val dx = cx + cos(d.angleRad) * dist
                                        val dy = cy + sin(d.angleRad) * dist + gravity
                                        val dr = baseR * d.radiusFactor * (1f - t * 0.55f)
                                        val da = (1f - t * t).coerceIn(0f, 1f)

                                        val prevDist = baseR * d.speed * 1.75f * (t - 0.09f).coerceAtLeast(0f)
                                        val prevGrav = baseR * 0.95f * (t - 0.09f).coerceAtLeast(0f) * (t - 0.09f).coerceAtLeast(0f)
                                        drawLine(
                                            color = d.color.copy(alpha = da * 0.48f),
                                            start = Offset(cx + cos(d.angleRad) * prevDist, cy + sin(d.angleRad) * prevDist + prevGrav),
                                            end = Offset(dx, dy),
                                            strokeWidth = dr * 0.95f,
                                            cap = StrokeCap.Round,
                                        )
                                        drawCircle(color = d.color.copy(alpha = da), radius = dr, center = Offset(dx, dy))
                                        drawCircle(
                                            color = Color.White.copy(alpha = da * 0.78f),
                                            radius = dr * 0.34f,
                                            center = Offset(dx - dr * 0.28f, dy - dr * 0.28f),
                                        )
                                    }
                                }
                            }

                            if (morphClamped < 0.98f) {
                                val lemonAlpha = (1f - morphClamped).coerceIn(0f, 1f)
                                val lemonBodyPath = createLemonSilhouette(cx, cy, baseR)
                                val halfShift = split * baseR * 0.46f
                                val sliceAngleDeg = -16f
                                val sliceRad = sliceAngleDeg * (PI.toFloat() / 180f)
                                val nx = -sin(sliceRad)
                                val ny = cos(sliceRad)

                                if (split < 0.02f) {
                                    translate(top = dropY) {
                                        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset(cx, cy)) {
                                            drawCgiLemonBody(cx, cy, baseR, lemonBodyPath, pores, lemonAlpha)
                                            drawCgiLeafAndStem(cx, cy, baseR, lemonAlpha, swingDeg = squash * -10f)
                                        }
                                    }
                                } else {
                                    translate(
                                        left = -nx * halfShift - cos(sliceRad) * halfShift * 0.1f,
                                        top = dropY - ny * halfShift,
                                    ) {
                                        rotate(degrees = -split * 22f, pivot = Offset(cx, cy)) {
                                            scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset(cx, cy)) {
                                                val topClip = createHalfPlaneClip(cx, cy, baseR * 2.5f, sliceAngleDeg, upper = true)
                                                clipPath(topClip) {
                                                    drawCgiLemonBody(cx, cy, baseR, lemonBodyPath, pores, lemonAlpha)
                                                }
                                                drawCgiLeafAndStem(cx, cy, baseR, lemonAlpha, swingDeg = squash * -10f)
                                                drawCitrusCrossSection(
                                                    cx = cx,
                                                    cy = cy,
                                                    r = baseR,
                                                    angleDeg = sliceAngleDeg,
                                                    alpha = lemonAlpha * split.coerceIn(0f, 1f),
                                                )
                                            }
                                        }
                                    }

                                    translate(
                                        left = nx * halfShift + cos(sliceRad) * halfShift * 0.1f,
                                        top = dropY + ny * halfShift,
                                    ) {
                                        rotate(degrees = split * 22f, pivot = Offset(cx, cy)) {
                                            scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset(cx, cy)) {
                                                val botClip = createHalfPlaneClip(cx, cy, baseR * 2.5f, sliceAngleDeg, upper = false)
                                                clipPath(botClip) {
                                                    drawCgiLemonBody(cx, cy, baseR, lemonBodyPath, pores, lemonAlpha)
                                                }
                                                drawCitrusCrossSection(
                                                    cx = cx,
                                                    cy = cy,
                                                    r = baseR,
                                                    angleDeg = sliceAngleDeg,
                                                    alpha = lemonAlpha * split.coerceIn(0f, 1f),
                                                )
                                            }
                                        }
                                    }
                                }

                                if (slash > 0.01f && split < 0.72f) {
                                    val sAlpha = (1f - (split / 0.72f).coerceIn(0f, 1f))
                                    val halfLen = baseR * 1.65f * slash
                                    rotate(degrees = sliceAngleDeg, pivot = Offset(cx, cy + dropY)) {
                                        drawLine(
                                            color = LeafLight.copy(alpha = sAlpha * 0.55f),
                                            start = Offset(cx - halfLen, cy + dropY),
                                            end = Offset(cx + halfLen, cy + dropY),
                                            strokeWidth = baseR * 0.24f,
                                            cap = StrokeCap.Round,
                                        )
                                        drawLine(
                                            color = SunCore.copy(alpha = sAlpha * 0.85f),
                                            start = Offset(cx - halfLen, cy + dropY),
                                            end = Offset(cx + halfLen, cy + dropY),
                                            strokeWidth = baseR * 0.14f,
                                            cap = StrokeCap.Round,
                                        )
                                        drawLine(
                                            color = Color.White.copy(alpha = sAlpha),
                                            start = Offset(cx - halfLen, cy + dropY),
                                            end = Offset(cx + halfLen, cy + dropY),
                                            strokeWidth = baseR * 0.055f,
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                }
                            }

                            if (flash > 0.01f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = flash * 0.92f),
                                            SunCore.copy(alpha = flash * 0.58f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(cx, cy),
                                        radius = baseR * (1.25f + flash * 0.85f),
                                    ),
                                    radius = baseR * (1.25f + flash * 0.85f),
                                    center = Offset(cx, cy),
                                )
                            }

                            if (morphClamped > 0.01f) {
                                val outerR = minOf(size.width, size.height) * 0.40f * (0.42f + 0.58f * morph)
                                val innerR = outerR * (72f / 172f)
                                val outerRect = Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
                                val innerRect = Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
                                val sweep = 57.2f

                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            LemonShadowRim.copy(alpha = 0.28f * morphClamped),
                                            Color.Transparent,
                                        ),
                                        center = Offset(cx, cy + outerR * 0.14f),
                                        radius = outerR * 1.12f,
                                    ),
                                    radius = outerR * 1.12f,
                                    center = Offset(cx, cy + outerR * 0.14f),
                                )

                                rotate(degrees = (1f - morph) * -140f, pivot = Offset(cx, cy)) {
                                    for (i in 0 until 6) {
                                        val start = -90f + i * 60f - sweep / 2f
                                        val wedge = Path().apply {
                                            arcTo(outerRect, start, sweep, forceMoveTo = true)
                                            arcTo(innerRect, start + sweep, -sweep, forceMoveTo = false)
                                            close()
                                        }
                                        val wedgeBrush = if (i == 1) {
                                            val shimmer = if (showContent) sin(ambientPhase * 2f * PI.toFloat()) * 0.16f else 0f
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    GreenGloss.copy(alpha = morphClamped),
                                                    LemonGreen.copy(alpha = morphClamped),
                                                    GreenDeep.copy(alpha = morphClamped),
                                                ),
                                                start = Offset(cx - outerR * (0.1f + shimmer), cy - outerR),
                                                end = Offset(cx + outerR * (0.9f - shimmer), cy + outerR * 0.2f),
                                            )
                                        } else {
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    InkTopHighlight.copy(alpha = morphClamped),
                                                    LemonInk.copy(alpha = morphClamped),
                                                    InkDeep.copy(alpha = morphClamped),
                                                ),
                                                start = Offset(cx - outerR, cy - outerR),
                                                end = Offset(cx + outerR, cy + outerR),
                                            )
                                        }
                                        drawPath(wedge, brush = wedgeBrush)
                                    }

                                    drawArc(
                                        color = LemonCream.copy(alpha = 0.26f * morphClamped),
                                        startAngle = -145f,
                                        sweepAngle = 110f,
                                        useCenter = false,
                                        topLeft = Offset(cx - outerR * 0.96f, cy - outerR * 0.96f),
                                        size = Size(outerR * 1.92f, outerR * 1.92f),
                                        style = Stroke(width = outerR * 0.032f, cap = StrokeCap.Round),
                                    )

                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                InkTopHighlight.copy(alpha = morphClamped),
                                                LemonInk.copy(alpha = morphClamped),
                                                InkDeep.copy(alpha = morphClamped),
                                            ),
                                            center = Offset(cx - outerR * 0.1f, cy - outerR * 0.12f),
                                            radius = outerR * (72f / 172f),
                                        ),
                                        radius = outerR * (58f / 172f),
                                        center = Offset(cx, cy),
                                    )
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                SunCore.copy(alpha = morphClamped),
                                                LemonYellow.copy(alpha = morphClamped),
                                                LemonAmberDeep.copy(alpha = morphClamped),
                                            ),
                                            center = Offset(cx - outerR * 0.035f, cy - outerR * 0.035f),
                                            radius = outerR * (26f / 172f),
                                        ),
                                        radius = outerR * (21f / 172f),
                                        center = Offset(cx, cy),
                                    )
                                }

                                if (showContent) {
                                    for (s in 0 until 3) {
                                        val orbitAngle = ambientPhase * 2f * PI.toFloat() + s * (2f * PI.toFloat() / 3f)
                                        val ox = cx + cos(orbitAngle) * outerR * 1.12f
                                        val oy = cy + sin(orbitAngle) * outerR * 1.12f
                                        val dotR = outerR * (0.030f + 0.012f * sin(orbitAngle * 2f))
                                        val dotColor = if (s == 0) LeafLight else LemonCream
                                        drawCircle(color = dotColor.copy(alpha = 0.78f), radius = dotR, center = Offset(ox, oy))
                                    }
                                }
                            }
                        }
                    }
                }

                if (showGetStarted && showContent) {
                    Text(
                        text = "Tap the circle to replay",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LemonInk.copy(alpha = 0.62f),
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }
            }

            // Bottom obsidian full-width editorial poster sheet (zero cards, razor-sharp hierarchy)
            AnimatedVisibility(
                visible = showGetStarted && showContent,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.54f),
                enter = fadeIn(tween(260)) + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { it / 2 },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                        .background(InkDeep)
                        .navigationBarsPadding()
                        .padding(horizontal = 26.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Big two-tone headline
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column {
                            Text(
                                text = "One circle.",
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = 38.sp,
                                    lineHeight = 42.sp,
                                ),
                                color = LemonCream,
                            )
                            Text(
                                text = "Every file.",
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = 38.sp,
                                    lineHeight = 42.sp,
                                ),
                                color = LemonYellow,
                            )
                        }
                        Text(
                            text = "Convert, clean, scan, and share locally — right from your phone.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = LemonCream.copy(alpha = 0.76f),
                        )
                    }

                    // Minimalist Swiss index list with hairline dividers (no box clutter)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        EditorialIndexRow(
                            index = "01",
                            title = "Convert",
                            detail = "PNG · JPG · WebP · PDF · ZIP · MP4 · M4A",
                            dotColor = LemonYellow,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(LemonCream.copy(alpha = 0.14f)),
                        )
                        EditorialIndexRow(
                            index = "02",
                            title = "Tools",
                            detail = "Strip EXIF · QR · OCR · Gray · ≤200KB",
                            dotColor = LemonGreen,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(LemonCream.copy(alpha = 0.14f)),
                        )
                        EditorialIndexRow(
                            index = "03",
                            title = "Actions",
                            detail = "SHA-256 · Info · Base64 · Share · Open",
                            dotColor = Color(0xFFFFB703),
                        )
                    }

                    // High-contrast yellow CTA + whisper-quiet creator credit
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LemonnPillButton(
                            text = "Get started  →",
                            onClick = onGetStarted,
                            containerColor = LemonYellow,
                            contentColor = LemonInk,
                            borderColor = LemonYellow,
                        )
                        Text(
                            text = "Developed by Jyothi Raditya C · © 2026",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LemonCream.copy(alpha = 0.48f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialIndexRow(
    index: String,
    title: String,
    detail: String,
    dotColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = index,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
            ),
            color = dotColor,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = LemonCream,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = LemonCream.copy(alpha = 0.65f),
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
    }
}

private fun createLemonSilhouette(cx: Float, cy: Float, r: Float): Path {
    val w = r * 1.12f
    val h = r * 0.84f
    return Path().apply {
        moveTo(cx - w, cy)
        cubicTo(cx - w * 0.88f, cy - h * 0.85f, cx - r * 0.45f, cy - h, cx, cy - h)
        cubicTo(cx + r * 0.45f, cy - h, cx + w * 0.88f, cy - h * 0.85f, cx + w, cy)
        cubicTo(cx + w * 0.88f, cy + h * 0.85f, cx + r * 0.45f, cy + h, cx, cy + h)
        cubicTo(cx - r * 0.45f, cy + h, cx - w * 0.88f, cy + h * 0.85f, cx - w, cy)
        close()
    }
}

private fun createHalfPlaneClip(
    cx: Float,
    cy: Float,
    extent: Float,
    angleDeg: Float,
    upper: Boolean,
): Path {
    val rad = angleDeg * (PI.toFloat() / 180f)
    val tx = cos(rad) * extent
    val ty = sin(rad) * extent
    val nx = -sin(rad) * extent * (if (upper) -1f else 1f)
    val ny = cos(rad) * extent * (if (upper) -1f else 1f)
    return Path().apply {
        moveTo(cx - tx, cy - ty)
        lineTo(cx + tx, cy + ty)
        lineTo(cx + tx + nx, cy + ty + ny)
        lineTo(cx - tx + nx, cy - ty + ny)
        close()
    }
}

private fun DrawScope.drawCgiLemonBody(
    cx: Float,
    cy: Float,
    r: Float,
    bodyPath: Path,
    pores: List<PoreDot>,
    alpha: Float,
) {
    drawPath(
        path = bodyPath,
        brush = Brush.radialGradient(
            colors = listOf(
                LemonHighlight.copy(alpha = alpha),
                LemonGoldMid.copy(alpha = alpha),
                LemonAmberDeep.copy(alpha = alpha),
                LemonShadowRim.copy(alpha = alpha),
            ),
            center = Offset(cx - r * 0.34f, cy - r * 0.32f),
            radius = r * 1.62f,
        ),
    )
    clipPath(bodyPath) {
        pores.forEach { p ->
            drawCircle(
                color = if (p.light) {
                    LemonCream.copy(alpha = 0.22f * alpha)
                } else {
                    LemonShadowRim.copy(alpha = 0.16f * alpha)
                },
                radius = r * p.rFactor,
                center = Offset(cx + p.nx * r, cy + p.ny * r),
            )
        }
    }
    drawPath(
        path = bodyPath,
        color = LemonInk.copy(alpha = 0.85f * alpha),
        style = Stroke(width = r * 0.055f),
    )
    drawOval(
        color = Color.White.copy(alpha = 0.62f * alpha),
        topLeft = Offset(cx - r * 0.56f, cy - r * 0.54f),
        size = Size(r * 0.58f, r * 0.26f),
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.78f * alpha),
        radius = r * 0.085f,
        center = Offset(cx - r * 0.44f, cy - r * 0.42f),
    )
    drawArc(
        color = SunCore.copy(alpha = 0.42f * alpha),
        startAngle = 15f,
        sweepAngle = 72f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.92f, cy - r * 0.66f),
        size = Size(r * 1.84f, r * 1.32f),
        style = Stroke(width = r * 0.06f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawCgiLeafAndStem(
    cx: Float,
    cy: Float,
    r: Float,
    alpha: Float,
    swingDeg: Float,
) {
    val pivot = Offset(cx + r * 0.08f, cy - r * 0.82f)
    rotate(degrees = swingDeg, pivot = pivot) {
        drawLine(
            color = StemBrown.copy(alpha = alpha),
            start = Offset(cx + r * 0.04f, cy - r * 0.78f),
            end = Offset(cx + r * 0.14f, cy - r * 1.06f),
            strokeWidth = r * 0.07f,
            cap = StrokeCap.Round,
        )
        val leafPath = Path().apply {
            moveTo(cx + r * 0.12f, cy - r * 0.88f)
            quadraticTo(cx + r * 0.46f, cy - r * 1.38f, cx + r * 0.82f, cy - r * 1.04f)
            quadraticTo(cx + r * 0.5f, cy - r * 0.68f, cx + r * 0.12f, cy - r * 0.88f)
            close()
        }
        drawPath(
            path = leafPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    LeafLight.copy(alpha = alpha),
                    LemonGreen.copy(alpha = alpha),
                    LeafDark.copy(alpha = alpha),
                ),
                start = Offset(cx + r * 0.25f, cy - r * 1.25f),
                end = Offset(cx + r * 0.78f, cy - r * 0.8f),
            ),
        )
        drawPath(
            path = leafPath,
            color = LemonInk.copy(alpha = 0.65f * alpha),
            style = Stroke(width = r * 0.032f),
        )
        drawLine(
            color = LemonCream.copy(alpha = 0.65f * alpha),
            start = Offset(cx + r * 0.2f, cy - r * 0.9f),
            end = Offset(cx + r * 0.68f, cy - r * 1.02f),
            strokeWidth = r * 0.025f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawCitrusCrossSection(
    cx: Float,
    cy: Float,
    r: Float,
    angleDeg: Float,
    alpha: Float,
) {
    rotate(degrees = angleDeg, pivot = Offset(cx, cy)) {
        val rx = r * 1.04f
        val ry = r * 0.22f
        val topLeft = Offset(cx - rx, cy - ry)
        val ovalSize = Size(rx * 2f, ry * 2f)

        drawOval(
            color = SplashCream.copy(alpha = alpha),
            topLeft = topLeft,
            size = ovalSize,
        )
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    CitrusPulpLight.copy(alpha = alpha),
                    CitrusPulpRich.copy(alpha = alpha),
                ),
                center = Offset(cx, cy),
                radius = rx,
            ),
            topLeft = Offset(cx - rx * 0.88f, cy - ry * 0.76f),
            size = Size(rx * 1.76f, ry * 1.52f),
        )
        for (i in 1 until 6) {
            val sx = cx - rx * 0.8f + (i / 6f) * (rx * 1.6f)
            drawLine(
                color = SplashCream.copy(alpha = alpha * 0.8f),
                start = Offset(cx, cy),
                end = Offset(sx, cy + (if (i % 2 == 0) -ry * 0.62f else ry * 0.62f)),
                strokeWidth = r * 0.022f,
                cap = StrokeCap.Round,
            )
        }
    }
}
