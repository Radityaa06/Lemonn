// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.CropPreset
import org.lemonn.android.engine.ImageEngine
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.components.BeforeAfterSlider
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun PhotoEditScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onSave: (crop: CropPreset, scalePct: Int, brightness: Float, contrast: Float, watermark: String, asPng: Boolean) -> Unit,
    onSavePassportSheet: (copies: Int, brightness: Float, contrast: Float) -> Unit = { _, _, _ -> },
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var cropPreset by remember { mutableStateOf(CropPreset.ORIGINAL) }
    var scalePct by remember { mutableFloatStateOf(100f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var watermark by remember { mutableStateOf("") }
    var asPng by remember { mutableStateOf(false) }

    var basePreview by remember(file.uri) { mutableStateOf<Bitmap?>(null) }
    var livePreview by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.uri) {
        basePreview = withContext(Dispatchers.IO) {
            runCatching {
                val full = ImageEngine.loadBitmap(context, file.uri)
                val maxS = 900f
                val s = minOf(1f, maxS / maxOf(full.width, full.height).toFloat())
                if (s < 1f) {
                    Bitmap.createScaledBitmap(full, (full.width * s).toInt().coerceAtLeast(1), (full.height * s).toInt().coerceAtLeast(1), true)
                } else full
            }.getOrNull()
        }
    }

    LaunchedEffect(basePreview, cropPreset, brightness, contrast, watermark) {
        val base = basePreview ?: return@LaunchedEffect
        delay(45) // throttle slider scrub so we don't allocate hundreds of bitmaps per second
        val prev = livePreview
        val next = withContext(Dispatchers.Default) {
            runCatching {
                ImageEngine.applyPhotoEdits(base, cropPreset, scalePercent = 100, brightness = brightness, contrast = contrast, watermarkText = watermark)
            }.getOrNull()
        }
        livePreview = next
        if (prev != null && prev !== base && prev !== next && !prev.isRecycled) prev.recycle()
    }

    DisposableEffect(Unit) {
        onDispose {
            livePreview?.let { if (it !== basePreview && !it.isRecycled) it.recycle() }
            basePreview?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Edit Photo", style = MaterialTheme.typography.headlineLarge, color = LemonInk)
            Text(
                text = "← Back",
                style = MaterialTheme.typography.labelLarge,
                color = LemonInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LemonCream)
                    .border(1.5.dp, LemonInk, RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            val before = basePreview
            val after = livePreview ?: basePreview
            if (before != null && after != null) {
                BeforeAfterSlider(
                    beforeBitmap = before,
                    afterBitmap = after,
                    beforeLabel = "Original",
                    afterLabel = "Edited",
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("Loading preview…", style = MaterialTheme.typography.bodyMedium, color = LemonInkMuted)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Crop & Aspect", style = MaterialTheme.typography.labelLarge, color = LemonInk)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CropPreset.entries.forEach { preset ->
                    val active = preset == cropPreset
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonInk else LemonCream)
                            .border(1.5.dp, LemonInk, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) { cropPreset = preset }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonYellow else LemonInk,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(LemonCream)
                    .border(1.5.dp, LemonInk.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (cropPreset.fixedW == null) {
                    Text("Resize: ${scalePct.toInt()}%", style = MaterialTheme.typography.labelMedium, color = LemonInk)
                    Slider(
                        value = scalePct,
                        onValueChange = { scalePct = it },
                        valueRange = 25f..150f,
                        colors = SliderDefaults.colors(thumbColor = LemonInk, activeTrackColor = LemonInk),
                    )
                } else {
                    Text(
                        text = "Passport size locked: ${cropPreset.fixedW}×${cropPreset.fixedH} px (35×45 mm @ 300 DPI)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LemonInk,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LemonnPillButton(
                            text = "4×6 Sheet (6-up)",
                            onClick = { onSavePassportSheet(6, brightness, contrast) },
                            enabled = !isWorking,
                            containerColor = LemonYellow,
                            contentColor = LemonInk,
                            borderColor = LemonInk,
                            modifier = Modifier.weight(1f),
                        )
                        LemonnPillButton(
                            text = "4×6 Sheet (8-up)",
                            onClick = { onSavePassportSheet(8, brightness, contrast) },
                            enabled = !isWorking,
                            containerColor = LemonYellow,
                            contentColor = LemonInk,
                            borderColor = LemonInk,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text("Brightness: ${brightness.toInt()}", style = MaterialTheme.typography.labelMedium, color = LemonInk)
                Slider(
                    value = brightness,
                    onValueChange = { brightness = it },
                    valueRange = -60f..60f,
                    colors = SliderDefaults.colors(thumbColor = LemonInk, activeTrackColor = LemonInk),
                )
                Text("Contrast: ${String.format(java.util.Locale.US, "%.2f", contrast)}×", style = MaterialTheme.typography.labelMedium, color = LemonInk)
                Slider(
                    value = contrast,
                    onValueChange = { contrast = it },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = LemonInk, activeTrackColor = LemonInk),
                )
            }

            OutlinedTextField(
                value = watermark,
                onValueChange = { watermark = it },
                label = { Text("Watermark text (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LemonInk,
                    unfocusedBorderColor = LemonInk.copy(alpha = 0.35f),
                    focusedTextColor = LemonInk,
                    unfocusedTextColor = LemonInk,
                    cursorColor = LemonInk,
                    focusedContainerColor = LemonCream,
                    unfocusedContainerColor = LemonCream,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "JPG", true to "PNG").forEach { (pngFlag, label) ->
                    val active = asPng == pngFlag
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonInk else LemonCream)
                            .border(1.5.dp, LemonInk, RoundedCornerShape(999.dp))
                            .clickable { asPng = pngFlag },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) LemonYellow else LemonInk)
                    }
                }
            }
        }

        LemonnPillButton(
            text = if (isWorking) "Saving…" else "Save edited photo",
            onClick = { onSave(cropPreset, scalePct.toInt(), brightness, contrast, watermark, asPng) },
            enabled = !isWorking,
            containerColor = LemonInk,
            contentColor = LemonYellow,
            borderColor = LemonInk,
        )
    }
}
