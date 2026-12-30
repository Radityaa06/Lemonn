// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetSizeDialog(
    title: String,
    initialBytes: Long = 200L * 1024L,
    isVideo: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (targetBytes: Long, saveAsPreset: Boolean) -> Unit,
) {
    var isMb by remember { mutableStateOf(initialBytes >= 1024L * 1024L) }
    var textValue by remember {
        mutableStateOf(
            if (initialBytes >= 1024L * 1024L) {
                (initialBytes / (1024L * 1024L)).coerceAtLeast(1L).toString()
            } else {
                (initialBytes / 1024L).coerceAtLeast(10L).toString()
            },
        )
    }
    var savePreset by remember { mutableStateOf(false) }

    val numeric = textValue.trim().toDoubleOrNull()
    val computedBytes: Long? = numeric?.let { v ->
        val raw = if (isMb) (v * 1024.0 * 1024.0).toLong() else (v * 1024.0).toLong()
        raw.takeIf { it in (10L * 1024L)..(100L * 1024L * 1024L) }
    }

    val quickChips = if (isVideo) {
        listOf(
            "8 MB" to (8L to true),
            "16 MB" to (16L to true),
            "25 MB" to (25L to true),
            "50 MB" to (50L to true),
            "100 MB" to (100L to true),
        )
    } else {
        listOf(
            "50 KB" to (50L to false),
            "100 KB" to (100L to false),
            "200 KB" to (200L to false),
            "500 KB" to (500L to false),
            "1 MB" to (1L to true),
            "2 MB" to (2L to true),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = org.lemonn.android.ui.theme.StudioText,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Pick a preset or enter any size from 10 KB to 100 MB.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = org.lemonn.android.ui.theme.StudioTextMuted,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickChips.forEach { (label, pair) ->
                        val (amt, mb) = pair
                        val selected = isMb == mb && textValue == amt.toString()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                                .border(1.dp, if (selected) LemonYellow else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    isMb = mb
                                    textValue = amt.toString()
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) LemonInk else org.lemonn.android.ui.theme.StudioText,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = textValue,
                        onValueChange = { next ->
                            if (next.length <= 6 && next.all { it.isDigit() || it == '.' }) {
                                textValue = next
                            }
                        },
                        singleLine = true,
                        label = { Text("Target size") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LemonYellow,
                            unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                            focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            focusedLabelColor = LemonYellow,
                            unfocusedLabelColor = org.lemonn.android.ui.theme.StudioTextMuted,
                            cursorColor = LemonYellow,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(12.dp)),
                    ) {
                        listOf(false to "KB", true to "MB").forEach { (mbFlag, unit) ->
                            Box(
                                modifier = Modifier
                                    .background(if (isMb == mbFlag) LemonYellow else org.lemonn.android.ui.theme.StudioGlass)
                                    .clickable { isMb = mbFlag }
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                            ) {
                                Text(
                                    text = unit,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isMb == mbFlag) LemonInk else org.lemonn.android.ui.theme.StudioText,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (savePreset) LemonGreen.copy(alpha = 0.2f) else org.lemonn.android.ui.theme.StudioGlass)
                        .border(1.dp, if (savePreset) LemonGreen else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(12.dp))
                        .clickable { savePreset = !savePreset }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Save as preset for Share menu",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = org.lemonn.android.ui.theme.StudioText,
                    )
                    Text(
                        text = if (savePreset) "✓" else "○",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (savePreset) LemonGreen else org.lemonn.android.ui.theme.StudioTextMuted,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bytes = computedBytes ?: return@Button
                    onConfirm(bytes, savePreset)
                },
                enabled = computedBytes != null,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LemonYellow,
                    contentColor = LemonInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = "Compress", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = "Cancel", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
            }
        },
    )
}
