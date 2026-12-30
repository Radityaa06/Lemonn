// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
        // Convert — format, resolution, and container changes
        GuideEntry("Convert", "PNG / JPG / WebP / WebP HQ", "Convert photos between lossless PNG, compact JPG, modern WebP, and lossless WebP HQ."),
        GuideEntry("Convert", "BMP", "Uncompressed 24-bit Windows bitmap image for universal compatibility."),
        GuideEntry("Convert", "PDF (from Images)", "Combines one or more images into a clean A4 PDF."),
        GuideEntry("Convert", "To PNG / JPG / WebP (PDF)", "Renders PDF pages into images (multi-page PDFs are saved inside a ZIP)."),
        GuideEntry("Convert", "Long PNG (PDF)", "Stitches up to 8 PDF pages vertically into one scrollable PNG."),
        GuideEntry("Convert", "B&W PDF", "Converts every PDF page to clean grayscale."),
        GuideEntry("Convert", "MP4 / 1080p / 720p / 480p / GIF", "Transcode videos to H.264/AAC MP4 or looping animated GIF89a."),
        GuideEntry("Convert", "M4A / WAV / AIFF / Mono / PCM", "Extract or convert audio: AAC M4A, lossless WAV/AIFF, mono voice WAV, or raw 16-bit PCM."),
        GuideEntry("Convert", "To PDF / TXT / HTML / MD / CSV / YAML", "Convert documents and structured data across PDF, TXT, HTML, Markdown, JSON, CSV, and YAML."),
        GuideEntry("Convert", "ZIP / Unzip / GZIP / Gunzip / TAR / TAR.GZ", "Pack, unpack, and transcode standard archives safely offline."),

        // Tools — edit, clean, enhance, scan, shrink, audit
        GuideEntry("Tools", "Edit Photo / Passport 4×6 Sheet", "Crop (1:1, 4:5, 16:9, Passport 35×45 mm), print 6-up/8-up 4×6\" sheets, resize, brighten, contrast, and watermark."),
        GuideEntry("Tools", "Strip EXIF / No BG / ≤Size", "Remove hidden EXIF metadata, cut out portrait/subject backgrounds offline with Before/After slider, or shrink images to any KB/MB."),
        GuideEntry("Tools", "QR Scanner / QR Maker", "3-pass offline QR decoder (handles dark/inverted prints) and PNG QR generator for URL/Text, Wi-Fi, and UPI."),
        GuideEntry("Tools", "OCR → PDF / DOCX / TXT", "Dual-pass offline OCR with editable text, smart chips (links/emails/phones/amounts), multi-page photos, and PDF/DOCX/TXT export."),
        GuideEntry("Tools", "Camera Scan & ID Card PDF", "Scan multi-page docs (Rotate, Swap, Crisp/B&W filters) or place Front + Back ID cards on one printable A4 PDF."),
        GuideEntry("Tools", "Trim / Video ≤MB / 2× Speed / Mute / Snap", "Exact timeline trimmer (15s, 20s, Custom + Clip Preview), target-MB compressor, 2× speed, mute, rotate, B&W, and PNG snapshot."),
        GuideEntry("Tools", "≤Size / Pages / E-Sign / Merge / Dark PDF", "Compress PDF to any KB/MB, reorder/split/delete pages, draw & save up to 3 reusable signatures, watermark, merge PDFs, or convert PDF → editable DOCX."),
        GuideEntry("Tools", "Audio Trim & Audio Studio", "Waveform trimmer (15s, 20s, Custom + Preview), 15 ms pop-free fades, 50–300% volume boost, normalize, 0.75–2× speed, and reverse."),
        GuideEntry("Tools", "JSON / CSV / YAML Data Studio", "Pretty-print & validate JSON, minify, convert JSON ↔ CSV, and JSON → YAML offline."),
        GuideEntry("Tools", "Lock/Unlock ZIP & Audit", "AES-256 password-protected ZIP encryption/decryption, safe listing (shows encrypted status), and zip-bomb audit."),
        GuideEntry("Tools", "Private Vault & Duplicate Finder", "AES-256-GCM Keystore-encrypted PIN vault with auto-lock, plus SHA-256 folder duplicate cleaner."),

        // Actions & workflow tips
        GuideEntry("Actions", "Instant Search & Languages", "Tap the Search icon on Home to jump to any of 50+ tools. Switch English / తెలుగు / हिन्दी in Settings."),
        GuideEntry("Actions", "SHA-256", "Generates a unique fingerprint to verify a file was not modified."),
        GuideEntry("Actions", "Info", "Shows file type, size, dimensions, page count, duration, and hash preview."),
        GuideEntry("Actions", "Name", "Copies the exact file name to your clipboard."),
        GuideEntry("Actions", "Base64", "Encodes small files (up to 512 KB) into text-safe format for developers."),
        GuideEntry("Actions", "Share", "Opens Android's share sheet to send the file to another app."),
        GuideEntry("Actions", "Open", "Opens the file in another installed app that supports its format."),
        GuideEntry("Actions", "Drag-to-slice & Batch", "Drag your picked file chip up onto any slice. Multi-file picks run in a batch with one progress bar and Cancel."),
        GuideEntry("Actions", "Saved presets", "Save custom actions (like JPG ≤200KB) to appear first as one-tap pills in Android's Share menu."),
        GuideEntry("Actions", "History Select & Repeat", "Share or delete single items, tap Select for multi-share/multi-delete, or open a file to repeat its conversion."),
        GuideEntry("Actions", "GitHub APK updates", "Checks GitHub Releases for newer signed APKs and displays the CGI Lemon updater screen while downloading or installing."),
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

    Box(modifier = Modifier.fillMaxSize()) {
        org.lemonn.android.ui.components.LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                    color = org.lemonn.android.ui.theme.StudioText,
                )
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        color = LemonYellow,
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search PNG, BMP, TAR, OCR...", color = org.lemonn.android.ui.theme.StudioTextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = org.lemonn.android.ui.theme.StudioGlass,
                    unfocusedContainerColor = org.lemonn.android.ui.theme.StudioGlass,
                    focusedBorderColor = LemonYellow,
                    unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                    focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                    unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                    cursorColor = LemonYellow,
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
                                .background(org.lemonn.android.ui.theme.StudioGlass)
                                .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                        ) {
                            Text(
                                text = "No matching formats",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = org.lemonn.android.ui.theme.StudioText,
                            )
                            Text(
                                text = "Try searching PNG, PDF, BMP, AIFF, TAR, QR, or SHA-256.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = org.lemonn.android.ui.theme.StudioTextMuted,
                            )
                        }
                    }
                } else {
                    grouped.forEach { (section, items) ->
                        item(key = "header_$section") {
                            Text(
                                text = section,
                                style = MaterialTheme.typography.titleLarge,
                                color = LemonYellow,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                            )
                        }
                        items(items, key = { "${it.section}_${it.name}" }) { entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.92f))
                                    .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = org.lemonn.android.ui.theme.StudioText,
                                )
                                Text(
                                    text = entry.note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = org.lemonn.android.ui.theme.StudioTextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
