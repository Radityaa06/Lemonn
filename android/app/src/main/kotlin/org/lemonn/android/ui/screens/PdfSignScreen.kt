// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.size
import org.lemonn.android.data.SavedSignature
import org.lemonn.android.data.SignatureStore
import org.lemonn.android.engine.PdfEngine
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

private fun renderSignatureBitmap(strokes: List<List<Offset>>, padW: Float, padH: Float): Bitmap? {
    if (strokes.isEmpty() || padW <= 1f || padH <= 1f) return null
    val w = 640
    val h = 240
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#1D1D1F")
        strokeWidth = 10f
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    val sx = w / padW
    val sy = h / padH
    for (stroke in strokes) {
        if (stroke.size < 2) continue
        val path = AndroidPath().apply {
            moveTo(stroke.first().x * sx, stroke.first().y * sy)
            for (i in 1 until stroke.size) lineTo(stroke[i].x * sx, stroke[i].y * sy)
        }
        c.drawPath(path, p)
    }
    return bmp
}

@Composable
fun PdfSignScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onSaveSignedPdf: (pageIndex: Int, sigBitmap: Bitmap?, normX: Float, normY: Float, watermark: String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var totalPages by remember { mutableIntStateOf(1) }
    var pageIdx by remember { mutableIntStateOf(0) }
    var watermark by remember { mutableStateOf("") }
    var normX by remember { mutableFloatStateOf(0.56f) }
    var padSizeW by remember { mutableFloatStateOf(320f) }
    var padSizeH by remember { mutableFloatStateOf(150f) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var savedSigs by remember { mutableStateOf(SignatureStore.list(context)) }
    var selectedSavedSig by remember { mutableStateOf<SavedSignature?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            thumbs.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(file.uri) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { PdfEngine.renderThumbnails(context, file.uri, maxPages = 20) }.getOrNull()
        }
        if (loaded != null) {
            totalPages = loaded.first.coerceAtLeast(1)
            thumbs = loaded.second
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        org.lemonn.android.ui.components.LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("E-Sign PDF", style = MaterialTheme.typography.headlineLarge, color = org.lemonn.android.ui.theme.StudioText)
                Text(
                    text = "← Back",
                    style = MaterialTheme.typography.labelLarge,
                    color = org.lemonn.android.ui.theme.StudioText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlass)
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Page preview + switcher
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(1.5.dp, LemonYellow.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumbs.getOrNull(pageIdx)
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF page ${pageIdx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                        )
                    } else {
                        Text("Page ${pageIdx + 1}", style = MaterialTheme.typography.bodyLarge, color = Color(0xFF54504A))
                    }
                }

                if (totalPages > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "◀ Prev",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (pageIdx > 0) LemonYellow else org.lemonn.android.ui.theme.StudioTextMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(org.lemonn.android.ui.theme.StudioGlass)
                                .clickable(enabled = pageIdx > 0) { pageIdx-- }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                        Text(
                            text = "Sign page ${pageIdx + 1} of $totalPages",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = org.lemonn.android.ui.theme.StudioText,
                        )
                        Text(
                            text = "Next ▶",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (pageIdx < totalPages - 1) LemonYellow else org.lemonn.android.ui.theme.StudioTextMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(org.lemonn.android.ui.theme.StudioGlass)
                                .clickable(enabled = pageIdx < totalPages - 1) { pageIdx++ }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                if (savedSigs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saved signatures (tap to reuse)", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            savedSigs.forEach { sig ->
                                val active = selectedSavedSig?.id == sig.id
                                val preview = remember(sig.id) { SignatureStore.loadBitmap(sig) }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(58.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White)
                                        .border(if (active) 2.5.dp else 1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedSavedSig = if (active) null else sig
                                            if (!active) { strokes.clear(); activeStroke = emptyList() }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (preview != null) {
                                        Image(bitmap = preview.asImageBitmap(), contentDescription = sig.label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(48.dp)
                                            .clickable(role = Role.Button) {
                                                SignatureStore.delete(context, sig.id)
                                                if (selectedSavedSig?.id == sig.id) selectedSavedSig = null
                                                savedSigs = SignatureStore.list(context)
                                            },
                                        contentAlignment = Alignment.TopEnd,
                                    ) {
                                        Text(
                                            text = "✕",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = LemonInk,
                                            modifier = Modifier.padding(4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Draw signature", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (strokes.isNotEmpty()) {
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = LemonInk,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(LemonYellow)
                                    .clickable {
                                        renderSignatureBitmap(strokes.toList(), padSizeW, padSizeH)?.let { bmp ->
                                            val saved = SignatureStore.save(context, bmp)
                                            bmp.recycle()
                                            savedSigs = SignatureStore.list(context)
                                            selectedSavedSig = saved
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = org.lemonn.android.ui.theme.StudioText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(org.lemonn.android.ui.theme.StudioGlass)
                                .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                                .clickable { strokes.clear(); activeStroke = emptyList(); selectedSavedSig = null }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                // Finger-draw Signature Pad (crisp white paper surface for clear ink!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(2.dp, LemonYellow.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start -> activeStroke = listOf(start) },
                                onDragEnd = {
                                    if (activeStroke.size > 1) strokes.add(activeStroke)
                                    activeStroke = emptyList()
                                },
                                onDragCancel = { activeStroke = emptyList() },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                            )
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        padSizeW = size.width
                        padSizeH = size.height
                        val strokeStyle = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        fun drawPts(pts: List<Offset>) {
                            if (pts.size < 2) return
                            val p = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(p, color = LemonInk, style = strokeStyle)
                        }
                        strokes.forEach { drawPts(it) }
                        drawPts(activeStroke)
                    }
                    if (strokes.isEmpty() && activeStroke.isEmpty()) {
                        Text(
                            text = "Sign here with your finger",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF54504A),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                // Position presets
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.08f to "Bottom Left", 0.33f to "Center", 0.56f to "Bottom Right").forEach { (xPos, label) ->
                        val active = normX == xPos
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                                .border(1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                                .clickable { normX = xPos },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) LemonInk else org.lemonn.android.ui.theme.StudioText)
                        }
                    }
                }

                OutlinedTextField(
                    value = watermark,
                    onValueChange = { watermark = it },
                    label = { Text("Optional diagonal watermark (e.g. CONFIDENTIAL)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LemonYellow,
                        unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                        focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                        unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                        focusedLabelColor = LemonYellow,
                        unfocusedLabelColor = org.lemonn.android.ui.theme.StudioTextMuted,
                        cursorColor = LemonYellow,
                        focusedContainerColor = org.lemonn.android.ui.theme.StudioGlass,
                        unfocusedContainerColor = org.lemonn.android.ui.theme.StudioGlass,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val canSave = (strokes.isNotEmpty() || selectedSavedSig != null || watermark.isNotBlank()) && !isWorking
            LemonnPillButton(
                text = if (isWorking) "Applying…" else "Stamp & Save PDF",
                onClick = {
                    val sigBmp = selectedSavedSig?.let { SignatureStore.loadBitmap(it) }
                        ?: renderSignatureBitmap(strokes.toList(), padSizeW, padSizeH)
                    onSaveSignedPdf(pageIdx, sigBmp, normX, 0.80f, watermark)
                },
                enabled = canSave,
                containerColor = LemonYellow,
                contentColor = LemonInk,
            )
        }
    }
}
