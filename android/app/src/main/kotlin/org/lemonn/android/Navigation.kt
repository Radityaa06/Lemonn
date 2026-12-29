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
import org.lemonn.android.ui.screens.GuideScreen
import org.lemonn.android.ui.screens.HistoryScreen
import org.lemonn.android.ui.screens.HomeScreen
import org.lemonn.android.ui.screens.IntroScreen
import org.lemonn.android.ui.screens.PdfPagesScreen
import org.lemonn.android.ui.screens.RenameScreen
import org.lemonn.android.ui.screens.ResultScreen
import org.lemonn.android.ui.screens.SettingsScreen
import org.lemonn.android.ui.screens.UpdateOverlayScreen
import org.lemonn.android.ui.screens.VideoTrimScreen
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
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
fun MainNavigation(vm: LemonnViewModel = viewModel()) {
    val context = LocalContext.current
    // Always start on the CGI opening screen on cold launch.
    // The "Get started" intro cards only appear on first install, after an update, or via Settings.
    val needsGetStartedOnLaunch = remember { vm.shouldShowGetStarted() }
    var introModeIsManual by remember { mutableStateOf(false) }
    val backStack = rememberNavBackStack(IntroKey)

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
    var updateOverlayDismissed by remember { mutableStateOf(false) }
    var targetSizeAction by remember { mutableStateOf<SliceAction?>(null) }
    var activeRepeatAction by remember { mutableStateOf<SliceAction?>(null) }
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
                vm.clearNavEvent()
                showSingleOutcome(RenameKey)
            }
            PostActionNav.RESULT -> {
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
            SliceAction.PDF_MANAGE_PAGES -> {
                backStack.add(PdfPagesKey)
            }
            SliceAction.VIDEO_TRIM_CUSTOM -> {
                backStack.add(VideoTrimKey)
            }
            SliceAction.IMAGE_COMPRESS_200KB, SliceAction.PDF_COMPRESS -> {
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
            title = if (actionForSize == SliceAction.PDF_COMPRESS) "Compress PDF to size" else "Compress image to size",
            initialBytes = 200L * 1024L,
            onDismiss = { targetSizeAction = null },
            onConfirm = { bytes, saveAsPreset ->
                targetSizeAction = null
                if (saveAsPreset) {
                    val prefix = if (actionForSize == SliceAction.PDF_COMPRESS) "PDF" else "JPG"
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
                                SliceAction.PDF_MANAGE_PAGES -> {
                                    backStack.add(PdfPagesKey)
                                }
                                SliceAction.VIDEO_TRIM_CUSTOM -> {
                                    backStack.add(VideoTrimKey)
                                }
                                SliceAction.IMAGE_COMPRESS_200KB, SliceAction.PDF_COMPRESS -> {
                                    targetSizeAction = action
                                }
                                else -> vm.runAction(action)
                            }
                        }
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
                    VideoTrimScreen(
                        file = videoFile,
                        isWorking = isWorking,
                        onRunTrim = { startMs, endMs, target ->
                            vm.runVideoTrim(startMs, endMs, target)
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
                    onConvertAnother = {
                        activeRepeatAction = null
                        vm.clearSelection()
                        navigateToTab(BottomTab.CIRCLE)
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
