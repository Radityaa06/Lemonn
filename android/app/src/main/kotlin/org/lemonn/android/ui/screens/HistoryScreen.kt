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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.LemonnInfoCard
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onClearHistory: () -> Unit,
    onTourAnchor: (TourTarget, Rect) -> Unit = { _, _ -> },
    onSelectTab: (BottomTab) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter {
            it.outputName.lowercase().contains(q) ||
                it.summary.lowercase().contains(q) ||
                it.savedLocation.lowercase().contains(q)
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Clear history?",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                Text(
                    text = "This removes all ${entries.size} saved history entries. Your actual converted files stay on your phone.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClear = false
                        query = ""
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
                    Text(text = "Cancel", style = MaterialTheme.typography.labelLarge, color = LemonInk)
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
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
                    text = "History",
                    style = MaterialTheme.typography.headlineLarge,
                    color = LemonInk,
                )
                if (entries.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium,
                            color = LemonInk,
                        )
                    }
                }
            }
        }

        if (entries.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search history...", color = LemonInkMuted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = LemonCream,
                    unfocusedContainerColor = LemonCream,
                    focusedBorderColor = LemonInk,
                    unfocusedBorderColor = LemonInk.copy(alpha = 0.45f),
                    focusedTextColor = LemonInk,
                    unfocusedTextColor = LemonInk,
                    cursorColor = LemonInk,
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
                                .background(LemonCream)
                                .clickable { onEntryClick(entry) }
                                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.outputName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = LemonInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LemonInkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = { onDeleteEntry(entry.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "✕",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LemonInkMuted,
                                )
                            }
                        }
                    }
                }
            }
        }

        BottomPillNav(
            activeTab = BottomTab.HISTORY,
            onSelectTab = onSelectTab,
        )
    }
}
