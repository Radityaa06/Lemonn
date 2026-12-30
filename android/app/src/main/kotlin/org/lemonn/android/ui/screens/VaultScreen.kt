// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lemonn.android.data.VaultFile
import org.lemonn.android.data.VaultManager
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.saf.SafHelper
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun VaultScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPin by remember { mutableStateOf(VaultManager.hasPin(context)) }
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var lockoutSec by remember { mutableIntStateOf(VaultManager.remainingLockoutSeconds(context)) }
    var files by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    // Auto-lock & wipe decrypted temp cache whenever the user leaves the Vault or backgrounds the app.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                unlocked = false
                VaultManager.wipeTempOpenCache(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            VaultManager.wipeTempOpenCache(context)
        }
    }

    LaunchedEffect(lockoutSec) {
        if (lockoutSec > 0) {
            delay(1000)
            lockoutSec = VaultManager.remainingLockoutSeconds(context)
        }
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Original removed from Gallery & Files!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Encrypted copy is in Vault. Original was kept.", Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            var added = 0
            var deletedOriginals = 0
            var failed = 0
            val needsDeleteConsent = mutableListOf<Uri>()
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    val info = SafHelper.inspectUri(context, uri)
                    val imported = runCatching { VaultManager.importFile(context, uri, info.displayName) }
                        .onFailure { failed++ }
                        .getOrNull()
                    if (imported != null) {
                        added++
                        // Permanently remove the original from Downloads / Gallery / File Manager
                        val removed = OutputWriter.tryDeleteOriginal(context, uri)
                        if (removed) {
                            deletedOriginals++
                        } else if (uri.authority?.contains("media") == true) {
                            needsDeleteConsent += uri
                        }
                    }
                }
            }
            files = VaultManager.listFiles(context)
            busy = false
            if (needsDeleteConsent.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val pi = MediaStore.createDeleteRequest(context.contentResolver, needsDeleteConsent)
                    deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                }.onFailure {
                    Toast.makeText(context, "Locked $added file(s). Delete original from Gallery to hide.", Toast.LENGTH_LONG).show()
                }
            } else {
                val msg = when {
                    failed > 0 -> "Moved $added, failed $failed (max 40 MB/file)"
                    deletedOriginals == added -> "Moved $added file(s) to Vault & removed original(s)"
                    else -> "Locked $added file(s) in Vault. Delete original manually if still shown."
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showChangePinDialog) {
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false; newPinInput = "" },
            containerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Change Vault PIN", style = MaterialTheme.typography.titleLarge, color = org.lemonn.android.ui.theme.StudioText) },
            text = {
                OutlinedTextField(
                    value = newPinInput,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) newPinInput = it },
                    label = { Text("New 4–8 digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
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
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        VaultManager.setPin(context, newPinInput)
                        showChangePinDialog = false
                        newPinInput = ""
                        Toast.makeText(context, "Vault PIN updated", Toast.LENGTH_SHORT).show()
                    },
                    enabled = newPinInput.length >= 4,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LemonYellow, contentColor = LemonInk),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Save PIN", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(onClick = { showChangePinDialog = false; newPinInput = "" }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioText)
                }
            },
        )
    }

    fun openVaultFile(vf: VaultFile, share: Boolean) {
        scope.launch {
            val decrypted = withContext(Dispatchers.IO) {
                runCatching { VaultManager.decryptToTempForViewing(context, vf) }.getOrNull()
            }
            if (decrypted == null) {
                Toast.makeText(context, "Could not decrypt file.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", decrypted)
            val intent = if (share) {
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = vf.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Share ${vf.displayName}",
                )
            } else {
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, vf.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            runCatching { context.startActivity(intent) }
                .onFailure { Toast.makeText(context, "No app found to open this file.", Toast.LENGTH_SHORT).show() }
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
                Text("Private Vault", style = MaterialTheme.typography.headlineLarge, color = org.lemonn.android.ui.theme.StudioText)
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

            if (!unlocked) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorderGold, RoundedCornerShape(24.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (hasPin) "Enter Vault PIN" else "Create a Vault PIN",
                        style = MaterialTheme.typography.titleLarge,
                        color = org.lemonn.android.ui.theme.StudioText,
                    )
                    Text(
                        text = "Files are MOVED out of Gallery/Files and AES-256-GCM encrypted in Lemonn's private storage with auto-lock.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = org.lemonn.android.ui.theme.StudioTextMuted,
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { next ->
                            if (next.length <= 8 && next.all(Char::isDigit)) {
                                pinInput = next
                                pinError = null
                            }
                        },
                        enabled = lockoutSec == 0,
                        label = { Text("4–8 digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LemonYellow,
                            unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                            focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            focusedLabelColor = LemonYellow,
                            unfocusedLabelColor = org.lemonn.android.ui.theme.StudioTextMuted,
                            cursorColor = LemonYellow,
                            focusedContainerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
                            unfocusedContainerColor = org.lemonn.android.ui.theme.StudioGlassElevated,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (lockoutSec > 0) {
                        Text(
                            text = "Too many wrong attempts. Try again in ${lockoutSec}s.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFFEF4444),
                        )
                    } else if (pinError != null) {
                        Text(pinError!!, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFEF4444))
                    }
                    LemonnPillButton(
                        text = if (hasPin) "Unlock Vault" else "Set PIN & Open",
                        onClick = {
                            if (!hasPin) {
                                if (pinInput.length < 4) {
                                    pinError = "Use at least 4 digits."
                                } else {
                                    VaultManager.setPin(context, pinInput)
                                    hasPin = true
                                    unlocked = true
                                    files = VaultManager.listFiles(context)
                                    pinInput = ""
                                }
                            } else {
                                if (VaultManager.verifyPin(context, pinInput)) {
                                    unlocked = true
                                    files = VaultManager.listFiles(context)
                                    pinInput = ""
                                } else {
                                    lockoutSec = VaultManager.remainingLockoutSeconds(context)
                                    val left = VaultManager.remainingAttempts(context)
                                    pinError = if (lockoutSec > 0) "Locked for ${lockoutSec}s." else "Incorrect PIN ($left attempt(s) left)."
                                }
                            }
                        },
                        enabled = pinInput.length >= 4 && lockoutSec == 0,
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${files.size} AES-256 encrypted file(s)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LemonYellow,
                        modifier = Modifier.weight(1f),
                    )
                    Row {
                        TextButton(
                            onClick = { showChangePinDialog = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Change PIN", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = org.lemonn.android.ui.theme.StudioText)
                        }
                        TextButton(
                            onClick = {
                                unlocked = false
                                VaultManager.wipeTempOpenCache(context)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Lock", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = LemonYellow)
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (files.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                                    .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(20.dp))
                                    .padding(20.dp),
                            ) {
                                Text("Vault is empty. Tap 'Add private file' below to encrypt IDs, PDFs, or photos safely offline.", style = MaterialTheme.typography.bodyMedium, color = org.lemonn.android.ui.theme.StudioTextMuted)
                            }
                        }
                    }
                    items(files, key = { it.id }) { vf ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(org.lemonn.android.ui.theme.StudioGlass.copy(alpha = 0.94f))
                                .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(16.dp))
                                .clickable { openVaultFile(vf, share = false) }
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vf.displayName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = org.lemonn.android.ui.theme.StudioText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = formatFileSize(vf.sizeBytes) + if (vf.encrypted) " · AES-256" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = org.lemonn.android.ui.theme.StudioTextMuted,
                                )
                            }
                            TextButton(
                                onClick = { openVaultFile(vf, share = true) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Share", style = MaterialTheme.typography.labelMedium, color = LemonYellow)
                            }
                            TextButton(
                                onClick = {
                                    VaultManager.deleteFile(context, vf)
                                    files = VaultManager.listFiles(context)
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("✕", style = MaterialTheme.typography.labelLarge, color = org.lemonn.android.ui.theme.StudioTextMuted)
                            }
                        }
                    }
                }
                LemonnPillButton(
                    text = if (busy) "Encrypting…" else "Add private file",
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = !busy,
                    containerColor = LemonYellow,
                    contentColor = LemonInk,
                )
            }
        }
    }
}
