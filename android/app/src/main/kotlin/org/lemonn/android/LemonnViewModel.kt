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
import org.lemonn.android.engine.AndroidMediaTarget
import org.lemonn.android.engine.ArchiveEngine
import org.lemonn.android.engine.ConversionRunner
import org.lemonn.android.engine.CropPreset
import org.lemonn.android.engine.PhotoEditParams
import org.lemonn.android.engine.DocumentEngine
import org.lemonn.android.engine.ImageEngine
import org.lemonn.android.engine.MediaEngine
import org.lemonn.android.engine.OutputVerifier
import org.lemonn.android.engine.PdfEngine
import org.lemonn.android.engine.VisionEngine
import org.lemonn.android.model.BatchProgress
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.LemonnPreset
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.ResultInfo
import org.lemonn.android.model.SliceAction
import org.lemonn.android.model.SliceSubfolder
import org.lemonn.android.notify.ConversionNotifier
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.saf.SafHelper
import java.util.UUID

enum class PostActionNav {
    RENAME,
    RESULT,
}

class LemonnViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        // Process-scoped: resets to false ONLY when the app is fully closed from Recents / killed by OS.
        @Volatile
        var hasPlayedColdSplash: Boolean = false
    }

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

    private val _batchProgress = MutableStateFlow<BatchProgress?>(null)
    val batchProgress: StateFlow<BatchProgress?> = _batchProgress.asStateFlow()

    private val _result = MutableStateFlow<ResultInfo?>(null)
    val result: StateFlow<ResultInfo?> = _result.asStateFlow()

    private val _renameError = MutableStateFlow<String?>(null)
    val renameError: StateFlow<String?> = _renameError.asStateFlow()

    private val _navEvent = MutableStateFlow<PostActionNav?>(null)
    val navEvent: StateFlow<PostActionNav?> = _navEvent.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _presets = MutableStateFlow(store.loadPresets())
    val presets: StateFlow<List<LemonnPreset>> = _presets.asStateFlow()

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

    private val multiInputActions = setOf(
        SliceAction.TO_PDF,
        SliceAction.TO_ZIP,
        SliceAction.TO_TAR,
        SliceAction.TO_TGZ,
        SliceAction.PDF_MERGE,
        SliceAction.ZIP_ENCRYPT,
        SliceAction.OCR_TEXT,
    )

    fun runAction(action: SliceAction, targetBytes: Long? = null) {
        val files = _pickedFiles.value
        if (files.isEmpty() || _isWorking.value) return
        // Immediately clear any previous result/error so stale outputs can never reappear.
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        lastHistoryEntryId = null
        _isWorking.value = true

        val runAsBatch = files.size > 1 && action !in multiInputActions
        if (!runAsBatch) {
            _batchProgress.value = null
            activeJob = viewModelScope.launch {
                try {
                    val outcome = ConversionRunner.execute(
                        context = getApplication(),
                        files = files,
                        action = action,
                        settings = _settings.value,
                        overrideTargetBytes = targetBytes,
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
            return
        }

        // Batch conversion with one unified progress bar and instant cancellation!
        activeJob = viewModelScope.launch {
            var okCount = 0
            var failCount = 0
            var totalBytes = 0L
            val succeededNames = mutableListOf<String>()
            val failedNames = mutableListOf<String>()
            val newHistory = mutableListOf<HistoryEntry>()
            try {
                files.forEachIndexed { idx, file ->
                    _batchProgress.value = BatchProgress(
                        current = idx + 1,
                        total = files.size,
                        currentName = file.displayName,
                    )
                    val outcome = ConversionRunner.execute(
                        context = getApplication(),
                        files = listOf(file),
                        action = action,
                        settings = _settings.value,
                        overrideTargetBytes = targetBytes,
                    )
                    if (outcome.result.checkPassed) {
                        okCount++
                        totalBytes += outcome.result.outputSizeBytes
                        succeededNames += outcome.result.outputName
                        outcome.historyEntry?.let { newHistory += it }
                    } else {
                        failCount++
                        failedNames += "${file.displayName}: ${outcome.result.errorMessage ?: "failed"}"
                    }
                }
                if (newHistory.isNotEmpty() && _settings.value.keepHistory) {
                    val updated = newHistory.reversed() + _history.value
                    _history.value = updated.take(100)
                    store.saveHistory(_history.value)
                }
                val summary = buildString {
                    appendLine("Converted $okCount of ${files.size} file(s)")
                    if (failCount > 0) appendLine("Failed: $failCount")
                    if (succeededNames.isNotEmpty()) {
                        appendLine()
                        succeededNames.take(15).forEach { appendLine("✓ $it") }
                        if (succeededNames.size > 15) appendLine("…and ${succeededNames.size - 15} more")
                    }
                    if (failedNames.isNotEmpty()) {
                        appendLine()
                        failedNames.take(8).forEach { appendLine("✕ $it") }
                    }
                }.trim()
                val res = ResultInfo(
                    outputName = "$okCount/${files.size} files",
                    outputSizeBytes = totalBytes,
                    savedLocation = _settings.value.outputFolderLabel,
                    checkPassed = okCount > 0,
                    checkLabel = if (failCount == 0) "All passed" else "$okCount ok · $failCount failed",
                    textPayload = summary,
                    textPayloadLabel = "Batch summary",
                    errorMessage = if (okCount == 0) summary else null,
                )
                _result.value = res
                if (res.checkPassed) {
                    LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                } else {
                    LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
                }
                ConversionNotifier.notifyComplete(getApplication(), res)
                _navEvent.value = PostActionNav.RESULT
            } finally {
                _batchProgress.value = null
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runPdfPagesSave(orderedIndices: List<Int>, summaryLabel: String) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "pdf" }
                val outName = "${stem}_pages.pdf"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/pdf", _settings.value)
                    try {
                        target.openStream().use { out ->
                            PdfEngine.writeSelectedPagesPdf(ctx, primary.uri, orderedIndices, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/pdf", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/pdf")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, summaryLabel, System.currentTimeMillis(), target.uri.toString(), "application/pdf", check.sizeBytes, true, target.folderLabel, SliceAction.PDF_MANAGE_PAGES.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Could not save PDF.") to null
                    }
                }
                _result.value = outcome.first
                lastHistoryEntryId = outcome.second?.id
                if (outcome.second != null && _settings.value.keepHistory) {
                    val updated = listOf(outcome.second!!) + _history.value
                    _history.value = updated.take(100)
                    store.saveHistory(_history.value)
                }
                if (outcome.first.checkPassed) {
                    LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                } else {
                    LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
                }
                ConversionNotifier.notifyComplete(ctx, outcome.first)
                _navEvent.value = if (outcome.first.checkPassed && outcome.first.outputUri != null) PostActionNav.RENAME else PostActionNav.RESULT
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runPdfSplitAll() {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "pdf" }
                val outName = "${stem}_split.zip"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/zip", _settings.value)
                    try {
                        var count = 0
                        target.openStream().use { out ->
                            count = PdfEngine.splitAllPagesToZip(ctx, primary.uri, stem, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/zip", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/zip")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Split $count pages", System.currentTimeMillis(), target.uri.toString(), "application/zip", check.sizeBytes, true, target.folderLabel, SliceAction.PDF_MANAGE_PAGES.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Could not split PDF.") to null
                    }
                }
                _result.value = outcome.first
                lastHistoryEntryId = outcome.second?.id
                if (outcome.second != null && _settings.value.keepHistory) {
                    val updated = listOf(outcome.second!!) + _history.value
                    _history.value = updated.take(100)
                    store.saveHistory(_history.value)
                }
                if (outcome.first.checkPassed) {
                    LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
                } else {
                    LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
                }
                ConversionNotifier.notifyComplete(ctx, outcome.first)
                _navEvent.value = if (outcome.first.checkPassed && outcome.first.outputUri != null) PostActionNav.RENAME else PostActionNav.RESULT
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runVideoTrim(startMs: Long, endMs: Long, targetSpec: AndroidMediaTarget, exportWav: Boolean = false) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "clip" }
                val ext = if (exportWav) "wav" else targetSpec.extension
                val mime = if (exportWav) "audio/wav" else targetSpec.mimeType
                val label = if (exportWav) "WAV" else targetSpec.label
                val outName = "${stem}_trimmed.$ext"
                val target = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    OutputWriter.createTarget(ctx, outName, mime, _settings.value)
                }
                val outcome = try {
                    if (exportWav) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            target.openStream().use { out ->
                                MediaEngine.trimAudioToWav(ctx, primary.uri, startMs, endMs, out)
                            }
                        }
                    } else {
                        target.openStream().use { out ->
                            MediaEngine.transcode(
                                context = ctx,
                                inputUri = primary.uri,
                                target = targetSpec,
                                outputStream = out,
                                overrideStartMs = startMs,
                                overrideEndMs = endMs,
                            )
                        }
                    }
                    target.finalize()
                    val check = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        OutputVerifier.verify(ctx, target.uri, mime, target.displayName)
                    }
                    if (!check.passed) {
                        target.deleteOnFailure()
                        ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes) to null
                    } else {
                        val secs = String.format(java.util.Locale.US, "%.1fs", (endMs - startMs) / 1000.0)
                        val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, mime, inputSizeBytes = primary.sizeBytes)
                        val actName = if (primary.category == org.lemonn.android.model.FileCategory.AUDIO) SliceAction.AUDIO_TRIM_CUSTOM.name else SliceAction.VIDEO_TRIM_CUSTOM.name
                        val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Trimmed $secs ($label)", System.currentTimeMillis(), target.uri.toString(), mime, check.sizeBytes, true, target.folderLabel, actName)
                        r to h
                    }
                } catch (t: Throwable) {
                    target.deleteOnFailure()
                    ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Trim failed.", inputSizeBytes = primary.sizeBytes) to null
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    private fun finishCustomOutcome(ctx: Application, outcome: Pair<ResultInfo, HistoryEntry?>) {
        _result.value = outcome.first
        lastHistoryEntryId = outcome.second?.id
        if (outcome.second != null && _settings.value.keepHistory) {
            val updated = listOf(outcome.second!!) + _history.value
            _history.value = updated.take(100)
            store.saveHistory(_history.value)
        }
        if (outcome.first.checkPassed) {
            LemonnSound.play(SoundCue.SUCCESS, HapticCue.SUCCESS)
        } else {
            LemonnSound.play(SoundCue.ERROR, HapticCue.ERROR_BUZZ)
        }
        ConversionNotifier.notifyComplete(ctx, outcome.first)
        _navEvent.value = if (outcome.first.checkPassed && outcome.first.outputUri != null && outcome.first.textPayload == null) {
            PostActionNav.RENAME
        } else {
            PostActionNav.RESULT
        }
    }

    fun runQrGenerate(payload: String, stem: String) {
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val outName = "${stem.ifEmpty { "lemonn_qr" }}.png"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "image/png", _settings.value)
                    try {
                        val bmp = VisionEngine.generateQrBitmap(payload, sizePx = 768)
                        try {
                            target.openStream().use { out ->
                                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                                out.flush()
                            }
                        } finally {
                            bmp.recycle()
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "image/png", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "image/png")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "QR code PNG", System.currentTimeMillis(), target.uri.toString(), "image/png", check.sizeBytes, true, target.folderLabel, SliceAction.QR_GENERATE.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "QR generation failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runDocumentScanPdf(pages: List<android.graphics.Bitmap>) {
        if (pages.isEmpty() || _isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val outName = "lemonn_scan_${System.currentTimeMillis() / 1000}.pdf"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/pdf", _settings.value)
                    try {
                        target.openStream().use { out ->
                            PdfEngine.imagesToEnhancedPdf(pages, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/pdf", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/pdf")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Scanned ${pages.size} page(s)", System.currentTimeMillis(), target.uri.toString(), "application/pdf", check.sizeBytes, true, target.folderLabel, SliceAction.DOC_SCAN.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Scan PDF failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runPhotoEdit(params: PhotoEditParams) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "photo" }
                val ext = params.outputFormat.extension
                val mime = params.outputFormat.mimeType
                val outName = "${stem}_edited.$ext"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, mime, _settings.value)
                    try {
                        target.openStream().use { out ->
                            ImageEngine.editAndSaveImage(ctx, primary.uri, params, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, mime, target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes) to null
                        } else {
                            val tags = params.activeEditTags()
                            val summary = if (tags.isEmpty()) "Edited (${params.outputFormat.label})" else "Edited (${tags.take(3).joinToString(", ")})"
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, mime, inputSizeBytes = primary.sizeBytes)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, summary, System.currentTimeMillis(), target.uri.toString(), mime, check.sizeBytes, true, target.folderLabel, SliceAction.IMAGE_EDIT.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Photo edit failed.", inputSizeBytes = primary.sizeBytes) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runPdfSignOrWatermark(
        pageIndex: Int,
        sigBitmap: android.graphics.Bitmap?,
        normX: Float,
        normY: Float,
        watermark: String,
    ) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "pdf" }
                val outName = "${stem}_signed.pdf"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/pdf", _settings.value)
                    try {
                        target.openStream().use { out ->
                            PdfEngine.signAndWatermarkPdf(
                                context = ctx,
                                inputUri = primary.uri,
                                targetPageIndex = pageIndex,
                                signatureBitmap = sigBitmap,
                                normX = normX,
                                normY = normY,
                                watermarkText = watermark,
                                outputStream = out,
                            )
                        }
                        sigBitmap?.recycle()
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/pdf", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/pdf", inputSizeBytes = primary.sizeBytes)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Signed / watermarked PDF", System.currentTimeMillis(), target.uri.toString(), "application/pdf", check.sizeBytes, true, target.folderLabel, SliceAction.PDF_ESIGN.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        sigBitmap?.recycle()
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Could not sign PDF.", inputSizeBytes = primary.sizeBytes) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runZipEncrypt(password: String) {
        val files = _pickedFiles.value
        if (files.isEmpty() || _isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = files.first().displayName.substringBeforeLast('.').ifEmpty { "archive" }
                val outName = "${stem}_locked.zip"
                val totalIn = files.sumOf { it.sizeBytes }
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/zip", _settings.value)
                    try {
                        target.openStream().use { out ->
                            ArchiveEngine.encryptZipAes256(ctx, files, password, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/zip", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = totalIn) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, "AES-256 locked", target.uri, "application/zip", inputSizeBytes = totalIn)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Locked ZIP (AES-256)", System.currentTimeMillis(), target.uri.toString(), "application/zip", check.sizeBytes, true, target.folderLabel, SliceAction.ZIP_ENCRYPT.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "ZIP encryption failed.", inputSizeBytes = totalIn) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runZipDecrypt(password: String) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        val summary = ArchiveEngine.decryptZipSafely(ctx, primary.uri, password, _settings.value)
                        val report = buildString {
                            appendLine("Decrypted ${summary.extractedCount} file(s)")
                            appendLine("Saved to: ${summary.folderLabel}")
                            appendLine()
                            summary.namesPreview.forEach { appendLine("• $it") }
                        }.trim()
                        val r = ResultInfo(primary.displayName, summary.totalBytes, summary.folderLabel, true, "Unlocked (${summary.extractedCount} files)", textPayload = report, textPayloadLabel = "Decrypted files", inputSizeBytes = primary.sizeBytes)
                        val h = HistoryEntry(UUID.randomUUID().toString(), primary.displayName, "Decrypted ${summary.extractedCount} files", System.currentTimeMillis(), sizeBytes = summary.totalBytes, checkPassed = true, savedLocation = summary.folderLabel, actionName = SliceAction.ZIP_DECRYPT.name)
                        r to h
                    } catch (t: Throwable) {
                        ResultInfo(primary.displayName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Wrong password or unreadable ZIP.", inputSizeBytes = primary.sizeBytes) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun exportTextToPdf(text: String, sourceName: String) {
        if (text.isBlank() || _isWorking.value) return
        _isWorking.value = true
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = sourceName.substringBeforeLast('.').ifEmpty { "ocr_scan" }
                val outName = "${stem}_ocr.pdf"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/pdf", _settings.value)
                    try {
                        target.openStream().use { out -> PdfEngine.writeTextToPdf(text, stem, out) }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/pdf", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/pdf")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "OCR → PDF", System.currentTimeMillis(), target.uri.toString(), "application/pdf", check.sizeBytes, true, target.folderLabel, SliceAction.OCR_TO_PDF.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "PDF export failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun exportTextToDocx(text: String, sourceName: String) {
        if (text.isBlank() || _isWorking.value) return
        _isWorking.value = true
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = sourceName.substringBeforeLast('.').ifEmpty { "ocr_scan" }
                val outName = "${stem}_ocr.docx"
                val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, mime, _settings.value)
                    try {
                        target.openStream().use { out -> DocumentEngine.writeTextToDocx(text, stem, out) }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, mime, target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, mime)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "OCR → DOCX", System.currentTimeMillis(), target.uri.toString(), mime, check.sizeBytes, true, target.folderLabel, SliceAction.OCR_TO_DOCX.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "DOCX export failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun exportTextToTxt(text: String, sourceName: String) {
        if (text.isBlank() || _isWorking.value) return
        _isWorking.value = true
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = sourceName.substringBeforeLast('.').ifEmpty { "ocr_scan" }
                val outName = "${stem}_ocr.txt"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "text/plain", _settings.value)
                    try {
                        target.openStream().use { out ->
                            out.write(text.toByteArray(Charsets.UTF_8))
                            out.flush()
                        }
                        target.finalize()
                        val size = text.toByteArray(Charsets.UTF_8).size.toLong()
                        val r = ResultInfo(target.displayName, size, target.folderLabel, true, "Passed (TXT)", target.uri, "text/plain")
                        val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "OCR → TXT", System.currentTimeMillis(), target.uri.toString(), "text/plain", size, true, target.folderLabel, SliceAction.DOC_TO_TXT.name)
                        r to h
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "TXT export failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun runPassportSheet(copies: Int, params: PhotoEditParams) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "passport" }
                val outName = "${stem}_sheet_${copies}up.jpg"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "image/jpeg", _settings.value)
                    try {
                        target.openStream().use { out ->
                            ImageEngine.createPassportSheet(ctx, primary.uri, copies, params, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "image/jpeg", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "image/jpeg", inputSizeBytes = primary.sizeBytes)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Passport sheet (${copies}-up)", System.currentTimeMillis(), target.uri.toString(), "image/jpeg", check.sizeBytes, true, target.folderLabel, SliceAction.IMAGE_EDIT.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Passport sheet failed.", inputSizeBytes = primary.sizeBytes) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runIdCardPdf(front: android.graphics.Bitmap, back: android.graphics.Bitmap?) {
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val outName = "lemonn_idcard_${System.currentTimeMillis() / 1000}.pdf"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "application/pdf", _settings.value)
                    try {
                        target.openStream().use { out ->
                            PdfEngine.createIdCardPdf(front, back, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "application/pdf", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "application/pdf")
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "ID Card A4 PDF", System.currentTimeMillis(), target.uri.toString(), "application/pdf", check.sizeBytes, true, target.folderLabel, SliceAction.ID_CARD_PDF.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "ID card PDF failed.") to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun runAudioStudio(gain: Float, normalize: Boolean, speed: Float) {
        val primary = _pickedFiles.value.firstOrNull() ?: return
        if (_isWorking.value) return
        _result.value = null
        _renameError.value = null
        _navEvent.value = null
        _isWorking.value = true
        activeJob = viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val stem = primary.displayName.substringBeforeLast('.').ifEmpty { "audio" }
                val outName = "${stem}_studio.wav"
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val target = OutputWriter.createTarget(ctx, outName, "audio/wav", _settings.value)
                    try {
                        target.openStream().use { out ->
                            MediaEngine.processAudioStudioToWav(ctx, primary.uri, gain, normalize, speed, out)
                        }
                        target.finalize()
                        val check = OutputVerifier.verify(ctx, target.uri, "audio/wav", target.displayName)
                        if (!check.passed) {
                            target.deleteOnFailure()
                            ResultInfo(target.displayName, 0L, target.folderLabel, false, check.label, errorMessage = check.error, inputSizeBytes = primary.sizeBytes) to null
                        } else {
                            val r = ResultInfo(target.displayName, check.sizeBytes, target.folderLabel, true, check.label, target.uri, "audio/wav", inputSizeBytes = primary.sizeBytes)
                            val h = HistoryEntry(UUID.randomUUID().toString(), target.displayName, "Audio Studio (${(gain * 100).toInt()}%, ${speed}×)", System.currentTimeMillis(), target.uri.toString(), "audio/wav", check.sizeBytes, true, target.folderLabel, SliceAction.AUDIO_STUDIO.name)
                            r to h
                        }
                    } catch (t: Throwable) {
                        target.deleteOnFailure()
                        ResultInfo(outName, 0L, _settings.value.outputFolderLabel, false, "Failed", errorMessage = t.message ?: "Audio Studio failed.", inputSizeBytes = primary.sizeBytes) to null
                    }
                }
                finishCustomOutcome(ctx, outcome)
            } finally {
                _isWorking.value = false
                activeJob = null
            }
        }
    }

    fun setLanguage(languageCode: String) {
        val updated = _settings.value.copy(languageCode = languageCode)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun addPreset(label: String, action: SliceAction, targetBytes: Long? = null) {
        val clean = label.trim().take(24)
        if (clean.isEmpty()) return
        val next = listOf(
            LemonnPreset(
                id = UUID.randomUUID().toString(),
                label = clean,
                actionName = action.name,
                targetBytes = targetBytes,
            ),
        ) + _presets.value.filterNot { it.label.equals(clean, ignoreCase = true) }
        _presets.value = next.take(12)
        store.savePresets(_presets.value)
    }

    fun deletePreset(id: String) {
        val next = _presets.value.filterNot { it.id == id }
        _presets.value = next
        store.savePresets(next)
    }

    fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
        _batchProgress.value = null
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
