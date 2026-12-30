// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import java.io.File

private data class ScannedPage(
    val id: Long,
    val rawBitmap: Bitmap,
    val preview: Bitmap,
    val filter: ScanFilter,
)

@Composable
fun DocumentScanScreen(
    isWorking: Boolean,
    onExportPdf: (pages: List<Bitmap>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<ScannedPage>() }
    var selectedFilter by remember { mutableStateOf(ScanFilter.ENHANCED) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pages.forEach { p ->
                if (!p.preview.isRecycled) p.preview.recycle()
                if (p.rawBitmap !== p.preview && !p.rawBitmap.isRecycled) p.rawBitmap.recycle()
            }
        }
    }

    fun addBitmap(bmp: Bitmap) {
        scope.launch {
            val filtered = withContext(Dispatchers.Default) {
                ImageEngine.applyScanFilter(bmp, selectedFilter)
            }
            pages.add(ScannedPage(System.nanoTime(), bmp, filtered, selectedFilter))
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (ok && file != null && file.exists()) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching { ImageEngine.loadBitmap(context, Uri.fromFile(file), maxSide = 2200) }.getOrNull()
                }
                file.delete()
                if (bmp != null) addBitmap(bmp)
            }
        } else {
            file?.delete()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            uris.forEach { uri ->
                val bmp = withContext(Dispatchers.IO) {
                    runCatching { ImageEngine.loadBitmap(context, uri, maxSide = 2200) }.getOrNull()
                }
                if (bmp != null) {
                    val filtered = withContext(Dispatchers.Default) {
                        ImageEngine.applyScanFilter(bmp, selectedFilter)
                    }
                    pages.add(ScannedPage(System.nanoTime(), bmp, filtered, selectedFilter))
                }
            }
        }
    }

    fun applyFilterToAll(filter: ScanFilter) {
        selectedFilter = filter
        scope.launch {
            val updated = withContext(Dispatchers.Default) {
                pages.map { page ->
                    val next = ImageEngine.applyScanFilter(page.rawBitmap, filter)
                    page.copy(preview = next, filter = filter)
                }
            }
            pages.clear()
            pages.addAll(updated)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        org.lemonn.android.ui.components.LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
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
                Text("Scan Doc", style = MaterialTheme.typography.headlineLarge, color = org.lemonn.android.ui.theme.StudioText)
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

            // Filter selector
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanFilter.entries.forEach { f ->
                    val active = f == selectedFilter
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                            .border(1.dp, if (active) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) { applyFilterToAll(f) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonInk else org.lemonn.android.ui.theme.StudioText,
                        )
                    }
                }
            }

            // Page preview strip or empty drop card
            if (pages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.92f))
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text("No pages yet", style = MaterialTheme.typography.titleLarge, color = org.lemonn.android.ui.theme.StudioText)
                        Text(
                            text = "Snap a page with your camera or pick photos from gallery. Lemonn enhances contrast and builds a crisp offline A4 PDF.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = org.lemonn.android.ui.theme.StudioTextMuted,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF141518))
                            .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = pages.last().preview.asImageBitmap(),
                            contentDescription = "Latest scanned page",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${pages.size} page(s) ready",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = org.lemonn.android.ui.theme.StudioText,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(org.lemonn.android.ui.theme.StudioGlassElevated)
                                    .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                                    .clickable {
                                        val lastIdx = pages.lastIndex
                                        val last = pages[lastIdx]
                                        val m = Matrix().apply { postRotate(90f) }
                                        val rotRaw = Bitmap.createBitmap(last.rawBitmap, 0, 0, last.rawBitmap.width, last.rawBitmap.height, m, true)
                                        val rotPrev = ImageEngine.applyScanFilter(rotRaw, selectedFilter)
                                        pages[lastIdx] = last.copy(rawBitmap = rotRaw, preview = rotPrev)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("↻ Rotate", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = org.lemonn.android.ui.theme.StudioText)
                            }
                            if (pages.size > 1) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(org.lemonn.android.ui.theme.StudioGlassElevated)
                                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                                        .clickable {
                                            val lastIdx = pages.lastIndex
                                            val tmp = pages[lastIdx]
                                            pages[lastIdx] = pages[lastIdx - 1]
                                            pages[lastIdx - 1] = tmp
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("◀ Swap", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = org.lemonn.android.ui.theme.StudioText)
                                }
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                            Box(
                                modifier = Modifier
                                    .size(width = 74.dp, height = 98.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .border(1.5.dp, LemonYellow.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                            ) {
                                Image(
                                    bitmap = page.preview.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(48.dp)
                                        .clickable(role = Role.Button) { pages.removeAt(idx) },
                                    contentAlignment = Alignment.TopEnd,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(3.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(LemonInk),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("✕", style = MaterialTheme.typography.labelMedium, color = LemonYellow)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(3.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(LemonGreen)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text("${idx + 1}", style = MaterialTheme.typography.labelMedium, color = LemonInk)
                                }
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LemonnPillButton(
                    text = "Camera",
                    onClick = {
                        val file = File(context.cacheDir, "scan_${System.nanoTime()}.jpg")
                        pendingCameraFile = file
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        cameraLauncher.launch(uri)
                    },
                    containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
                    contentColor = org.lemonn.android.ui.theme.StudioText,
                    borderColor = org.lemonn.android.ui.theme.StudioBorder,
                    modifier = Modifier.weight(1f),
                )
                LemonnPillButton(
                    text = "Gallery",
                    onClick = { galleryLauncher.launch("image/*") },
                    containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
                    contentColor = org.lemonn.android.ui.theme.StudioText,
                    borderColor = org.lemonn.android.ui.theme.StudioBorder,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            LemonnPillButton(
                text = if (isWorking) "Building PDF…" else "Save PDF (${pages.size} page${if (pages.size == 1) "" else "s"})",
                onClick = { onExportPdf(pages.map { it.preview }) },
                enabled = pages.isNotEmpty() && !isWorking,
                containerColor = LemonYellow,
                contentColor = LemonInk,
            )
        }
    }
}
