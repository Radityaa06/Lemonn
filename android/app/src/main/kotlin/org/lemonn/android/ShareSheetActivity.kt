// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.data.LemonnStore
import org.lemonn.android.engine.ConversionRunner
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.notify.ConversionNotifier
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.saf.SafHelper
import org.lemonn.android.ui.screens.RenameScreen
import org.lemonn.android.ui.screens.ResultScreen
import org.lemonn.android.ui.screens.ShareSheetScreen
import org.lemonn.android.ui.theme.LemonnTheme

private enum class ShareFlowStep { SHEET, RENAME, RESULT }

/**
 * Receives ACTION_SEND and ACTION_SEND_MULTIPLE shares from other apps
 * and presents the dimmed Lemonn Circle sheet over the calling app.
 */
class ShareSheetActivity : ComponentActivity() {
    private val incomingFiles = mutableStateOf<List<PickedFileInfo>>(emptyList())
    private val shareSessionKey = mutableStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingFiles.value = extractSharedFiles(intent)
        shareSessionKey.value += 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        incomingFiles.value = extractSharedFiles(intent)
        val store = LemonnStore(this)

        setContent {
            LemonnTheme {
                val sharedFiles by incomingFiles
                val sessionKey by shareSessionKey
                val settings = remember(sessionKey) {
            store.loadSettings().also { LemonnSound.init(this@ShareSheetActivity, it.soundEffectsEnabled) }
        }
                val scope = rememberCoroutineScope()
                var step by remember(sessionKey) { mutableStateOf(ShareFlowStep.SHEET) }
                var selectedMode by remember(sessionKey) { mutableStateOf(CircleMode.CONVERT) }
                val initialSlice = remember(sharedFiles, sessionKey) {
                    SliceCatalog.slicesFor(CircleMode.CONVERT, sharedFiles.firstOrNull())
                        .firstOrNull { it.enabled }?.id
                }
                var selectedSliceId by remember(sessionKey) { mutableStateOf(initialSlice) }
                var isWorking by remember(sessionKey) { mutableStateOf(false) }
                var completedResult by remember(sessionKey) { mutableStateOf<ResultInfo?>(null) }
                var lastHistoryId by remember(sessionKey) { mutableStateOf<String?>(null) }
                var renameError by remember(sessionKey) { mutableStateOf<String?>(null) }

                BackHandler(enabled = step != ShareFlowStep.SHEET) {
                    renameError = null
                    step = ShareFlowStep.SHEET
                }

                Crossfade(targetState = step, label = "shareFlow") { currentStep ->
                    when (currentStep) {
                        ShareFlowStep.RENAME -> {
                            val r = completedResult
                            if (r != null && r.outputUri != null) {
                                RenameScreen(
                                    currentOutputName = r.outputName,
                                    formattedSize = r.formattedSize,
                                    errorMessage = renameError,
                                    onSaveName = { newStem ->
                                        val renamed = OutputWriter.renameOutput(
                                            context = this@ShareSheetActivity,
                                            uri = r.outputUri,
                                            currentName = r.outputName,
                                            newStemRaw = newStem,
                                        )
                                        if (renamed == null) {
                                            LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
                                            renameError = "Could not rename this file. Try a simpler name."
                                        } else {
                                            val (newUri, newName) = renamed
                                            LemonnSound.play(SoundCue.RENAME_SAVE, HapticCue.LOCK_IN)
                                            renameError = null
                                            completedResult = r.copy(outputUri = newUri, outputName = newName)
                                            val id = lastHistoryId
                                            if (id != null && settings.keepHistory) {
                                                val updated = store.loadHistory().map { e ->
                                                    if (e.id == id) e.copy(outputName = newName, outputUriString = newUri.toString()) else e
                                                }
                                                store.saveHistory(updated)
                                            }
                                            step = ShareFlowStep.RESULT
                                        }
                                    },
                                    onSkip = {
                                        renameError = null
                                        step = ShareFlowStep.RESULT
                                    },
                                )
                            }
                        }

                        ShareFlowStep.RESULT -> {
                            val r = completedResult ?: return@Crossfade
                            ResultScreen(
                                result = r,
                                onShare = {
                                    val uri = r.outputUri ?: return@ResultScreen
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = r.outputMimeType ?: "*/*"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    startActivity(Intent.createChooser(shareIntent, "Share ${r.outputName}"))
                                },
                                onOpen = {
                                    val uri = r.outputUri ?: return@ResultScreen
                                    val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, r.outputMimeType ?: "*/*")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { startActivity(openIntent) }
                                        .onFailure {
                                            Toast.makeText(this@ShareSheetActivity, "No app found to open this file.", Toast.LENGTH_SHORT).show()
                                        }
                                },
                                onRename = if (r.checkPassed && r.outputUri != null) {
                                    {
                                        renameError = null
                                        step = ShareFlowStep.RENAME
                                    }
                                } else {
                                    null
                                },
                                onCopyText = { payload ->
                                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("Lemonn Result", payload))
                                    Toast.makeText(this@ShareSheetActivity, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                onBack = {
                                    completedResult = null
                                    renameError = null
                                    step = ShareFlowStep.SHEET
                                },
                                onConvertAnother = {
                                    completedResult = null
                                    renameError = null
                                    step = ShareFlowStep.SHEET
                                },
                            )
                        }

                        ShareFlowStep.SHEET -> {
                            val presets = remember(sessionKey) { store.loadPresets() }
                            fun executeShareAction(action: org.lemonn.android.model.SliceAction, targetBytes: Long? = null) {
                                if (sharedFiles.isEmpty() || isWorking) return
                                if (action == org.lemonn.android.model.SliceAction.DIRECT_SHARE) {
                                    val first = sharedFiles.first()
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = first.mimeType
                                        putExtra(Intent.EXTRA_STREAM, first.uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    startActivity(Intent.createChooser(shareIntent, "Share ${first.displayName}"))
                                    return
                                }
                                if (action == org.lemonn.android.model.SliceAction.DIRECT_OPEN) {
                                    val first = sharedFiles.first()
                                    val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(first.uri, first.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { startActivity(openIntent) }
                                        .onFailure {
                                            Toast.makeText(this@ShareSheetActivity, "No app found to open this file.", Toast.LENGTH_SHORT).show()
                                        }
                                    return
                                }
                                val interactiveActions = setOf(
                                    org.lemonn.android.model.SliceAction.IMAGE_EDIT,
                                    org.lemonn.android.model.SliceAction.PDF_ESIGN,
                                    org.lemonn.android.model.SliceAction.PDF_WATERMARK,
                                    org.lemonn.android.model.SliceAction.PDF_MANAGE_PAGES,
                                    org.lemonn.android.model.SliceAction.VIDEO_TRIM_CUSTOM,
                                    org.lemonn.android.model.SliceAction.AUDIO_TRIM_CUSTOM,
                                    org.lemonn.android.model.SliceAction.QR_GENERATE,
                                    org.lemonn.android.model.SliceAction.DOC_SCAN,
                                    org.lemonn.android.model.SliceAction.ZIP_ENCRYPT,
                                    org.lemonn.android.model.SliceAction.ZIP_DECRYPT,
                                    org.lemonn.android.model.SliceAction.ID_CARD_PDF,
                                    org.lemonn.android.model.SliceAction.AUDIO_STUDIO,
                                    org.lemonn.android.model.SliceAction.VIDEO_COMPRESS_MB,
                                    org.lemonn.android.model.SliceAction.VAULT,
                                    org.lemonn.android.model.SliceAction.FIND_DUPLICATES,
                                )
                                if (action in interactiveActions) {
                                    val launch = Intent(this@ShareSheetActivity, MainActivity::class.java).apply {
                                        putExtra(MainActivity.EXTRA_HANDOFF_ACTION, action.name)
                                        putParcelableArrayListExtra(
                                            MainActivity.EXTRA_HANDOFF_URIS,
                                            ArrayList(sharedFiles.map { it.uri }),
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    }
                                    startActivity(launch)
                                    finish()
                                    return
                                }
                                isWorking = true
                                scope.launch {
                                    val outcome = ConversionRunner.execute(
                                        context = this@ShareSheetActivity,
                                        files = sharedFiles,
                                        action = action,
                                        settings = settings,
                                        overrideTargetBytes = targetBytes,
                                    )
                                    lastHistoryId = outcome.historyEntry?.id
                                    if (outcome.historyEntry != null && settings.keepHistory) {
                                        val existing = store.loadHistory()
                                        store.saveHistory((listOf(outcome.historyEntry) + existing).take(100))
                                    }
                                    isWorking = false
                                    completedResult = outcome.result
                                    if (outcome.result.checkPassed) {
                                        LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                                    } else {
                                        LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
                                    }
                                    ConversionNotifier.notifyComplete(this@ShareSheetActivity, outcome.result)
                                    renameError = null
                                    step = if (outcome.result.checkPassed && outcome.result.outputUri != null && outcome.result.textPayload == null) {
                                        ShareFlowStep.RENAME
                                    } else {
                                        ShareFlowStep.RESULT
                                    }
                                }
                            }
                            ShareSheetScreen(
                                file = sharedFiles.firstOrNull(),
                                fileCount = sharedFiles.size,
                                selectedMode = selectedMode,
                                selectedSliceId = selectedSliceId,
                                isWorking = isWorking,
                                presets = presets,
                                onPresetTap = { preset ->
                                    val act = runCatching {
                                        org.lemonn.android.model.SliceAction.valueOf(preset.actionName)
                                    }.getOrNull() ?: return@ShareSheetScreen
                                    executeShareAction(act, preset.targetBytes)
                                },
                                onSelectMode = { mode ->
                                    selectedMode = mode
                                    selectedSliceId = SliceCatalog.slicesFor(mode, sharedFiles.firstOrNull())
                                        .firstOrNull { it.enabled }?.id
                                },
                                onSliceTap = { slice ->
                                    if (slice.enabled && !isWorking) selectedSliceId = slice.id
                                },
                                onPrimaryAction = { slice ->
                                    val action = slice.action ?: return@ShareSheetScreen
                                    executeShareAction(action, null)
                                },
                                onDismiss = { finish() },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun extractSharedFiles(intent: Intent?): List<PickedFileInfo> {
        if (intent == null) return emptyList()
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(getParcelableUri(intent, Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> getParcelableUriList(intent, Intent.EXTRA_STREAM)
            else -> emptyList()
        }
        return uris.map { SafHelper.inspectUri(this, it, intent.type) }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent, key: String): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
    }
}
