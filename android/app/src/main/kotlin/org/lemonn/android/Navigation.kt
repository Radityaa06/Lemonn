// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.SliceAction
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.notify.ActiveNotice
import org.lemonn.android.notify.ConversionNotifier
import org.lemonn.android.ui.components.AppTourCatalog
import org.lemonn.android.ui.components.AppTourOverlay
import org.lemonn.android.ui.components.TargetSizeDialog
import org.lemonn.android.ui.components.TourDestination
import org.lemonn.android.ui.components.TourTarget
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.border
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.semantics.Role
import org.lemonn.android.model.FileCategory
import org.lemonn.android.ui.components.ToolSearchDialog
import org.lemonn.android.ui.screens.AudioStudioScreen
import org.lemonn.android.ui.screens.DocumentScanScreen
import org.lemonn.android.ui.screens.DuplicateFinderScreen
import org.lemonn.android.ui.screens.GuideScreen
import org.lemonn.android.ui.screens.HistoryScreen
import org.lemonn.android.ui.screens.HomeScreen
import org.lemonn.android.ui.screens.IdCardPdfScreen
import org.lemonn.android.ui.screens.IntroScreen
import org.lemonn.android.ui.screens.MediaTrimScreen
import org.lemonn.android.ui.screens.PdfPagesScreen
import org.lemonn.android.ui.screens.PdfSignScreen
import org.lemonn.android.ui.screens.PhotoEditScreen
import org.lemonn.android.ui.screens.QrGeneratorScreen
import org.lemonn.android.ui.screens.RenameScreen
import org.lemonn.android.ui.screens.ResultScreen
import org.lemonn.android.ui.screens.SettingsScreen
import org.lemonn.android.ui.screens.UpdateOverlayScreen
import org.lemonn.android.ui.screens.VaultScreen
import org.lemonn.android.ui.theme.AppLanguage
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.ProvideLemonnStrings
import org.lemonn.android.update.UpdateManager
import org.lemonn.android.update.UpdateState

private fun missingDevicePermissions(context: Context): Array<String> {
    val wanted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        )
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return wanted
        .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        .toTypedArray()
}

