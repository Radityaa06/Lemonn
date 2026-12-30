// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lemonn.android.model.SearchableTool
import org.lemonn.android.model.ToolSearchCatalog
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.LocalLemonnStrings

fun filterTools(query: String): List<SearchableTool> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return ToolSearchCatalog.all
    return ToolSearchCatalog.all.filter { tool ->
        tool.title.lowercase().contains(q) ||
            tool.subtitle.lowercase().contains(q) ||
            tool.category.lowercase().contains(q) ||
            tool.keywords.lowercase().contains(q)
    }
}

@Composable
fun ToolSearchDialog(
    onDismiss: () -> Unit,
    onSelectTool: (SearchableTool) -> Unit,
) {
    val strings = LocalLemonnStrings.current
    var query by remember { mutableStateOf("") }
    val results = remember(query) { filterTools(query) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = strings.searchTools,
                style = MaterialTheme.typography.titleLarge,
                color = org.lemonn.android.ui.theme.StudioText,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = strings.searchPlaceholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = org.lemonn.android.ui.theme.StudioTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LemonYellow,
                        unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                        focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                        unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                        cursorColor = LemonYellow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (results.isEmpty()) {
                    Text(
                        text = "No matching tools. Try PNG, PDF, OCR, QR, Trim, or ZIP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = org.lemonn.android.ui.theme.StudioTextMuted,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(results, key = { "${it.action.name}_${it.title}" }) { tool ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(org.lemonn.android.ui.theme.StudioGlass)
                                    .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Button) { onSelectTool(tool) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = tool.title,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = org.lemonn.android.ui.theme.StudioText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tool.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = org.lemonn.android.ui.theme.StudioTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = tool.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LemonYellow,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Close", style = MaterialTheme.typography.labelLarge, color = LemonYellow)
            }
        },
    )
}
