// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.DuplicateEngine
import org.lemonn.android.engine.DuplicateGroup
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun DuplicateFinderScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var progressLabel by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableStateOf(0) }
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var hasScanned by remember { mutableStateOf(false) }
    val selectedToDelete = remember { mutableStateListOf<Uri>() }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scanning = true
        progressLabel = "Listing folder…"
        hasScanned = false
        selectedToDelete.clear()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DuplicateEngine.scanTreeForDuplicates(context, treeUri) { done, total ->
                        progressLabel = "Hashing $done of $total…"
                    }
                }.getOrNull()
            }
            scanning = false
            hasScanned = true
            if (result != null) {
                scannedCount = result.first
                groups = result.second
                // Pre-select copies (keep first copy of each duplicate group untouched!)
                result.second.forEach { g ->
                    g.items.drop(1).forEach { selectedToDelete.add(it.uri) }
                }
            } else {
                Toast.makeText(context, "Could not scan folder.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Delete duplicates?", style = MaterialTheme.typography.titleLarge, color = org.lemonn.android.ui.theme.StudioText) },
            text = {
                Text(
                    text = "Permanently delete ${selectedToDelete.size} selected duplicate file(s)? One copy marked [Keep] remains safe.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = org.lemonn.android.ui.theme.StudioTextMuted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        val targets = selectedToDelete.toList()
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) {
                                targets.count { DuplicateEngine.deleteDocument(context, it) }
                            }
                            selectedToDelete.clear()
                            groups = groups.mapNotNull { g ->
                                val remain = g.items.filterNot { it.uri in targets }
                                if (remain.size >= 2) g.copy(items = remain) else null
                            }
                            Toast.makeText(context, "Deleted $deleted duplicate file(s)", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LemonYellow, contentColor = LemonInk),
                ) { Text("Delete", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                }
            },
        )
    }

    val reclaimable = groups.sumOf { it.reclaimableBytes }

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
                Text("Duplicates", style = MaterialTheme.typography.headlineLarge, color = org.lemonn.android.ui.theme.StudioText)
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

            if (hasScanned) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (groups.isEmpty()) LemonGreen.copy(alpha = 0.22f) else org.lemonn.android.ui.theme.StudioGlass)
                        .border(1.dp, if (groups.isEmpty()) LemonGreen else org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Scanned $scannedCount files" + if (scannedCount >= 600) " (max cap)" else "",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = org.lemonn.android.ui.theme.StudioText,
                    )
                    Text(
                        text = if (groups.isEmpty()) "All clean!" else "Save ${formatFileSize(reclaimable)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (groups.isEmpty()) LemonGreen else LemonYellow,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!hasScanned && !scanning) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                                .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(22.dp))
                                .padding(20.dp),
                        ) {
                            Text(
                                text = "Pick any folder (like Downloads or DCIM). Lemonn uses offline SHA-256 hashing to detect exact byte-identical duplicate photos, videos, and PDFs.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = org.lemonn.android.ui.theme.StudioTextMuted,
                            )
                        }
                    }
                }
                if (scanning) {
                    item {
                        Text(progressLabel.ifEmpty { "Hashing folder locally…" }, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = LemonYellow)
                    }
                }
                items(groups, key = { it.sha256 }) { grp ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                            .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(18.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${grp.items.size} copies · ${formatFileSize(grp.sizeBytes)} each",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = LemonYellow,
                        )
                        grp.items.forEachIndexed { idx, item ->
                            val checked = selectedToDelete.contains(item.uri)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedToDelete.remove(item.uri) else selectedToDelete.add(item.uri)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedToDelete.add(item.uri) else selectedToDelete.remove(item.uri)
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = LemonYellow, checkmarkColor = LemonInk, uncheckedColor = org.lemonn.android.ui.theme.StudioTextMuted),
                                )
                                Text(
                                    text = (if (idx == 0) "[Keep] " else "") + item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = org.lemonn.android.ui.theme.StudioText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (selectedToDelete.isNotEmpty()) {
                LemonnPillButton(
                    text = "Delete ${selectedToDelete.size} selected duplicate(s)",
                    onClick = { confirmDelete = true },
                    containerColor = LemonYellow,
                    contentColor = LemonInk,
                )
            }
            LemonnPillButton(
                text = if (scanning) "Scanning…" else "Choose folder to scan",
                onClick = { folderLauncher.launch(null) },
                enabled = !scanning,
                containerColor = if (selectedToDelete.isEmpty()) LemonYellow else org.lemonn.android.ui.theme.StudioGlassElevated,
                contentColor = if (selectedToDelete.isEmpty()) LemonInk else org.lemonn.android.ui.theme.StudioText,
                borderColor = org.lemonn.android.ui.theme.StudioBorder,
            )
        }
    }
}