@Composable
fun MainNavigation(
    vm: LemonnViewModel = viewModel(),
    pendingShortcut: String? = null,
    onConsumeShortcut: () -> Unit = {},
    pendingHandoff: ShareToolHandoff? = null,
    onConsumeHandoff: () -> Unit = {},
) {
    val context = LocalContext.current
    // Play the CGI opening animation ONLY on a true fresh process launch (after closing from Recents).
    // When returning from background or recreating Activity while alive, resume directly where the user was!
    val needsGetStartedOnLaunch = remember { vm.shouldShowGetStarted() }
    val showIntroInitially = remember { needsGetStartedOnLaunch || !LemonnViewModel.hasPlayedColdSplash }
    var introModeIsManual by remember { mutableStateOf(false) }
    val backStack = rememberNavBackStack(if (showIntroInitially) IntroKey else HomeKey)

    val selectedMode by vm.selectedMode.collectAsState()
    val selectedSubfolder by vm.selectedSubfolder.collectAsState()
    val pickedFiles by vm.pickedFiles.collectAsState()
    val selectedSliceId by vm.selectedSliceId.collectAsState()
    val isWorking by vm.isWorking.collectAsState()
    val batchProgress by vm.batchProgress.collectAsState()
    val result by vm.result.collectAsState()
    val renameError by vm.renameError.collectAsState()
    val navEvent by vm.navEvent.collectAsState()
    val history by vm.history.collectAsState()
    val presets by vm.presets.collectAsState()
    val settings by vm.settings.collectAsState()
    val updateState by UpdateManager.state.collectAsState()
    val currentVersion = remember { UpdateManager.currentVersionName(context) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var showPresetsDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var zipPasswordMode by remember { mutableStateOf<SliceAction?>(null) }
    var zipPasswordInput by remember { mutableStateOf("") }
    var updateOverlayDismissed by remember { mutableStateOf(false) }
    var targetSizeAction by remember { mutableStateOf<SliceAction?>(null) }
    var activeRepeatAction by remember { mutableStateOf<SliceAction?>(null) }
    var resultIsFromHistory by remember { mutableStateOf(false) }
    var activeNotices by remember { mutableStateOf<List<ActiveNotice>>(emptyList()) }
    var tourStepIndex by remember { mutableStateOf<Int?>(null) }
    val tourAnchors = remember { mutableStateMapOf<TourTarget, Rect>() }
    val recordAnchor: (TourTarget, Rect) -> Unit = { target, rect ->
        tourAnchors[target] = rect
    }

    fun navigateToTourStep(index: Int) {
        val clamped = index.coerceIn(0, AppTourCatalog.steps.lastIndex)
        val dest = AppTourCatalog.steps[clamped].destination
        backStack.clear()
        when (dest) {
            TourDestination.HOME -> backStack.add(HomeKey)
            TourDestination.HISTORY -> backStack.add(HistoryKey)
            TourDestination.SETTINGS -> backStack.add(SettingsKey)
            TourDestination.GUIDE -> {
                backStack.add(SettingsKey)
                backStack.add(GuideKey)
            }
        }
        tourStepIndex = clamped
    }

    fun refreshNotices() {
        activeNotices = ConversionNotifier.activeNotifications(context)
    }

    fun sendWelcomeIfAllowed() {
        if (vm.trySendWelcomeNotification()) {
            LemonnSound.play(SoundCue.NOTIFY, HapticCue.LIGHT_TICK)
            refreshNotices()
        }
    }

    var pendingTourAfterNotificationPrompt by remember { mutableStateOf(false) }

    val welcomeNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            sendWelcomeIfAllowed()
        }
        if (pendingTourAfterNotificationPrompt) {
            pendingTourAfterNotificationPrompt = false
            navigateToTourStep(0)
        }
    }

    LaunchedEffect(Unit) {
        sendWelcomeIfAllowed()
        refreshNotices()
        UpdateManager.checkAndDownloadIfAvailable(context, userInitiated = false)
    }

    LaunchedEffect(updateState) {
        refreshNotices()
        if (updateState is UpdateState.Downloading || updateState is UpdateState.Installing) {
            updateOverlayDismissed = false
        }
    }

    fun shareUri(uri: Uri, mime: String, name: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $name"))
    }

    fun shareHistoryEntries(entries: List<org.lemonn.android.model.HistoryEntry>) {
        val valid = entries.mapNotNull { entry ->
            val raw = entry.outputUriString ?: return@mapNotNull null
            runCatching { Uri.parse(raw) to (entry.outputMimeType ?: "*/*") }.getOrNull()
        }
        if (valid.isEmpty()) {
            Toast.makeText(context, "Selected items have no shareable files.", Toast.LENGTH_SHORT).show()
            return
        }
        if (valid.size == 1) {
            val (uri, mime) = valid.first()
            shareUri(uri, mime, entries.first().outputName)
            return
        }
        val uris = ArrayList<Uri>(valid.map { it.first })
        val commonMime = valid.map { it.second }.distinct().singleOrNull()
            ?: run {
                val topLevels = valid.map { it.second.substringBefore('/') }.distinct()
                if (topLevels.size == 1 && topLevels.first() != "*") "${topLevels.first()}/*" else "*/*"
            }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = commonMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${uris.size} files"))
    }

    fun openUri(uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
            .onFailure {
                Toast.makeText(context, "No app found to open this file.", Toast.LENGTH_SHORT).show()
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var allFilesAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager(),
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshNotices()
                UpdateManager.resetInstallingIfCancelled()
                allFilesAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun showSingleOutcome(target: Any) {
        backStack.removeAll { it == RenameKey || it == ResultKey }
        @Suppress("UNCHECKED_CAST")
        backStack.add(target as androidx.navigation3.runtime.NavKey)
    }

    // Deterministic navigation right after any conversion/action finishes — never gets stuck or duplicated!
    LaunchedEffect(navEvent) {
        when (navEvent) {
            PostActionNav.RENAME -> {
                resultIsFromHistory = false
                vm.clearNavEvent()
                showSingleOutcome(RenameKey)
            }
            PostActionNav.RESULT -> {
                resultIsFromHistory = false
                vm.clearNavEvent()
                showSingleOutcome(ResultKey)
            }
            null -> Unit
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) {
            vm.consumePendingAction()
            return@rememberLauncherForActivityResult
        }
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        vm.setPickedUris(uris)
        val pending = vm.consumePendingAction() ?: return@rememberLauncherForActivityResult
        when (pending) {
            SliceAction.DIRECT_SHARE -> {
                val first = vm.pickedFiles.value.firstOrNull() ?: return@rememberLauncherForActivityResult
                shareUri(first.uri, first.mimeType, first.displayName)
            }
            SliceAction.DIRECT_OPEN -> {
                val first = vm.pickedFiles.value.firstOrNull() ?: return@rememberLauncherForActivityResult
                openUri(first.uri, first.mimeType)
            }
            SliceAction.PDF_MANAGE_PAGES -> backStack.add(PdfPagesKey)
            SliceAction.PDF_ESIGN, SliceAction.PDF_WATERMARK -> backStack.add(PdfSignKey)
            SliceAction.IMAGE_EDIT -> backStack.add(PhotoEditKey)
            SliceAction.AUDIO_STUDIO -> backStack.add(AudioStudioKey)
            SliceAction.VIDEO_TRIM_CUSTOM, SliceAction.AUDIO_TRIM_CUSTOM -> backStack.add(MediaTrimKey)
            SliceAction.ZIP_ENCRYPT, SliceAction.ZIP_DECRYPT -> {
                zipPasswordInput = ""
                zipPasswordMode = pending
            }
            SliceAction.IMAGE_COMPRESS_200KB, SliceAction.PDF_COMPRESS, SliceAction.VIDEO_COMPRESS_MB -> {
                targetSizeAction = pending
            }
            else -> vm.runAction(pending)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            vm.setOutputFolder(treeUri)
        }
    }

    var showPermissionDialog by remember { mutableStateOf(false) }
    var showAllFilesDialog by remember { mutableStateOf(false) }
    var hasPromptedPermissions by remember { mutableStateOf(false) }
    var hasPromptedAllFiles by remember { mutableStateOf(false) }
    var pendingPickerMime by remember { mutableStateOf<Array<String>?>(null) }

    fun needsAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()

    fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(intent) }
                .onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        sendWelcomeIfAllowed()
        if (needsAllFilesAccess() && !hasPromptedAllFiles) {
            showAllFilesDialog = true
        } else {
            val mime = pendingPickerMime ?: arrayOf("*/*")
            pendingPickerMime = null
            filePicker.launch(mime)
        }
    }

    fun launchFilePickerWithPermissions(mimeFilter: Array<String>) {
        val missing = missingDevicePermissions(context)
        if (missing.isNotEmpty() && !hasPromptedPermissions) {
            pendingPickerMime = mimeFilter
            showPermissionDialog = true
        } else if (needsAllFilesAccess() && !hasPromptedAllFiles) {
            pendingPickerMime = mimeFilter
            showAllFilesDialog = true
        } else {
            filePicker.launch(mimeFilter)
        }
    }

    if (targetSizeAction != null) {
        val actionForSize = targetSizeAction!!
        TargetSizeDialog(
            title = when (actionForSize) {
                SliceAction.PDF_COMPRESS -> "Compress PDF to size"
                SliceAction.VIDEO_COMPRESS_MB -> "Compress video to target MB"
                else -> "Compress image to size"
            },
            initialBytes = if (actionForSize == SliceAction.VIDEO_COMPRESS_MB) 16L * 1024L * 1024L else 200L * 1024L,
            isVideo = actionForSize == SliceAction.VIDEO_COMPRESS_MB,
            onDismiss = { targetSizeAction = null },
            onConfirm = { bytes, saveAsPreset ->
                targetSizeAction = null
                if (saveAsPreset) {
                    val prefix = when (actionForSize) {
                        SliceAction.PDF_COMPRESS -> "PDF"
                        SliceAction.VIDEO_COMPRESS_MB -> "MP4"
                        else -> "JPG"
                    }
                    vm.addPreset("$prefix ≤${formatFileSize(bytes)}", actionForSize, bytes)
                    Toast.makeText(context, "Preset saved for Share menu", Toast.LENGTH_SHORT).show()
                }
                vm.runAction(actionForSize, targetBytes = bytes)
            },
        )
    }

    if (showPresetsDialog) {
        AlertDialog(
            onDismissRequest = { showPresetsDialog = false },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Saved presets",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                if (presets.isEmpty()) {
                    Text(
                        text = "No saved presets yet. Save one from the Target Size dialog (≤Size) and it will appear first in the Share menu.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = LemonInk,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { preset ->
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LemonYellow.copy(alpha = 0.4f))
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "★ ${preset.label}",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = LemonInk,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { vm.deletePreset(preset.id) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Remove", style = MaterialTheme.typography.labelMedium, color = LemonInk)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPresetsDialog = false },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LemonInk, contentColor = LemonYellow),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (showNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Notifications",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                if (activeNotices.isEmpty()) {
                    Text(
                        text = "No notifications right now. Conversions and updates appear here.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = LemonInk,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeNotices.take(6).forEach { notice ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LemonYellow.copy(alpha = 0.4f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = notice.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = LemonInk,
                                )
                                if (notice.text.isNotBlank()) {
                                    Text(
                                        text = notice.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LemonInk,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ConversionNotifier.clearAll(context)
                        LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
                        refreshNotices()
                        Toast.makeText(context, "Notifications cleared", Toast.LENGTH_SHORT).show()
                        showNotificationsDialog = false
                    },
                    enabled = activeNotices.isNotEmpty(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                    ),
                    modifier = androidx.compose.ui.Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = "Clear all", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNotificationsDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge,
                        color = LemonInk,
                    )
                }
            },
        )
    }

    if (showAllFilesDialog) {
        AlertDialog(
            onDismissRequest = {
                showAllFilesDialog = false
                hasPromptedAllFiles = true
                val mime = pendingPickerMime ?: arrayOf("*/*")
                pendingPickerMime = null
                filePicker.launch(mime)
            },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Allow files & documents?",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                Text(
                    text = "To read PDFs, ZIPs, and documents across storage, enable 'All files access' for Lemonn — or tap Skip to pick files with Android's file manager.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAllFilesDialog = false
                        hasPromptedAllFiles = true
                        pendingPickerMime = null
                        openAllFilesAccessSettings()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Open settings",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAllFilesDialog = false
                        hasPromptedAllFiles = true
                        val mime = pendingPickerMime ?: arrayOf("*/*")
                        pendingPickerMime = null
                        filePicker.launch(mime)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = LemonInk,
                    )
                }
            },
        )
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = {
                showPermissionDialog = false
                hasPromptedPermissions = true
                val mime = pendingPickerMime ?: arrayOf("*/*")
                pendingPickerMime = null
                filePicker.launch(mime)
            },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Allow local access?",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                Text(
                    text = "Lemonn accesses your photos, videos, audio, and files/documents locally on your phone, and notifies you when conversions or updates are ready.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionDialog = false
                        hasPromptedPermissions = true
                        val missing = missingDevicePermissions(context)
                        if (missing.isNotEmpty()) {
                            permissionLauncher.launch(missing)
                        } else {
                            val mime = pendingPickerMime ?: arrayOf("*/*")
                            pendingPickerMime = null
                            filePicker.launch(mime)
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LemonYellow,
                        contentColor = LemonInk,
                    ),
                    modifier = androidx.compose.ui.Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Allow",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        hasPromptedPermissions = true
                        val mime = pendingPickerMime ?: arrayOf("*/*")
                        pendingPickerMime = null
                        filePicker.launch(mime)
                    },
                    modifier = androidx.compose.ui.Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Not now",
                        style = MaterialTheme.typography.labelLarge,
                        color = LemonInk,
                    )
                }
            },
        )
    }

    fun navigateToTab(tab: BottomTab) {
        activeRepeatAction = null
        vm.clearActiveResult()
        val target = when (tab) {
            BottomTab.CIRCLE -> HomeKey
            BottomTab.HISTORY -> HistoryKey
            BottomTab.SETTINGS -> SettingsKey
        }
        backStack.clear()
        backStack.add(target)
    }

    fun finishTour() {
        tourStepIndex = null
        vm.completeTour()
        navigateToTab(BottomTab.CIRCLE)
    }

    LaunchedEffect(pendingHandoff?.token) {
        val handoff = pendingHandoff ?: return@LaunchedEffect
        onConsumeHandoff()
        val action = runCatching { SliceAction.valueOf(handoff.actionName) }.getOrNull() ?: return@LaunchedEffect
        LemonnViewModel.hasPlayedColdSplash = true
        backStack.clear()
        backStack.add(HomeKey)
        if (handoff.uris.isNotEmpty()) {
            vm.setPickedUris(handoff.uris)
        }
        when (action) {
            SliceAction.QR_GENERATE -> backStack.add(QrGeneratorKey)
            SliceAction.DOC_SCAN -> backStack.add(DocumentScanKey)
            SliceAction.ID_CARD_PDF -> backStack.add(IdCardPdfKey)
            SliceAction.VAULT -> backStack.add(VaultKey)
            SliceAction.FIND_DUPLICATES -> backStack.add(DuplicateFinderKey)
            SliceAction.PDF_MANAGE_PAGES -> backStack.add(PdfPagesKey)
            SliceAction.PDF_ESIGN, SliceAction.PDF_WATERMARK -> backStack.add(PdfSignKey)
            SliceAction.IMAGE_EDIT -> backStack.add(PhotoEditKey)
            SliceAction.AUDIO_STUDIO -> backStack.add(AudioStudioKey)
            SliceAction.VIDEO_TRIM_CUSTOM, SliceAction.AUDIO_TRIM_CUSTOM -> backStack.add(MediaTrimKey)
            SliceAction.ZIP_ENCRYPT, SliceAction.ZIP_DECRYPT -> {
                zipPasswordInput = ""
                zipPasswordMode = action
            }
            SliceAction.IMAGE_COMPRESS_200KB, SliceAction.PDF_COMPRESS, SliceAction.VIDEO_COMPRESS_MB -> {
                targetSizeAction = action
            }
            else -> vm.runAction(action)
        }
    }

    LaunchedEffect(pendingShortcut) {
        val sc = pendingShortcut ?: return@LaunchedEffect
        onConsumeShortcut()
        backStack.clear()
        backStack.add(HomeKey)
        when (sc) {
            "qr_make" -> backStack.add(QrGeneratorKey)
            "doc_scan" -> backStack.add(DocumentScanKey)
            "compress" -> {
                vm.setPendingAction(SliceAction.IMAGE_COMPRESS_200KB)
                launchFilePickerWithPermissions(arrayOf("image/*"))
            }
            "search" -> showSearchDialog = true
        }
    }

    fun triggerSliceAction(action: SliceAction) {
        when (action) {
            SliceAction.QR_GENERATE -> {
                backStack.add(QrGeneratorKey)
                return
            }
            SliceAction.DOC_SCAN -> {
                backStack.add(DocumentScanKey)
                return
            }
            SliceAction.ID_CARD_PDF -> {
                backStack.add(IdCardPdfKey)
                return
            }
            SliceAction.VAULT -> {
                backStack.add(VaultKey)
                return
            }
            SliceAction.FIND_DUPLICATES -> {
                backStack.add(DuplicateFinderKey)
                return
            }
            else -> Unit
        }
        if (pickedFiles.isEmpty()) {
            vm.setPendingAction(action)
            launchFilePickerWithPermissions(SliceCatalog.mimeFilterFor(selectedMode, action))
        } else {
            when (action) {
                SliceAction.DIRECT_SHARE -> {
                    val first = pickedFiles.first()
                    shareUri(first.uri, first.mimeType, first.displayName)
                }
                SliceAction.DIRECT_OPEN -> {
                    val first = pickedFiles.first()
                    openUri(first.uri, first.mimeType)
                }
                SliceAction.PDF_MANAGE_PAGES -> backStack.add(PdfPagesKey)
                SliceAction.PDF_ESIGN, SliceAction.PDF_WATERMARK -> backStack.add(PdfSignKey)
                SliceAction.IMAGE_EDIT -> backStack.add(PhotoEditKey)
                SliceAction.AUDIO_STUDIO -> backStack.add(AudioStudioKey)
                SliceAction.VIDEO_TRIM_CUSTOM, SliceAction.AUDIO_TRIM_CUSTOM -> backStack.add(MediaTrimKey)
                SliceAction.ZIP_ENCRYPT, SliceAction.ZIP_DECRYPT -> {
                    zipPasswordInput = ""
                    zipPasswordMode = action
                }
                SliceAction.IMAGE_COMPRESS_200KB, SliceAction.PDF_COMPRESS, SliceAction.VIDEO_COMPRESS_MB -> targetSizeAction = action
                else -> vm.runAction(action)
            }
        }
    }

    if (showSearchDialog) {
        ToolSearchDialog(
            onDismiss = { showSearchDialog = false },
            onSelectTool = { tool ->
                showSearchDialog = false
                triggerSliceAction(tool.action)
            },
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("Language / భాష / भाषा", style = MaterialTheme.typography.titleLarge, color = LemonInk)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        val active = settings.languageCode == lang.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) LemonInk else LemonYellow.copy(alpha = 0.4f))
                                .border(1.5.dp, LemonInk, RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button) {
                                    vm.setLanguage(lang.code)
                                    showLanguageDialog = false
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = lang.nativeLabel,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (active) LemonYellow else LemonInk,
                            )
                            if (active) {
                                Text("✓", style = MaterialTheme.typography.labelLarge, color = LemonYellow)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLanguageDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Close", style = MaterialTheme.typography.labelLarge, color = LemonInk)
                }
            },
        )
    }

    if (zipPasswordMode != null) {
        val isEncrypt = zipPasswordMode == SliceAction.ZIP_ENCRYPT
        AlertDialog(
            onDismissRequest = { zipPasswordMode = null },
            containerColor = LemonCream,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = if (isEncrypt) "Lock ZIP (AES-256)" else "Unlock ZIP",
                    style = MaterialTheme.typography.titleLarge,
                    color = LemonInk,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isEncrypt) "Choose a password (min 4 characters) to encrypt locally with AES-256." else "Enter the password to decrypt and extract locally.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LemonInk,
                    )
                    OutlinedTextField(
                        value = zipPasswordInput,
                        onValueChange = { zipPasswordInput = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LemonInk,
                            unfocusedBorderColor = LemonInk.copy(alpha = 0.35f),
                            focusedTextColor = LemonInk,
                            unfocusedTextColor = LemonInk,
                            cursorColor = LemonInk,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pwd = zipPasswordInput
                        val enc = isEncrypt
                        zipPasswordMode = null
                        zipPasswordInput = ""
                        if (enc) vm.runZipEncrypt(pwd) else vm.runZipDecrypt(pwd)
                    },
                    enabled = if (isEncrypt) zipPasswordInput.length >= 4 else zipPasswordInput.isNotEmpty(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LemonInk, contentColor = LemonYellow),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (isEncrypt) "Lock ZIP" else "Unlock", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { zipPasswordMode = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = LemonInk)
                }
            },
        )
    }

    fun returnToCircleSection() {
        activeRepeatAction = null
        resultIsFromHistory = false
        vm.clearActiveResult()
        backStack.removeAll { it == RenameKey || it == ResultKey }
        if (backStack.isEmpty()) backStack.add(HomeKey)
    }

    // Explicit BackHandler ensures pressing Back from Result, Rename, or any subfolder ALWAYS returns
    // cleanly to the active Convert / Tools / Actions section instead of exiting to the phone Home screen!
    val currentTopKey = backStack.lastOrNull()
    BackHandler(
        enabled = currentTopKey == RenameKey ||
            currentTopKey == ResultKey ||
            (currentTopKey == HomeKey && selectedSubfolder != null) ||
            backStack.size > 1,
    ) {
        when {
            currentTopKey == RenameKey || currentTopKey == ResultKey -> returnToCircleSection()
            currentTopKey == HomeKey && selectedSubfolder != null -> vm.exitSubfolder()
            backStack.size > 1 -> backStack.removeLastOrNull()
        }
    }

    ProvideLemonnStrings(settings.languageCode) {
    Box(modifier = Modifier.fillMaxSize()) {
    NavDisplay(
        backStack = backStack,
        transitionSpec = {
            (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 16 }) togetherWith fadeOut(tween(150))
        },
        popTransitionSpec = {
            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
        },
        onBack = {
            val top = backStack.lastOrNull()
            if (top == HomeKey && selectedSubfolder != null) {
                vm.exitSubfolder()
            } else if (top == RenameKey || top == ResultKey) {
                vm.clearActiveResult()
                backStack.removeAll { it == RenameKey || it == ResultKey }
                if (backStack.isEmpty()) backStack.add(HomeKey)
            } else if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        },
        entryProvider = entryProvider {
            entry<IntroKey> {
                IntroScreen(
                    showGetStarted = introModeIsManual || needsGetStartedOnLaunch,
                    onGetStarted = {
                        val shouldStartTour = !introModeIsManual && !settings.hasCompletedTour
                        introModeIsManual = false
                        LemonnViewModel.hasPlayedColdSplash = true
                        vm.completeIntro()
                        val mustAskNotifFirst = !settings.hasSentWelcomeNotification &&
                            !ConversionNotifier.canPost(context) &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        if (mustAskNotifFirst) {
                            backStack.clear()
                            backStack.add(HomeKey)
                            pendingTourAfterNotificationPrompt = shouldStartTour
                            welcomeNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            if (!settings.hasSentWelcomeNotification && ConversionNotifier.canPost(context)) {
                                sendWelcomeIfAllowed()
                            }
                            if (shouldStartTour) {
                                navigateToTourStep(0)
                            } else {
                                backStack.clear()
                                backStack.add(HomeKey)
                            }
                        }
                    },
                    onSplashFinished = {
                        LemonnViewModel.hasPlayedColdSplash = true
                        backStack.clear()
                        backStack.add(HomeKey)
                    },
                )
            }
            entry<HomeKey> {
                HomeScreen(
                    selectedMode = selectedMode,
                    selectedSubfolder = selectedSubfolder,
                    pickedFile = pickedFiles.firstOrNull(),
                    fileCount = pickedFiles.size,
                    selectedSliceId = selectedSliceId,
                    isWorking = isWorking,
                    batchProgress = batchProgress,
                    recentEntries = history.take(2),
                    hasActiveNotifications = activeNotices.isNotEmpty(),
                    onSelectMode = vm::selectMode,
                    onExitSubfolder = vm::exitSubfolder,
                    onSliceTap = { slice ->
                        if (!slice.enabled || isWorking) return@HomeScreen
                        val targetSubfolder = slice.subfolder
                        if (targetSubfolder != null) {
                            vm.openSubfolder(targetSubfolder)
                            return@HomeScreen
                        }
                        vm.selectSlice(slice.id)
                        val action = slice.action ?: return@HomeScreen
                        triggerSliceAction(action)
                    },
                    onSearchClick = { showSearchDialog = true },
                    onRecentClick = { entry ->
                        val uri = entry.outputUriString?.let { Uri.parse(it) }
                        activeRepeatAction = entry.actionName?.let { name ->
                            runCatching { SliceAction.valueOf(name) }.getOrNull()
                        }
                        resultIsFromHistory = true
                        vm.showResult(
                            ResultInfo(
                                outputName = entry.outputName,
                                outputSizeBytes = entry.sizeBytes,
                                savedLocation = entry.savedLocation,
                                checkPassed = entry.checkPassed,
                                checkLabel = if (entry.checkPassed) "Passed" else "Failed",
                                outputUri = uri,
                                outputMimeType = entry.outputMimeType,
                            ),
                            historyEntryId = entry.id,
                        )
                        showSingleOutcome(ResultKey)
                    },
                    onChooseFile = {
                        vm.setPendingAction(null)
                        launchFilePickerWithPermissions(arrayOf("*/*"))
                    },
                    onClearFile = {
                        vm.clearSelection()
                    },
                    onCancelWork = {
                        vm.cancelActiveJob()
                        Toast.makeText(context, "Cancelled", Toast.LENGTH_SHORT).show()
                    },
                    onNotificationsClick = {
                        LemonnSound.play(SoundCue.NOTIFY, HapticCue.LIGHT_TICK)
                        refreshNotices()
                        showNotificationsDialog = true
                    },
                    onTourAnchor = recordAnchor,
                    onSelectTab = ::navigateToTab,
                )
            }
            entry<HistoryKey> {
                HistoryScreen(
                    entries = history,
                    onEntryClick = { entry ->
                        val uri = entry.outputUriString?.let { Uri.parse(it) }
                        activeRepeatAction = entry.actionName?.let { name ->
                            runCatching { SliceAction.valueOf(name) }.getOrNull()
                        }
                        resultIsFromHistory = true
                        vm.showResult(
                            ResultInfo(
                                outputName = entry.outputName,
                                outputSizeBytes = entry.sizeBytes,
                                savedLocation = entry.savedLocation,
                                checkPassed = entry.checkPassed,
                                checkLabel = if (entry.checkPassed) "Passed" else "Failed",
                                outputUri = uri,
                                outputMimeType = entry.outputMimeType,
                            ),
                            historyEntryId = entry.id,
                        )
                        showSingleOutcome(ResultKey)
                    },
                    onDeleteEntry = vm::deleteHistoryEntry,
                    onDeleteEntries = vm::deleteHistoryEntries,
                    onShareEntries = ::shareHistoryEntries,
                    onClearHistory = vm::clearHistory,
                    onTourAnchor = recordAnchor,
                    onSelectTab = ::navigateToTab,
                )
            }
            entry<SettingsKey> {
                SettingsScreen(
                    settings = settings,
                    versionLabel = "v$currentVersion",
                    updateStatus = UpdateManager.statusLabel(updateState, currentVersion),
                    onUpdateClick = {
                        updateOverlayDismissed = false
                        when (val s = updateState) {
                            is UpdateState.ReadyToInstall -> UpdateManager.installUpdate(context, s.apkFile)
                            else -> UpdateManager.checkAndDownloadIfAvailable(context, userInitiated = true)
                        }
                    },
                    onPickOutputFolder = { folderPicker.launch(null) },
                    allFilesAllowed = allFilesAllowed,
                    presetsCount = presets.size,
                    onManagePresets = { showPresetsDialog = true },
                    onPickLanguage = { showLanguageDialog = true },
                    onOpenVault = { backStack.add(VaultKey) },
                    onOpenDuplicates = { backStack.add(DuplicateFinderKey) },
                    onManageFileAccess = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            openAllFilesAccessSettings()
                        } else {
                            Toast.makeText(context, "Managed via Android storage permission.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggleReplaceOriginal = vm::toggleReplaceOriginal,
                    onToggleKeepHistory = vm::toggleKeepHistory,
                    onToggleSoundEffects = vm::toggleSoundEffects,
                    onClearNotifications = {
                        ConversionNotifier.clearAll(context)
                        LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
                        refreshNotices()
                        Toast.makeText(context, "Notifications cleared", Toast.LENGTH_SHORT).show()
                    },
                    onOpenNotificationSettings = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    onOpenGuide = { backStack.add(GuideKey) },
                    onCopyDiagnostics = {
                        val diag = buildString {
                            appendLine("Lemonn Android v$currentVersion")
                            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                            appendLine("Output folder: ${settings.outputFolderLabel}")
                            appendLine("Notifications allowed: ${ConversionNotifier.canPost(context)}")
                            appendLine("All files access: $allFilesAllowed")
                            appendLine("History entries: ${history.size}")
                        }.trim()
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Lemonn Diagnostics", diag))
                        Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                    },
                    onStartTour = {
                        navigateToTourStep(0)
                    },
                    onShowIntro = {
                        introModeIsManual = true
                        backStack.add(IntroKey)
                    },
                    onTourAnchor = recordAnchor,
                    onSelectTab = ::navigateToTab,
                )
            }
            entry<GuideKey> {
                GuideScreen(
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<PdfPagesKey> {
                val pdfFile = pickedFiles.firstOrNull()
                if (pdfFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    PdfPagesScreen(
                        file = pdfFile,
                        isWorking = isWorking,
                        onSaveOrderedPdf = { ordered, summary ->
                            vm.runPdfPagesSave(ordered, summary)
                        },
                        onSplitAllToZip = {
                            vm.runPdfSplitAll()
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<VideoTrimKey> {
                val videoFile = pickedFiles.firstOrNull()
                if (videoFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    MediaTrimScreen(
                        file = videoFile,
                        isAudioOnly = videoFile.category == FileCategory.AUDIO,
                        isWorking = isWorking,
                        onRunTrim = { startMs, endMs, target, exportWav ->
                            vm.runVideoTrim(startMs, endMs, target, exportWav)
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<MediaTrimKey> {
                val mediaFile = pickedFiles.firstOrNull()
                if (mediaFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    MediaTrimScreen(
                        file = mediaFile,
                        isAudioOnly = mediaFile.category == FileCategory.AUDIO,
                        isWorking = isWorking,
                        onRunTrim = { startMs, endMs, target, exportWav ->
                            vm.runVideoTrim(startMs, endMs, target, exportWav)
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<QrGeneratorKey> {
                QrGeneratorScreen(
                    isWorking = isWorking,
                    onSaveQrPng = { payload, stem -> vm.runQrGenerate(payload, stem) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<DocumentScanKey> {
                DocumentScanScreen(
                    isWorking = isWorking,
                    onExportPdf = { pages -> vm.runDocumentScanPdf(pages) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<PhotoEditKey> {
                val imgFile = pickedFiles.firstOrNull()
                if (imgFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    PhotoEditScreen(
                        file = imgFile,
                        isWorking = isWorking,
                        onSave = { crop, scalePct, brightness, contrast, watermark, asPng ->
                            vm.runPhotoEdit(crop, scalePct, brightness, contrast, watermark, asPng)
                        },
                        onSavePassportSheet = { copies, brightness, contrast ->
                            vm.runPassportSheet(copies, brightness, contrast)
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<IdCardPdfKey> {
                IdCardPdfScreen(
                    isWorking = isWorking,
                    onSavePdf = { front, back -> vm.runIdCardPdf(front, back) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<AudioStudioKey> {
                val audioFile = pickedFiles.firstOrNull()
                if (audioFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    AudioStudioScreen(
                        file = audioFile,
                        isWorking = isWorking,
                        onProcess = { gain, normalize, speed ->
                            vm.runAudioStudio(gain, normalize, speed)
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<VaultKey> {
                VaultScreen(onBack = { backStack.removeLastOrNull() })
            }
            entry<DuplicateFinderKey> {
                DuplicateFinderScreen(onBack = { backStack.removeLastOrNull() })
            }
            entry<PdfSignKey> {
                val pdfFile = pickedFiles.firstOrNull()
                if (pdfFile == null) {
                    backStack.removeLastOrNull()
                } else {
                    PdfSignScreen(
                        file = pdfFile,
                        isWorking = isWorking,
                        onSaveSignedPdf = { pageIdx, sigBmp, normX, normY, watermark ->
                            vm.runPdfSignOrWatermark(pageIdx, sigBmp, normX, normY, watermark)
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<RenameKey> {
                val info = result
                if (info == null || info.outputUri == null) {
                    backStack.removeLastOrNull()
                } else {
                    RenameScreen(
                        currentOutputName = info.outputName,
                        formattedSize = info.formattedSize,
                        errorMessage = renameError,
                        onSaveName = { newStem ->
                            vm.renameCurrentResult(newStem) {
                                showSingleOutcome(ResultKey)
                            }
                        },
                        onSkip = {
                            vm.clearRenameError()
                            showSingleOutcome(ResultKey)
                        },
                    )
                }
            }
            entry<ResultKey> {
                val info = result ?: ResultInfo(
                    outputName = "output",
                    outputSizeBytes = 0L,
                    savedLocation = settings.outputFolderLabel,
                    checkPassed = false,
                    checkLabel = "Unavailable",
                    errorMessage = "No conversion result available.",
                )
                ResultScreen(
                    result = info,
                    sourceImageUri = if (!resultIsFromHistory) {
                        pickedFiles.firstOrNull()?.takeIf { it.category == FileCategory.IMAGE }?.uri
                    } else null,
                    onShare = {
                        val uri = info.outputUri ?: return@ResultScreen
                        shareUri(uri, info.outputMimeType ?: "*/*", info.outputName)
                    },
                    onOpen = {
                        val uri = info.outputUri ?: return@ResultScreen
                        openUri(uri, info.outputMimeType ?: "*/*")
                    },
                    onRename = if (info.checkPassed && info.outputUri != null) {
                        {
                            vm.clearRenameError()
                            showSingleOutcome(RenameKey)
                        }
                    } else {
                        null
                    },
                    onRepeat = activeRepeatAction?.let { repeatAct ->
                        {
                            activeRepeatAction = null
                            vm.clearSelection()
                            vm.setPendingAction(repeatAct)
                            navigateToTab(BottomTab.CIRCLE)
                            launchFilePickerWithPermissions(SliceCatalog.mimeFilterFor(selectedMode, repeatAct))
                        }
                    },
                    onCopyText = { payload ->
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Lemonn Result", payload))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    onExportTextPdf = { text, name -> vm.exportTextToPdf(text, name) },
                    onExportTextDocx = { text, name -> vm.exportTextToDocx(text, name) },
                    onExportTextTxt = { text, name -> vm.exportTextToTxt(text, name) },
                    onOpenUrl = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, "Could not open link.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onBack = ::returnToCircleSection,
                    onConvertAnother = {
                        // Return straight to the active Convert / Tools / Actions section without exiting!
                        activeRepeatAction = null
                        resultIsFromHistory = false
                        vm.clearActiveResult()
                        backStack.clear()
                        backStack.add(HomeKey)
                    },
                )
            }
        },
    )

    val activeTourIdx = tourStepIndex
    if (activeTourIdx != null) {
        val currentStep = AppTourCatalog.steps[activeTourIdx]
        AppTourOverlay(
            stepIndex = activeTourIdx,
            totalSteps = AppTourCatalog.steps.size,
            step = currentStep,
            targetBounds = tourAnchors[currentStep.target],
            onBack = {
                if (activeTourIdx > 0) {
                    LemonnSound.play(SoundCue.TAB_SWITCH, HapticCue.TAB_SNAP)
                    navigateToTourStep(activeTourIdx - 1)
                }
            },
            onNext = {
                if (activeTourIdx < AppTourCatalog.steps.lastIndex) {
                    LemonnSound.play(SoundCue.TAB_SWITCH, HapticCue.TAB_SNAP)
                    navigateToTourStep(activeTourIdx + 1)
                } else {
                    LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                    finishTour()
                }
            },
            onSkip = {
                LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
                finishTour()
            },
        )
    }
    // CGI Lemon updating screen — ONLY visible during GitHub APK download, ready, or install handoff.
    val showUpdateOverlay = !updateOverlayDismissed && (
        updateState is UpdateState.Downloading ||
            updateState is UpdateState.ReadyToInstall ||
            updateState is UpdateState.Installing
        )
    if (showUpdateOverlay) {
        UpdateOverlayScreen(
            state = updateState,
            onInstallNow = { file -> UpdateManager.installUpdate(context, file) },
            onDismissToBackground = { updateOverlayDismissed = true },
        )
    }
    }
    }
}
