// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.LemonnInfoCard
import org.lemonn.android.ui.components.LemonnStudioBackdrop
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DeleteIconTint = Color(0xFFEF4444)

private fun formatHistoryTimestamp(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
    }.getOrDefault("")
}

@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    onEntryClick: (HistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onDeleteEntries: (Set<String>) -> Unit = { ids -> ids.forEach(onDeleteEntry) },
    onShareEntries: (List<HistoryEntry>) -> Unit = {},
    onClearHistory: () -> Unit,
    onTourAnchor: (TourTarget, Rect) -> Unit = { _, _ -> },
    onSelectTab: (BottomTab) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteSelected by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) { visible = true }

    // Drop any IDs that no longer exist if entries change externally.
    LaunchedEffect(entries) {
        val validIds = entries.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(validIds)
        if (entries.isEmpty()) selectMode = false
    }

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter {
            it.outputName.lowercase().contains(q) ||
                it.summary.lowercase().contains(q) ||
                it.savedLocation.lowercase().contains(q)
        }
    }

    val selectedEntries = remember(entries, selectedIds) {
        entries.filter { it.id in selectedIds }
    }
    val shareableSelected = remember(selectedEntries) {
        selectedEntries.filter { !it.outputUriString.isNullOrBlank() }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = StudioGlassElevated,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Clear history?",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioText,
                )
            },
            text = {
                Text(
                    text = "This removes all ${entries.size} saved history entries. Your actual converted files stay on your phone.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = StudioTextMuted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClear = false
                        query = ""
                        selectMode = false
                        selectedIds = emptySet()
                        onClearHistory()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = "Clear all", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClear = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = "Cancel", style = MaterialTheme.typography.labelLarge, color = StudioText)
                }
            },
        )
    }

    if (confirmDeleteSelected) {
        AlertDialog(
            onDismissRequest = { confirmDeleteSelected = false },
            containerColor = StudioGlassElevated,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Delete ${selectedIds.size} item(s)?",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioText,
                )
            },
            text = {
                Text(
                    text = "This removes the selected entries from History. Your converted files remain saved on your phone.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = StudioTextMuted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteSelected = false
                        val toDelete = selectedIds
                        selectedIds = emptySet()
                        selectMode = false
                        onDeleteEntries(toDelete)
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DeleteIconTint,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = "Delete", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDeleteSelected = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = "Cancel", style = MaterialTheme.typography.labelLarge, color = StudioText)
                }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(220)) + slideInVertically { -it / 2 },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (selectMode) "${selectedIds.size} selected" else "History",
                        style = MaterialTheme.typography.headlineLarge,
                        color = StudioText,
                    )
                if (entries.isNotEmpty()) {
                    if (selectMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val allFilteredSelected = filtered.isNotEmpty() && filtered.all { it.id in selectedIds }
                            TextButton(
                                onClick = {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                    selectedIds = if (allFilteredSelected) {
                                        selectedIds - filtered.map { it.id }.toSet()
                                    } else {
                                        selectedIds + filtered.map { it.id }.toSet()
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = if (allFilteredSelected) "None" else "All",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioText,
                                )
                            }
                            TextButton(
                                onClick = {
                                    selectMode = false
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "Done",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = LemonYellow,
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                    selectMode = true
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "Select",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = LemonYellow,
                                )
                            }
                            TextButton(
                                onClick = { confirmClear = true },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (entries.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search history...", color = StudioTextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = StudioGlass,
                    unfocusedContainerColor = StudioGlass,
                    focusedBorderColor = LemonYellow,
                    unfocusedBorderColor = StudioBorder,
                    focusedTextColor = StudioText,
                    unfocusedTextColor = StudioText,
                    cursorColor = LemonYellow,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        AnimatedContent(
            targetState = when {
                entries.isEmpty() -> 0
                filtered.isEmpty() -> 1
                else -> 2
            },
            modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
            label = "historyContent",
        ) { state ->
            when (state) {
                0 -> Column {
                    LemonnInfoCard(
                        label = "No conversions yet",
                        value = "Stored locally",
                        modifier = Modifier.tourAnchor(TourTarget.HISTORY_AREA, onTourAnchor),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
                1 -> Column {
                    LemonnInfoCard(
                        label = "No matches",
                        value = "Try another word",
                        modifier = Modifier.tourAnchor(TourTarget.HISTORY_AREA, onTourAnchor),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
                else -> LazyColumn(
                    modifier = Modifier.tourAnchor(TourTarget.HISTORY_AREA, onTourAnchor),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        val isSelected = entry.id in selectedIds
                        val meta = buildList {
                            add(entry.summary)
                            if (entry.sizeBytes > 0L) add(formatFileSize(entry.sizeBytes))
                            val ts = formatHistoryTimestamp(entry.timestampMillis)
                            if (ts.isNotEmpty()) add(ts)
                        }.joinToString(" · ")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selectMode && isSelected) LemonGreen.copy(alpha = 0.2f) else StudioGlass.copy(alpha = 0.92f),
                                )
                                .border(
                                    width = if (selectMode && isSelected) 1.5.dp else 1.dp,
                                    color = if (selectMode && isSelected) LemonGreen else StudioBorder,
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable {
                                    if (selectMode) {
                                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                        selectedIds = if (isSelected) selectedIds - entry.id else selectedIds + entry.id
                                    } else {
                                        onEntryClick(entry)
                                    }
                                }
                                .padding(
                                    start = if (selectMode) 12.dp else 16.dp,
                                    end = if (selectMode) 16.dp else 4.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (selectMode) {
                                SelectCircleIndicator(selected = isSelected)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.outputName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = StudioText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!selectMode) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!entry.outputUriString.isNullOrBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button) { onShareEntries(listOf(entry)) }
                                                .semantics {
                                                    contentDescription = "Share ${entry.outputName}"
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            ShareArrowIcon(
                                                tint = LemonYellow,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onDeleteEntry(entry.id) }
                                            .semantics {
                                                contentDescription = "Delete ${entry.outputName} from history"
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TrashIcon(
                                            tint = DeleteIconTint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectMode,
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(120)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        onShareEntries(shareableSelected)
                        selectMode = false
                        selectedIds = emptySet()
                    },
                    enabled = shareableSelected.isNotEmpty(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                        disabledContainerColor = StudioGlass,
                        disabledContentColor = StudioTextMuted,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        text = if (shareableSelected.isEmpty()) "Share" else "Share (${shareableSelected.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = { confirmDeleteSelected = true },
                    enabled = selectedIds.isNotEmpty(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DeleteIconTint,
                        contentColor = Color.White,
                        disabledContainerColor = StudioGlass,
                        disabledContentColor = StudioTextMuted,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        text = if (selectedIds.isEmpty()) "Delete" else "Delete (${selectedIds.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        BottomPillNav(
            activeTab = BottomTab.HISTORY,
            onSelectTab = onSelectTab,
        )
        }
    }
}

@Composable
private fun SelectCircleIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (selected) LemonGreen else StudioGlassElevated)
            .border(1.5.dp, if (selected) LemonGreen else StudioBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.78f)
                    lineTo(size.width * 0.84f, size.height * 0.24f)
                }
                drawPath(
                    path = p,
                    color = LemonInk,
                    style = Stroke(
                        width = size.width * 0.18f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TrashIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Top handle
        drawLine(
            color = tint,
            start = Offset(w * 0.36f, h * 0.16f),
            end = Offset(w * 0.64f, h * 0.16f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
        // Lid bar
        drawLine(
            color = tint,
            start = Offset(w * 0.16f, h * 0.27f),
            end = Offset(w * 0.84f, h * 0.27f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
        // Can body
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.27f),
            size = Size(w * 0.52f, h * 0.59f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            style = stroke,
        )
        // Inner vertical lines
        drawLine(
            color = tint,
            start = Offset(w * 0.42f, h * 0.44f),
            end = Offset(w * 0.42f, h * 0.72f),
            strokeWidth = stroke.width * 0.85f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.58f, h * 0.44f),
            end = Offset(w * 0.58f, h * 0.72f),
            strokeWidth = stroke.width * 0.85f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun ShareArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Up arrow
        drawLine(tint, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.62f), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.30f, h * 0.34f), Offset(w * 0.50f, h * 0.14f), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.70f, h * 0.34f), Offset(w * 0.50f, h * 0.14f), stroke.width, StrokeCap.Round)
        // Tray
        val tray = Path().apply {
            moveTo(w * 0.18f, h * 0.56f)
            lineTo(w * 0.18f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.56f)
        }
        drawPath(tray, color = tint, style = stroke)
    }
}
