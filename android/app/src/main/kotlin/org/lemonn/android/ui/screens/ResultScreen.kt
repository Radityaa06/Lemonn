// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.ImageEngine
import org.lemonn.android.engine.VisionEngine
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.ui.components.BeforeAfterSlider
import org.lemonn.android.ui.components.LemonnInfoCard
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.LemonnStudioBackdrop
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonError
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.LocalLemonnStrings
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioText

@Composable
fun ResultScreen(
    result: ResultInfo,
    sourceImageUri: android.net.Uri? = null,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onRename: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onCopyText: ((String) -> Unit)? = null,
    onExportTextPdf: ((text: String, title: String) -> Unit)? = null,
    onExportTextDocx: ((text: String, title: String) -> Unit)? = null,
    onExportTextTxt: ((text: String, title: String) -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onConvertAnother: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalLemonnStrings.current
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(result.outputName, result.checkPassed) { appeared = true }
    var editablePayload by remember(result.textPayload) { mutableStateOf(result.textPayload ?: "") }

    // Load pinch-to-zoom preview bitmap for image results (shows checkerboard behind transparent PNGs!)
    val outputUriForPreview = result.outputUri
    val isImageOutput = outputUriForPreview != null &&
        ((result.outputMimeType ?: "").startsWith("image/") ||
            result.outputName.lowercase().let { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp") })
    var previewBmp by remember(outputUriForPreview) { mutableStateOf<Bitmap?>(null) }
    var beforeBmp by remember(sourceImageUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(outputUriForPreview, sourceImageUri, isImageOutput) {
        val uri = outputUriForPreview
        if (!isImageOutput || uri == null) {
            previewBmp = null
            beforeBmp = null
            return@LaunchedEffect
        }
        previewBmp = withContext(Dispatchers.IO) {
            runCatching { ImageEngine.loadBitmap(context, uri, maxSide = 960) }.getOrNull()
        }
        beforeBmp = if (sourceImageUri != null && sourceImageUri != uri) {
            withContext(Dispatchers.IO) {
                runCatching { ImageEngine.loadBitmap(context, sourceImageUri, maxSide = 960) }.getOrNull()
            }
        } else null
    }
    DisposableEffect(Unit) {
        onDispose {
            previewBmp?.let { if (!it.isRecycled) it.recycle() }
            beforeBmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }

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

    val isOcrPayload = result.textPayload != null &&
        (result.textPayloadLabel ?: "").contains("OCR", ignoreCase = true)

    Box(modifier = Modifier.fillMaxSize()) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (onBack != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Text(
                            text = "← Back",
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(StudioGlass)
                                .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                                .clickable(onClick = onBack)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

            Box(
                modifier = Modifier
                    .size(if (previewBmp != null) 78.dp else 108.dp)
                    .scale(badgeScale)
                    .clip(CircleShape)
                    .background(if (result.checkPassed) LemonGreen else LemonError),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(if (previewBmp != null) 38.dp else 52.dp)) {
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
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (result.checkPassed) "${result.outputName} is ready" else "Couldn't finish",
                        style = MaterialTheme.typography.headlineLarge,
                        color = LemonCream,
                    )

                    // Before / After Savings Meter when input size is known and output shrunk or grew
                    val inputSize = result.inputSizeBytes
                    if (result.checkPassed && result.textPayload == null && inputSize != null && inputSize > 0L && result.outputSizeBytes > 0L && inputSize != result.outputSizeBytes) {
                        val delta = inputSize - result.outputSizeBytes
                        val pct = ((kotlin.math.abs(delta).toDouble() / inputSize.toDouble()) * 100.0).toInt()
                        val saved = delta > 0L
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (saved) LemonGreen else LemonYellow)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${formatFileSize(inputSize)} → ${result.formattedSize}",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = LemonInk,
                            )
                            Text(
                                text = if (saved) "${strings.savedLabel} $pct%" else "+$pct%",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = LemonInk,
                            )
                        }
                    }

                    // Interactive Before / After split slider when source image exists, else pinch-to-zoom preview!
                    val bmp = previewBmp
                    val origBmp = beforeBmp
                    if (bmp != null && origBmp != null) {
                        BeforeAfterSlider(
                            beforeBitmap = origBmp,
                            afterBitmap = bmp,
                            beforeLabel = "Before",
                            afterLabel = "After",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                        )
                    } else if (bmp != null) {
                        var zoom by remember { mutableFloatStateOf(1f) }
                        var pan by remember { mutableStateOf(Offset.Zero) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.5.dp, LemonCream.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, panChange, zoomChange, _ ->
                                        val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                                        zoom = nextZoom
                                        pan = if (nextZoom > 1f) pan + panChange else Offset.Zero
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cell = 16.dp.toPx()
                                val cols = (size.width / cell).toInt() + 1
                                val rows = (size.height / cell).toInt() + 1
                                val light = Color(0xFFF3F3F3)
                                val dark = Color(0xFFD9D9D9)
                                for (r in 0 until rows) {
                                    for (c in 0 until cols) {
                                        drawRect(
                                            color = if ((r + c) % 2 == 0) light else dark,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell),
                                        )
                                    }
                                }
                            }
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Output preview (pinch to zoom)",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = zoom,
                                        scaleY = zoom,
                                        translationX = pan.x,
                                        translationY = pan.y,
                                    ),
                            )
                        }
                    }

                    if (result.errorMessage != null) {
                        LemonnInfoCard(label = "Details", value = result.errorMessage)
                    } else if (result.textPayload != null) {
                        if (isOcrPayload) {
                            val words = remember(editablePayload) {
                                editablePayload.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                            }
                            val lines = remember(editablePayload) {
                                if (editablePayload.isEmpty()) 0 else editablePayload.lines().size
                            }
                            val entities = remember(editablePayload) {
                                VisionEngine.extractOcrEntities(editablePayload)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(LemonCream)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${result.textPayloadLabel ?: "OCR Text"} (editable)",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = LemonInk,
                                    )
                                    Text(
                                        text = "$words words · $lines lines",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LemonInk.copy(alpha = 0.72f),
                                    )
                                }
                                OutlinedTextField(
                                    value = editablePayload,
                                    onValueChange = { editablePayload = it },
                                    minLines = 6,
                                    maxLines = 12,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = LemonInk,
                                        unfocusedBorderColor = LemonInk.copy(alpha = 0.25f),
                                        focusedTextColor = LemonInk,
                                        unfocusedTextColor = LemonInk,
                                        cursorColor = LemonInk,
                                        focusedContainerColor = Color.White,
                                        unfocusedContainerColor = Color.White,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val chipItems = buildList<Pair<String, () -> Unit>> {
                                    entities.urls.forEach { u ->
                                        add("Link: ${u.removePrefix("https://").removePrefix("http://").take(22)}" to {
                                            if (onOpenUrl != null) onOpenUrl(u) else onCopyText?.invoke(u)
                                        })
                                    }
                                    entities.emails.forEach { em ->
                                        add("Email: $em" to { onCopyText?.invoke(em) })
                                    }
                                    entities.phones.forEach { ph ->
                                        add("Phone: $ph" to { onCopyText?.invoke(ph) })
                                    }
                                    entities.amounts.forEach { am ->
                                        add("Amount: $am" to { onCopyText?.invoke(am) })
                                    }
                                }
                                if (chipItems.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        chipItems.forEach { (label, onTap) ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(LemonYellow)
                                                    .border(1.dp, LemonInk, RoundedCornerShape(999.dp))
                                                    .clickable(onClick = onTap)
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = LemonInk,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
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
                                        .heightIn(max = 220.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    Text(
                                        text = result.textPayload,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LemonInk,
                                    )
                                }
                            }
                        }
                    } else {
                        LemonnInfoCard(label = strings.sizeLabel, value = result.formattedSize)
                        LemonnInfoCard(label = strings.savedTo, value = result.savedLocation)
                        LemonnInfoCard(label = "Output check", value = result.checkLabel)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = appeared,
            enter = fadeIn(tween(320, delayMillis = 80)) + slideInVertically { it / 2 },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (result.textPayload != null && onCopyText != null) {
                    val exportBody = if (isOcrPayload) editablePayload else result.textPayload
                    if (isOcrPayload && (onExportTextPdf != null || onExportTextDocx != null || onExportTextTxt != null)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (onExportTextPdf != null) {
                                LemonnPillButton(
                                    text = "PDF",
                                    onClick = { onExportTextPdf(exportBody, result.outputName) },
                                    containerColor = LemonYellow,
                                    contentColor = LemonInk,
                                    borderColor = LemonInk,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (onExportTextDocx != null) {
                                LemonnPillButton(
                                    text = "DOCX",
                                    onClick = { onExportTextDocx(exportBody, result.outputName) },
                                    containerColor = LemonGreen,
                                    contentColor = LemonInk,
                                    borderColor = LemonInk,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (onExportTextTxt != null) {
                                LemonnPillButton(
                                    text = "TXT",
                                    onClick = { onExportTextTxt(exportBody, result.outputName) },
                                    containerColor = LemonCream,
                                    contentColor = LemonInk,
                                    borderColor = LemonInk,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    LemonnPillButton(
                        text = "Copy result",
                        onClick = { onCopyText(exportBody) },
                        containerColor = if (isOcrPayload) LemonCream else LemonYellow,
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LemonnPillButton(
                            text = "Open file",
                            onClick = onOpen,
                            containerColor = LemonCream,
                            contentColor = LemonInk,
                            borderColor = LemonInk,
                            modifier = Modifier.weight(1f),
                        )
                        if (onRename != null) {
                            LemonnPillButton(
                                text = "Rename",
                                onClick = onRename,
                                containerColor = LemonCream,
                                contentColor = LemonInk,
                                borderColor = LemonInk,
                                modifier = Modifier.weight(1f),
                            )
                        }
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
}
