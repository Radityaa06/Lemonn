// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnHaptics
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.data.LemonnStore
import org.lemonn.android.engine.ConversionRunner
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.SliceAction
import org.lemonn.android.model.SliceSubfolder
import org.lemonn.android.notify.ConversionNotifier
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.saf.SafHelper

enum class PostActionNav {
    RENAME,
    RESULT,
}

class LemonnViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LemonnStore(app)

    private val _selectedMode = MutableStateFlow(CircleMode.CONVERT)
    val selectedMode: StateFlow<CircleMode> = _selectedMode.asStateFlow()

    private val _selectedSubfolder = MutableStateFlow<SliceSubfolder?>(null)
    val selectedSubfolder: StateFlow<SliceSubfolder?> = _selectedSubfolder.asStateFlow()

    private val _pickedFiles = MutableStateFlow<List<PickedFileInfo>>(emptyList())
    val pickedFiles: StateFlow<List<PickedFileInfo>> = _pickedFiles.asStateFlow()

    private val _selectedSliceId = MutableStateFlow<String?>(null)
    val selectedSliceId: StateFlow<String?> = _selectedSliceId.asStateFlow()

    private val _isWorking = MutableStateFlow(false)
    val isWorking: StateFlow<Boolean> = _isWorking.asStateFlow()

    private val _result = MutableStateFlow<ResultInfo?>(null)
    val result: StateFlow<ResultInfo?> = _result.asStateFlow()

    private val _renameError = MutableStateFlow<String?>(null)
    val renameError: StateFlow<String?> = _renameError.asStateFlow()

    private val _navEvent = MutableStateFlow<PostActionNav?>(null)
    val navEvent: StateFlow<PostActionNav?> = _navEvent.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<LemonnSettings> = _settings.asStateFlow()

    private var pendingAction: SliceAction? = null
    private var lastHistoryEntryId: String? = null
    private var activeJob: kotlinx.coroutines.Job? = null

    init {
        LemonnSound.init(app, _settings.value.soundEffectsEnabled)
    }

    fun selectMode(mode: CircleMode) {
        _selectedMode.value = mode
        _selectedSubfolder.value = null
        _selectedSliceId.value = null
        pendingAction = null
    }

    fun openSubfolder(subfolder: SliceSubfolder?) {
        _selectedSubfolder.value = subfolder
        _selectedSliceId.value = null
    }

    fun exitSubfolder() {
        _selectedSubfolder.value = null
        _selectedSliceId.value = null
    }

    fun selectSlice(id: String?) {
        _selectedSliceId.value = id
    }

    fun setPendingAction(action: SliceAction?) {
        pendingAction = action
    }

    fun consumePendingAction(): SliceAction? {
        val next = pendingAction
        pendingAction = null
        return next
    }

    fun clearNavEvent() {
        _navEvent.value = null
    }

    fun setPickedUris(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        _pickedFiles.value = uris.map { SafHelper.inspectUri(ctx, it) }
        _selectedSubfolder.value = null
    }

    fun runAction(action: SliceAction) {
        val files = _pickedFiles.value
        if (files.isEmpty() || _isWorking.value) return
        // Immediately clear any previous result/error so stale outputs can never reappear.
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        lastHistoryEntryId = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val outcome = ConversionRunner.execute(
                    context = getApplication(),
                    files = files,
                    action = action,
                    settings = _settings.value,
                )
                _result.value = outcome.result
                _renameError.value = null
                lastHistoryEntryId = outcome.historyEntry?.id
                if (outcome.historyEntry != null && _settings.value.keepHistory) {
                    val updated = listOf(outcome.historyEntry) + _history.value
                    _history.value = updated.take(100)
                    store.saveHistory(_history.value)
                }
                val r = outcome.result
                if (r.checkPassed) {
                    LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                } else {
                    LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
                }
                ConversionNotifier.notifyComplete(getApplication(), r)
                _navEvent.value = if (r.checkPassed && r.outputUri != null && r.textPayload == null) {
                    PostActionNav.RENAME
                } else {
                    PostActionNav.RESULT
                }
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
        _isWorking.value = false
        _navEvent.value = null
        LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
    }

    fun renameCurrentResult(newStem: String, onRenamed: () -> Unit) {
        val current = _result.value ?: return
        val uri = current.outputUri ?: return
        val renamed = OutputWriter.renameOutput(
            context = getApplication(),
            uri = uri,
            currentName = current.outputName,
            newStemRaw = newStem,
        )
        if (renamed == null) {
            LemonnSound.play(SoundCue.UNAVAILABLE, HapticCue.ERROR_BUZZ)
            _renameError.value = "Could not rename this file. Try a simpler name."
            return
        }
        val (newUri, newName) = renamed
        LemonnSound.play(SoundCue.RENAME_SAVE, HapticCue.LOCK_IN)
        _renameError.value = null
        _result.value = current.copy(outputUri = newUri, outputName = newName)
        val entryId = lastHistoryEntryId
        if (entryId != null) {
            val updated = _history.value.map { e ->
                if (e.id == entryId) e.copy(outputName = newName, outputUriString = newUri.toString()) else e
            }
            _history.value = updated
            store.saveHistory(updated)
        }
        onRenamed()
    }

    fun clearRenameError() {
        _renameError.value = null
    }

    private fun currentInstallSignature(): Pair<Long, Long> {
        val ctx = getApplication<Application>()
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getPackageInfo(
                    ctx.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            code to info.lastUpdateTime
        }.getOrDefault(1L to 0L)
    }

    /**
     * Returns true on first install or after any app update (including local reinstalls).
     */
    fun shouldShowGetStarted(): Boolean {
        val s = _settings.value
        val (verCode, updateTimeMs) = currentInstallSignature()
        return !s.hasCompletedIntro ||
            s.lastSeenVersionCode != verCode ||
            s.lastSeenUpdateTimeMs != updateTimeMs
    }

    fun markWelcomeNotificationSent() {
        if (_settings.value.hasSentWelcomeNotification) return
        val updated = _settings.value.copy(hasSentWelcomeNotification = true)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun trySendWelcomeNotification(): Boolean {
        if (_settings.value.hasSentWelcomeNotification) return false
        val posted = ConversionNotifier.notifyWelcome(getApplication())
        if (posted) {
            markWelcomeNotificationSent()
        }
        return posted
    }

    fun completeTour() {
        if (_settings.value.hasCompletedTour) return
        val updated = _settings.value.copy(hasCompletedTour = true)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun completeIntro() {
        val (verCode, updateTimeMs) = currentInstallSignature()
        val updated = _settings.value.copy(
            hasCompletedIntro = true,
            lastSeenVersionCode = verCode,
            lastSeenUpdateTimeMs = updateTimeMs,
        )
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun setOutputFolder(treeUri: Uri) {
        val ctx = getApplication<Application>()
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { ctx.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val updated = _settings.value.copy(
            outputTreeUri = treeUri.toString(),
            outputFolderLabel = SafHelper.friendlyFolderName(treeUri),
        )
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun toggleReplaceOriginal() {
        val next = !_settings.value.replaceOriginal
        val updated = _settings.value.copy(replaceOriginal = next)
        _settings.value = updated
        store.saveSettings(updated)
        LemonnSound.play(if (next) SoundCue.TOGGLE_ON else SoundCue.TOGGLE_OFF, HapticCue.LIGHT_TICK)
    }

    fun toggleKeepHistory() {
        val next = !_settings.value.keepHistory
        val updated = _settings.value.copy(keepHistory = next)
        _settings.value = updated
        store.saveSettings(updated)
        LemonnSound.play(if (next) SoundCue.TOGGLE_ON else SoundCue.TOGGLE_OFF, HapticCue.LIGHT_TICK)
    }

    fun toggleSoundEffects() {
        val next = !_settings.value.soundEffectsEnabled
        val updated = _settings.value.copy(soundEffectsEnabled = next)
        _settings.value = updated
        store.saveSettings(updated)
        LemonnSound.enabled = next
        LemonnHaptics.enabled = next
        if (next) LemonnSound.play(SoundCue.TOGGLE_ON, HapticCue.SLICE_POP)
    }

    fun deleteHistoryEntry(id: String) {
        val updated = _history.value.filterNot { it.id == id }
        _history.value = updated
        store.saveHistory(updated)
        LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
    }

    fun deleteHistoryEntries(ids: Set<String>) {
        if (ids.isEmpty()) return
        val updated = _history.value.filterNot { it.id in ids }
        _history.value = updated
        store.saveHistory(updated)
        LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
    }

    fun clearHistory() {
        _history.value = emptyList()
        store.clearHistory()
        LemonnSound.play(SoundCue.CLEAR_WHOOSH, HapticCue.LIGHT_TICK)
    }

    fun showResult(info: ResultInfo, historyEntryId: String? = null) {
        _result.value = info
        _renameError.value = null
        lastHistoryEntryId = historyEntryId
    }

    fun clearActiveResult() {
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        lastHistoryEntryId = null
    }

    fun clearSelection() {
        _pickedFiles.value = emptyList()
        _selectedSubfolder.value = null
        _selectedSliceId.value = null
        pendingAction = null
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
    }
}
