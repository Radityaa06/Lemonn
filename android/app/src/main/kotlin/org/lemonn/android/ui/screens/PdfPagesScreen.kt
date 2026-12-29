// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.PdfEngine
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

private data class PdfPageItem(
    val originalIndex: Int,
    val bitmap: Bitmap,
)

@Composable
fun PdfPagesScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onSaveOrderedPdf: (List<Int>, String) -> Unit,
    onSplitAllToZip: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var totalPageCount by remember { mutableStateOf(0) }
    var pages by remember { mutableStateOf<List<PdfPageItem>>(emptyList()) }
    var selectedOriginalIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }

    LaunchedEffect(file.uri) {
        loading = true
        loadError = null
        runCatching {
            withContext(Dispatchers.IO) {
                PdfEngine.renderThumbnails(context, file.uri, maxPages = 40)
            }
        }.onSuccess { (total, thumbs) ->
            totalPageCount = total
            pages = thumbs.mapIndexed { idx, bmp -> PdfPageItem(idx, bmp) }
            selectedOriginalIndices = emptySet()
            loading = false
        }.onFailure { err ->
            loadError = err.message ?: "Could not load PDF pages."
            loading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pages.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PDF pages",
                    style = MaterialTheme.typography.headlineLarge,
                    color = LemonInk,
                )
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LemonInkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Back", style = MaterialTheme.typography.labelLarge, color = LemonInk)
            }
        }

        if (totalPageCount > pages.size && !loading) {
            Text(
                text = "Showing first ${pages.size} of $totalPageCount pages.",
                style = MaterialTheme.typography.bodyMedium,
                color = LemonInk,
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(
                    color = LemonInk,
                    modifier = Modifier.align(Alignment.Center),
                )
                loadError != null -> Text(
                    text = loadError ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(pages, key = { _, item -> item.originalIndex }) { position, item ->
                        val isSelected = item.originalIndex in selectedOriginalIndices
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(LemonCream)
                                .border(
                                    width = if (isSelected) 3.dp else 1.5.dp,
                                    color = if (isSelected) LemonGreen else LemonInk.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable {
                                    selectedOriginalIndices = if (isSelected) {
                                        selectedOriginalIndices - item.originalIndex
                                    } else {
                                        selectedOriginalIndices + item.originalIndex
                                    }
                                }
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.75f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White),
                            ) {
                                Image(
                                    bitmap = item.bitmap.asImageBitmap(),
                                    contentDescription = "Page ${item.originalIndex + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) LemonGreen else LemonInk.copy(alpha = 0.72f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (isSelected) "✓" else "${item.originalIndex + 1}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) LemonInk else LemonCream,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        if (position > 0) {
                                            val next = pages.toMutableList()
                                            val tmp = next[position - 1]
                                            next[position - 1] = next[position]
                                            next[position] = tmp
                                            pages = next
                                        }
                                    },
                                    enabled = position > 0 && !isWorking,
                                    modifier = Modifier.heightIn(min = 40.dp),
                                ) {
                                    Text("←", style = MaterialTheme.typography.titleMedium, color = LemonInk)
                                }
                                Text(
                                    text = "Pos ${position + 1}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = LemonInkMuted,
                                )
                                TextButton(
                                    onClick = {
                                        if (position < pages.lastIndex) {
                                            val next = pages.toMutableList()
                                            val tmp = next[position + 1]
                                            next[position + 1] = next[position]
                                            next[position] = tmp
                                            pages = next
                                        }
                                    },
                                    enabled = position < pages.lastIndex && !isWorking,
                                    modifier = Modifier.heightIn(min = 40.dp),
                                ) {
                                    Text("→", style = MaterialTheme.typography.titleMedium, color = LemonInk)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom actions: Extract, Delete, Split ZIP, Save order
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val chosen = pages.map { it.originalIndex }.filter { it in selectedOriginalIndices }
                    if (chosen.isNotEmpty()) onSaveOrderedPdf(chosen, "Extracted ${chosen.size} pages")
                },
                enabled = selectedOriginalIndices.isNotEmpty() && !isWorking,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LemonInk, contentColor = LemonCream),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Extract", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = {
                    val remaining = pages.map { it.originalIndex }.filterNot { it in selectedOriginalIndices }
                    if (remaining.isNotEmpty()) onSaveOrderedPdf(remaining, "Deleted ${selectedOriginalIndices.size} pages")
                },
                enabled = selectedOriginalIndices.isNotEmpty() && selectedOriginalIndices.size < pages.size && !isWorking,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB42318), contentColor = Color.White),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Delete", style = MaterialTheme.typography.labelLarge)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onSplitAllToZip,
                enabled = pages.isNotEmpty() && !isWorking,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LemonCream, contentColor = LemonInk),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Split ZIP", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = {
                    onSaveOrderedPdf(pages.map { it.originalIndex }, "Reordered PDF")
                },
                enabled = pages.isNotEmpty() && !isWorking,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LemonGreen, contentColor = LemonInk),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(if (isWorking) "Working..." else "Save order", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
