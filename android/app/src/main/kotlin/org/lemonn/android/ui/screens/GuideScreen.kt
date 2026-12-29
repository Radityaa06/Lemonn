// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

data class GuideEntry(
    val section: String,
    val name: String,
    val note: String,
)

object GuideCatalog {
    val entries: List<GuideEntry> = listOf(
        // Convert
        GuideEntry("Convert", "PNG", "Lossless image. Best for screenshots, graphics, text, and transparency."),
        GuideEntry("Convert", "JPG", "Smaller photo file. Best for camera shots and sharing (no transparency)."),
        GuideEntry("Convert", "WebP", "Modern compact image format built for web pages and apps."),
        GuideEntry("Convert", "PDF", "Fixed-layout document that looks identical on any phone or printer."),
        GuideEntry("Convert", "To PNG / To JPG", "Turns PDF pages into images (multi-page PDFs are saved inside a ZIP)."),
        GuideEntry("Convert", "B&W PDF", "Converts every PDF page to clean grayscale for smaller size or printing."),
        GuideEntry("Convert", "Compress PDF", "Re-encodes PDF pages into a smaller file for portals and messaging."),
        GuideEntry("Convert", "Rotate PDF", "Rotates every page of a scanned PDF 90° clockwise."),
        GuideEntry("Convert", "ZIP / Unzip", "Compresses files into a ZIP or extracts ZIP archives safely."),
        GuideEntry("Convert", "List ZIP", "Inspects the files and sizes inside a ZIP without extracting."),
        GuideEntry("Convert", "MP4", "Universal video format compatible with nearly every phone and app."),
        GuideEntry("Convert", "480p / 720p / 1080p", "Resizes video height for compact sharing or crisp Full HD playback."),
        GuideEntry("Convert", "Trim 15s", "Cuts the first 15 seconds of a video for quick clips and statuses."),
        GuideEntry("Convert", "M4A", "Compact AAC audio file extracted from video or converted from audio."),
        GuideEntry("Convert", "WAV", "Uncompressed lossless 16-bit PCM audio encoded on device."),
        GuideEntry("Convert", "Trim 30s", "Cuts the first 30 seconds of audio for ringtones or voice clips."),
        GuideEntry("Convert", "To PDF (Text)", "Turns plain text or Markdown notes into a shareable A4 PDF."),
        GuideEntry("Convert", "To TXT / To HTML", "Cleans HTML/Markdown into plain text or builds a styled web page."),
        GuideEntry("Convert", "Text / Stats", "Extracts readable text or counts words, lines, characters, and read time."),

        // Tools
        GuideEntry("Tools", "Strip EXIF", "Removes hidden camera model, GPS location, and timestamp data from photos."),
        GuideEntry("Tools", "QR", "Scans and decodes QR codes completely offline using bundled models."),
        GuideEntry("Tools", "OCR", "Reads and extracts selectable text from images directly on your phone."),
        GuideEntry("Tools", "Gray", "Turns color images into classic black-and-white grayscale."),
        GuideEntry("Tools", "Rotate 90°", "Rotates an image clockwise by 90 degrees."),
        GuideEntry("Tools", "≤200KB", "Compresses a photo to JPG under 200 KB for strict upload forms."),
        GuideEntry("Tools", "Mute", "Removes the audio track from a video while keeping the video."),
        GuideEntry("Tools", "Snap", "Captures a crisp single PNG frame from a video."),

        // Actions
        GuideEntry("Actions", "SHA-256", "Generates a unique fingerprint to verify a file was not modified."),
        GuideEntry("Actions", "Info", "Shows file type, size, dimensions, page count, duration, and hash preview."),
        GuideEntry("Actions", "Name", "Copies the exact file name to your clipboard."),
        GuideEntry("Actions", "Base64", "Encodes small files (up to 512 KB) into text-safe format for developers."),
        GuideEntry("Actions", "Share", "Opens Android's share sheet to send the file to another app."),
        GuideEntry("Actions", "Open", "Opens the file in another installed app that supports its format."),
    )

    val sections: List<String> = listOf("Convert", "Tools", "Actions")
}

@Composable
fun GuideScreen(
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) GuideCatalog.entries
        else GuideCatalog.entries.filter {
            it.name.lowercase().contains(q) ||
                it.note.lowercase().contains(q) ||
                it.section.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LemonYellow)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Format guide",
                style = MaterialTheme.typography.headlineLarge,
                color = LemonInk,
            )
            TextButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelLarge,
                    color = LemonInk,
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search PNG, ZIP, OCR...", color = LemonInkMuted) },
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

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val grouped = GuideCatalog.sections.mapNotNull { sec ->
                val list = filtered.filter { it.section == sec }
                if (list.isEmpty()) null else sec to list
            }
            if (grouped.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(LemonCream)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "No matching formats",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = LemonInk,
                        )
                        Text(
                            text = "Try searching PNG, PDF, ZIP, MP4, QR, or SHA-256.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LemonInkMuted,
                        )
                    }
                }
            } else {
                grouped.forEach { (section, items) ->
                    item(key = "header_$section") {
                        Text(
                            text = section,
                            style = MaterialTheme.typography.titleLarge,
                            color = LemonInk,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        )
                    }
                    items(items, key = { "${it.section}_${it.name}" }) { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(LemonCream)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = LemonInk,
                            )
                            Text(
                                text = entry.note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LemonInkMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}
