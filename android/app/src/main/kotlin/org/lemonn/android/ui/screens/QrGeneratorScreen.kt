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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lemonn.android.engine.VisionEngine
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

private enum class QrMode(val label: String) {
    TEXT("Text / URL"),
    WIFI("Wi-Fi"),
    UPI("UPI"),
}

@Composable
fun QrGeneratorScreen(
    isWorking: Boolean,
    onSaveQrPng: (payload: String, stem: String) -> Unit,
    onBack: () -> Unit,
) {
    var mode by remember { mutableStateOf(QrMode.TEXT) }
    var textValue by remember { mutableStateOf("https://") }
    var wifiSsid by remember { mutableStateOf("") }
    var wifiPass by remember { mutableStateOf("") }
    var wifiSec by remember { mutableStateOf("WPA") }
    var upiId by remember { mutableStateOf("") }
    var upiName by remember { mutableStateOf("") }
    var upiAmount by remember { mutableStateOf("") }

    val payload = remember(mode, textValue, wifiSsid, wifiPass, wifiSec, upiId, upiName, upiAmount) {
        when (mode) {
            QrMode.TEXT -> textValue.trim()
            QrMode.WIFI -> if (wifiSsid.isBlank()) "" else VisionEngine.buildWifiQrPayload(wifiSsid, wifiPass, wifiSec)
            QrMode.UPI -> if (upiId.isBlank()) "" else VisionEngine.buildUpiQrPayload(upiId, upiName, upiAmount)
        }
    }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(payload) {
        previewBmp = if (payload.isBlank() || payload == "https://") {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { VisionEngine.generateQrBitmap(payload, sizePx = 560) }.getOrNull()
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = LemonYellow,
        unfocusedBorderColor = StudioBorder,
        focusedTextColor = StudioText,
        unfocusedTextColor = StudioText,
        focusedLabelColor = LemonYellow,
        unfocusedLabelColor = StudioTextMuted,
        cursorColor = LemonYellow,
        focusedContainerColor = StudioGlassElevated,
        unfocusedContainerColor = StudioGlassElevated,
    )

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
                Text("QR Maker", style = MaterialTheme.typography.headlineLarge, color = StudioText)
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
                QrMode.entries.forEach { tab ->
                    val active = tab == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else StudioGlass)
                            .border(1.dp, if (active) LemonYellow else StudioBorder, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Tab) { mode = tab },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonInk else StudioText,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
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
                when (mode) {
                    QrMode.TEXT -> {
                        OutlinedTextField(
                            value = textValue,
                            onValueChange = { textValue = it },
                            label = { Text("Link or text") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    QrMode.WIFI -> {
                        OutlinedTextField(
                            value = wifiSsid,
                            onValueChange = { wifiSsid = it },
                            label = { Text("Wi-Fi name (SSID)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = wifiPass,
                            onValueChange = { wifiPass = it },
                            label = { Text("Password") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("WPA", "WEP", "Open").forEach { sec ->
                                val selected = wifiSec.equals(sec, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) LemonYellow else StudioGlassElevated)
                                        .border(1.dp, if (selected) LemonYellow else StudioBorder, RoundedCornerShape(999.dp))
                                        .clickable { wifiSec = sec }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = sec,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) LemonInk else StudioText,
                                    )
                                }
                            }
                        }
                    }
                    QrMode.UPI -> {
                        OutlinedTextField(
                            value = upiId,
                            onValueChange = { upiId = it },
                            label = { Text("UPI ID (e.g. name@upi)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = upiName,
                            onValueChange = { upiName = it },
                            label = { Text("Payee name") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = upiAmount,
                            onValueChange = { upiAmount = it },
                            label = { Text("Amount in INR (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(230.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .border(2.dp, LemonYellow.copy(alpha = 0.7f), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBmp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "QR code preview",
                        modifier = Modifier.fillMaxSize().padding(14.dp),
                    )
                } else {
                    Text(
                        text = "Enter details above\nto preview your QR",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF54504A),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        val stem = when (mode) {
            QrMode.TEXT -> "lemonn_qr"
            QrMode.WIFI -> "wifi_${wifiSsid.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "qr" }}"
            QrMode.UPI -> "upi_${upiName.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "pay" }}"
        }
        LemonnPillButton(
            text = if (isWorking) "Saving…" else "Save QR as PNG",
            onClick = { onSaveQrPng(payload, stem) },
            enabled = previewBmp != null && !isWorking,
            containerColor = LemonYellow,
            contentColor = LemonInk,
        )
        }
    }
}
