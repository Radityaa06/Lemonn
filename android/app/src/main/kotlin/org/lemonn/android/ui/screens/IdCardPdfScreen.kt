// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.ImageEngine
import org.lemonn.android.engine.ScanFilter
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.components.LemonnStudioBackdrop
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted
import java.io.File

@Composable
fun IdCardPdfScreen(
    isWorking: Boolean,
    onSavePdf: (front: Bitmap, back: Bitmap?) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var frontRaw by remember { mutableStateOf<Bitmap?>(null) }
    var backRaw by remember { mutableStateOf<Bitmap?>(null) }
    var frontDisplay by remember { mutableStateOf<Bitmap?>(null) }
    var backDisplay by remember { mutableStateOf<Bitmap?>(null) }
    var filter by remember { mutableStateOf(ScanFilter.ENHANCED) }
    var targetSide by remember { mutableStateOf("front") }
    var pendingCamFile by remember { mutableStateOf<File?>(null) }

    // Off-main-thread filtering prevents UI freezes on large camera scans!
    LaunchedEffect(frontRaw, filter) {
        val raw = frontRaw
        val prev = frontDisplay
        frontDisplay = if (raw != null) {
            withContext(Dispatchers.Default) { ImageEngine.applyScanFilter(raw, filter) }
        } else null
        if (prev != null && prev !== frontDisplay && prev !== raw && !prev.isRecycled) prev.recycle()
    }
    LaunchedEffect(backRaw, filter) {
        val raw = backRaw
        val prev = backDisplay
        backDisplay = if (raw != null) {
            withContext(Dispatchers.Default) { ImageEngine.applyScanFilter(raw, filter) }
        } else null
        if (prev != null && prev !== backDisplay && prev !== raw && !prev.isRecycled) prev.recycle()
    }
    DisposableEffect(Unit) {
        onDispose {
            listOf(frontDisplay, backDisplay, frontRaw, backRaw).distinct().forEach { bmp ->
                if (bmp != null && !bmp.isRecycled) bmp.recycle()
            }
        }
    }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingCamFile
        pendingCamFile = null
        if (ok && f != null && f.exists()) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching { ImageEngine.loadBitmap(context, Uri.fromFile(f), maxSide = 2200) }.getOrNull()
                }
                f.delete()
                if (bmp != null) {
                    if (targetSide == "front") frontRaw = bmp else backRaw = bmp
                }
            }
        } else f?.delete()
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching { ImageEngine.loadBitmap(context, uri, maxSide = 2200) }.getOrNull()
            }
            if (bmp != null) {
                if (targetSide == "front") frontRaw = bmp else backRaw = bmp
            }
        }
    }

    fun launchCamera(side: String) {
        targetSide = side
        val file = File(context.cacheDir, "id_${side}_${System.nanoTime()}.jpg")
        pendingCamFile = file
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        camLauncher.launch(uri)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("ID Card PDF", style = MaterialTheme.typography.headlineLarge, color = StudioText)
                Text(
                    text = "← Back",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(StudioGlass)
                        .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanFilter.entries.forEach { f ->
                    val active = f == filter
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else StudioGlass)
                            .border(1.dp, if (active) LemonYellow else StudioBorder, RoundedCornerShape(999.dp))
                            .clickable { filter = f },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(f.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (active) LemonInk else StudioText)
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IdSideCard(
                    title = "Front Side (Required)",
                    bitmap = frontDisplay,
                    onCamera = { launchCamera("front") },
                    onGallery = { targetSide = "front"; pickLauncher.launch("image/*") },
                )
                IdSideCard(
                    title = "Back Side (Optional)",
                    bitmap = backDisplay,
                    onCamera = { launchCamera("back") },
                    onGallery = { targetSide = "back"; pickLauncher.launch("image/*") },
                )
            }

            LemonnPillButton(
                text = if (isWorking) "Building PDF…" else "Save printable A4 PDF",
                onClick = { frontDisplay?.let { onSavePdf(it, backDisplay) } },
                enabled = frontDisplay != null && !isWorking,
                containerColor = LemonYellow,
                contentColor = LemonInk,
            )
        }
    }
}

@Composable
private fun IdSideCard(
    title: String,
    bitmap: Bitmap?,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StudioGlass.copy(alpha = 0.94f))
            .border(1.dp, StudioBorder, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = StudioText)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141518))
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
            } else {
                Text("Add photo for $title", style = MaterialTheme.typography.bodyMedium, color = StudioTextMuted)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LemonnPillButton("Camera", onCamera, containerColor = LemonYellow, contentColor = LemonInk, modifier = Modifier.weight(1f))
            LemonnPillButton("Gallery", onGallery, containerColor = StudioGlassElevated, contentColor = StudioText, borderColor = StudioBorder, modifier = Modifier.weight(1f))
        }
    }
}
