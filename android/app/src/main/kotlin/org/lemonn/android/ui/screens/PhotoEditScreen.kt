// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.engine.AutoEnhanceResult
import org.lemonn.android.engine.CropPreset
import org.lemonn.android.engine.ImageEngine
import org.lemonn.android.engine.PassportBgColor
import org.lemonn.android.engine.PhotoEditParams
import org.lemonn.android.engine.PhotoFilterPreset
import org.lemonn.android.engine.PhotoOutputFormat
import org.lemonn.android.engine.PhotoResizeMode
import org.lemonn.android.engine.RedactBox
import org.lemonn.android.engine.WatermarkColor
import org.lemonn.android.engine.WatermarkPosition
import org.lemonn.android.model.PickedFileInfo
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.ui.components.BeforeAfterSlider
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val StageBg = Color(0xFF1A1917)
private val DockBg = Color(0xFF252320)
private val SurfaceDark = Color(0xFF312E2A)
private val BorderDark = Color(0xFF47433D)
private val MutedText = Color(0xFFB7B1A6)

private enum class StudioTab(val label: String) {
    CROP("Crop"),
    TUNE("Tune"),
    FILTERS("Filters"),
    MARK("Mark"),
    EXPORT("Export"),
}

@Composable
fun PhotoEditScreen(
    file: PickedFileInfo,
    isWorking: Boolean,
    onSave: (PhotoEditParams) -> Unit,
    onSavePassportSheet: (copies: Int, params: PhotoEditParams) -> Unit = { _, _ -> },
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var params by remember { mutableStateOf(PhotoEditParams()) }
    var activeTab by remember { mutableStateOf(StudioTab.CROP) }
    var compareSplit by remember { mutableStateOf(true) }
    var redactMode by remember { mutableStateOf(false) }

    var sourceDims by remember(file.uri) { mutableStateOf(0 to 0) }
    var basePreview by remember(file.uri) { mutableStateOf<Bitmap?>(null) }
    var autoEnhance by remember(file.uri) { mutableStateOf<AutoEnhanceResult?>(null) }
    var filterThumbs by remember(file.uri) { mutableStateOf<Map<PhotoFilterPreset, Bitmap>>(emptyMap()) }
    var croppedBefore by remember { mutableStateOf<Bitmap?>(null) }
    var livePreview by remember { mutableStateOf<Bitmap?>(null) }
    var estimatedBytes by remember { mutableStateOf<Long?>(null) }

    // Keep local text inputs for exact W × H so typing doesn't jump mid-number
    var widthInput by remember { mutableStateOf("") }
    var heightInput by remember { mutableStateOf("") }

    // Load preview bitmap, real full-res dimensions, Auto Enhance stats, and 8 filter thumbnails
    LaunchedEffect(file.uri) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(file.uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, bounds)
                }
                val full = ImageEngine.loadBitmap(context, file.uri)
                val realW = if (bounds.outWidth > 0) full.width.coerceAtLeast(bounds.outWidth.takeIf { it <= 4096 } ?: full.width) else full.width
                val realH = if (bounds.outHeight > 0) full.height.coerceAtLeast(bounds.outHeight.takeIf { it <= 4096 } ?: full.height) else full.height
                // Use loaded bitmap dimensions so exact output size matches what ImageEngine actually saves
                val maxS = 960f
                val s = minOf(1f, maxS / maxOf(full.width, full.height).coerceAtLeast(1).toFloat())
                val preview = if (s < 1f) {
                    Bitmap.createScaledBitmap(
                        full,
                        (full.width * s).toInt().coerceAtLeast(1),
                        (full.height * s).toInt().coerceAtLeast(1),
                        true,
                    ).also { if (it !== full) full.recycle() }
                } else {
                    full
                }
                val auto = ImageEngine.analyzeAutoEnhance(preview)
                val thumbs = PhotoFilterPreset.entries.associateWith { preset ->
                    ImageEngine.renderFilterThumbnail(preview, preset, maxSide = 120)
                }
                Triple(fullDimPair(realW, realH, preview.width, preview.height), preview to auto, thumbs)
            }.getOrNull()
        }
        if (loaded != null) {
            val (dims, pair, thumbs) = loaded
            sourceDims = dims
            basePreview = pair.first
            autoEnhance = pair.second
            filterThumbs = thumbs
        }
    }

    // Safely dispose long-lived bitmaps on exit
    DisposableEffect(basePreview) {
        val b = basePreview
        onDispose { if (b != null && !b.isRecycled) b.recycle() }
    }
    DisposableEffect(filterThumbs) {
        val map = filterThumbs
        onDispose { map.values.forEach { if (!it.isRecycled) it.recycle() } }
    }
    DisposableEffect(croppedBefore) {
        val b = croppedBefore
        onDispose { if (b != null && b !== basePreview && !b.isRecycled) b.recycle() }
    }
    DisposableEffect(livePreview) {
        val b = livePreview
        onDispose { if (b != null && b !== basePreview && b !== croppedBefore && !b.isRecycled) b.recycle() }
    }

    // Compute exact oriented, cropped, and output pixel dimensions from real source dimensions
    val (orientedW, orientedH) = remember(sourceDims, params.rotationDeg) {
        val w = sourceDims.first.coerceAtLeast(1)
        val h = sourceDims.second.coerceAtLeast(1)
        ImageEngine.computeOrientedSize(w, h, params.rotationDeg)
    }
    val cropRect = remember(orientedW, orientedH, params.cropPreset, params.cropOffsetX, params.cropOffsetY) {
        ImageEngine.computeCropRect(orientedW, orientedH, params.cropPreset, params.cropOffsetX, params.cropOffsetY)
    }
    val cropW = cropRect[2].coerceAtLeast(1)
    val cropH = cropRect[3].coerceAtLeast(1)
    val activeAspectRatio = cropW.toFloat() / cropH.toFloat()
    val canPanX = cropW < orientedW
    val canPanY = cropH < orientedH
    val (outputW, outputH) = remember(
        cropW,
        cropH,
        params.cropPreset,
        params.resizeMode,
        params.scalePercent,
        params.customWidth,
        params.customHeight,
    ) {
        ImageEngine.computeOutputSize(
            cropW = cropW,
            cropH = cropH,
            preset = params.cropPreset,
            resizeMode = params.resizeMode,
            scalePercent = params.scalePercent,
            customWidth = params.customWidth,
            customHeight = params.customHeight,
        )
    }

    // Sync exact W × H fields whenever crop ratio / orientation / resize mode switches
    LaunchedEffect(cropW, cropH, params.cropPreset, params.resizeMode) {
        if (params.cropPreset.fixedW == null && params.resizeMode == PhotoResizeMode.EXACT) {
            val targetW = (params.customWidth ?: cropW).coerceIn(64, 4096)
            val targetH = if (params.aspectLocked) {
                ImageEngine.computeAspectLockedHeight(targetW, activeAspectRatio)
            } else {
                (params.customHeight ?: cropH).coerceIn(64, 4096)
            }
            if (params.customWidth != targetW || params.customHeight != targetH) {
                params = params.copy(customWidth = targetW, customHeight = targetH)
            }
            widthInput = targetW.toString()
            heightInput = targetH.toString()
        } else {
            widthInput = cropW.toString()
            heightInput = cropH.toString()
        }
    }

    // Render pixel-matched Before (geometry only) when geometry changes
    LaunchedEffect(
        basePreview,
        params.cropPreset,
        params.cropOffsetX,
        params.cropOffsetY,
        params.rotationDeg,
        params.flipH,
        params.flipV,
    ) {
        val base = basePreview ?: return@LaunchedEffect
        val before = withContext(Dispatchers.Default) {
            runCatching {
                ImageEngine.applyPhotoEdits(
                    source = base,
                    params = params,
                    includeEffectsAndMarks = false,
                    preservePreviewResolution = true,
                )
            }.getOrNull()
        }
        if (before != null) {
            croppedBefore = before
        }
    }

    // Render live edited After preview (throttled so slider scrub stays silky)
    LaunchedEffect(basePreview, params, autoEnhance) {
        val base = basePreview ?: return@LaunchedEffect
        delay(40)
        val rendered = withContext(Dispatchers.Default) {
            runCatching {
                ImageEngine.applyPhotoEdits(
                    source = base,
                    params = params,
                    includeEffectsAndMarks = true,
                    cachedAutoEnhance = autoEnhance,
                    preservePreviewResolution = true,
                )
            }.getOrNull()
        }
        if (rendered != null) {
            livePreview = rendered
        }
    }

    // Estimate final encoded file size asynchronously for badge & Export tab
    LaunchedEffect(livePreview, outputW, outputH, params.outputFormat, params.jpegQuality) {
        val preview = livePreview ?: return@LaunchedEffect
        delay(120)
        val bytes = withContext(Dispatchers.Default) {
            runCatching {
                ImageEngine.estimateEncodedSizeBytes(preview, outputW, outputH, params.outputFormat, params.jpegQuality)
            }.getOrNull()
        }
        estimatedBytes = bytes
    }

    // Leave redact mode if user switches away from Mark tab
    LaunchedEffect(activeTab) {
        if (activeTab != StudioTab.MARK && redactMode) {
            redactMode = false
        }
    }

    val modified = params.isModified()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StageBg)
            .safeDrawingPadding(),
    ) {
        // ─── Top Studio Bar ───────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(SurfaceDark)
                    .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        onBack()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("←", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = LemonCream)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(SurfaceDark.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val dimText = if (sourceDims.first > 0) "${outputW} × ${outputH} px" else "Loading…"
                val estText = estimatedBytes?.let { " · ~${formatFileSize(it)}" }.orEmpty()
                Text(
                    text = dimText + estText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = LemonCream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (modified) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(SurfaceDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button) {
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            params = PhotoEditParams(outputFormat = params.outputFormat, jpegQuality = params.jpegQuality)
                            redactMode = false
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MutedText)
                }
            }

            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isWorking) LemonYellow.copy(alpha = 0.55f) else LemonYellow)
                    .clickable(enabled = !isWorking && sourceDims.first > 0, role = Role.Button) {
                        LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                        onSave(params)
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isWorking) "…" else "Save",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = LemonInk,
                )
            }
        }

        // ─── Hero Preview Stage (~46% height) ─────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            val before = croppedBefore ?: basePreview
            val after = livePreview ?: croppedBefore ?: basePreview
            if (before != null && after != null) {
                if (redactMode) {
                    RedactBrushCanvas(
                        bitmap = after,
                        boxCount = params.redactBoxes.size,
                        onAddBox = { box ->
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            params = params.copy(redactBoxes = params.redactBoxes + box)
                        },
                        onUndo = {
                            if (params.redactBoxes.isNotEmpty()) {
                                LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                params = params.copy(redactBoxes = params.redactBoxes.dropLast(1))
                            }
                        },
                        onDone = {
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            redactMode = false
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (compareSplit) {
                            BeforeAfterSlider(
                                beforeBitmap = before,
                                afterBitmap = after,
                                beforeLabel = "Original",
                                afterLabel = if (params.cropPreset == CropPreset.PASSPORT) "Passport" else "Edited",
                                darkStage = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(1.5.dp, Color(0xFF3E3B36), RoundedCornerShape(18.dp))
                                    .background(Color(0xFF141312)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = after.asImageBitmap(),
                                    contentDescription = "Edited preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(6.dp),
                                )
                            }
                        }

                        // Compact Split / Full toggle in bottom-right of stage
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(StageBg.copy(alpha = 0.86f))
                                .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button) {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                    compareSplit = !compareSplit
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (compareSplit) "Split view ✓" else "Compare",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (compareSplit) LemonYellow else LemonCream,
                            )
                        }

                        // Ratio pill in bottom-left when a ratio crop is active
                        if (params.cropPreset != CropPreset.ORIGINAL) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(StageBg.copy(alpha = 0.86f))
                                    .border(1.dp, LemonYellow.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = params.cropPreset.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = LemonYellow,
                                )
                            }
                        }
                    }
                }
            } else {
                Text("Loading studio preview…", style = MaterialTheme.typography.bodyMedium, color = MutedText)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // ─── 5-Tab Studio Control Dock ────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(322.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(DockBg)
                .border(1.dp, Color(0xFF36332E), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
        ) {
            // 5-tab bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StudioTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) LemonYellow else SurfaceDark)
                            .clickable(role = Role.Tab) {
                                if (!selected) {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.TAB_SNAP)
                                    activeTab = tab
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (selected) LemonInk else LemonCream.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                }
            }

            // Tab content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (activeTab) {
                    StudioTab.CROP -> CropTabContent(
                        params = params,
                        canPanX = canPanX,
                        canPanY = canPanY,
                        activeAspectRatio = activeAspectRatio,
                        cropW = cropW,
                        cropH = cropH,
                        widthInput = widthInput,
                        heightInput = heightInput,
                        isWorking = isWorking,
                        onUpdateParams = { params = it },
                        onWidthChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(4)
                            widthInput = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed in 64..4096) {
                                val nextH = if (params.aspectLocked) {
                                    ImageEngine.computeAspectLockedHeight(parsed, activeAspectRatio)
                                } else {
                                    (params.customHeight ?: cropH).coerceIn(64, 4096)
                                }
                                params = params.copy(
                                    resizeMode = PhotoResizeMode.EXACT,
                                    customWidth = parsed,
                                    customHeight = nextH,
                                )
                                if (params.aspectLocked) heightInput = nextH.toString()
                            }
                        },
                        onHeightChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(4)
                            heightInput = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed in 64..4096) {
                                val nextW = if (params.aspectLocked) {
                                    ImageEngine.computeAspectLockedWidth(parsed, activeAspectRatio)
                                } else {
                                    (params.customWidth ?: cropW).coerceIn(64, 4096)
                                }
                                params = params.copy(
                                    resizeMode = PhotoResizeMode.EXACT,
                                    customWidth = nextW,
                                    customHeight = parsed,
                                )
                                if (params.aspectLocked) widthInput = nextW.toString()
                            }
                        },
                        onSavePassportSheet = { copies ->
                            LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                            onSavePassportSheet(copies, params)
                        },
                    )

                    StudioTab.TUNE -> TuneTabContent(
                        params = params,
                        onAutoEnhance = {
                            LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                            val auto = autoEnhance
                            if (auto != null) {
                                params = params.copy(
                                    filterPreset = PhotoFilterPreset.ORIGINAL,
                                    brightness = auto.brightness.coerceIn(-60f, 60f),
                                    contrast = auto.contrast.coerceIn(0.6f, 1.6f),
                                    saturation = auto.saturation.coerceIn(0f, 2f),
                                )
                            } else {
                                scope.launch {
                                    basePreview?.let { b ->
                                        val res = withContext(Dispatchers.Default) { ImageEngine.analyzeAutoEnhance(b) }
                                        autoEnhance = res
                                        params = params.copy(
                                            filterPreset = PhotoFilterPreset.ORIGINAL,
                                            brightness = res.brightness.coerceIn(-60f, 60f),
                                            contrast = res.contrast.coerceIn(0.6f, 1.6f),
                                            saturation = res.saturation.coerceIn(0f, 2f),
                                        )
                                    }
                                }
                            }
                        },
                        onUpdateParams = { params = it },
                    )

                    StudioTab.FILTERS -> FiltersTabContent(
                        selected = params.filterPreset,
                        thumbs = filterThumbs,
                        onSelect = { preset ->
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            params = params.copy(filterPreset = preset)
                        },
                    )

                    StudioTab.MARK -> MarkTabContent(
                        params = params,
                        redactMode = redactMode,
                        onToggleRedactMode = {
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            redactMode = !redactMode
                        },
                        onUpdateParams = { params = it },
                    )

                    StudioTab.EXPORT -> ExportTabContent(
                        params = params,
                        inputSizeBytes = file.sizeBytes,
                        outputW = outputW,
                        outputH = outputH,
                        estimatedBytes = estimatedBytes,
                        isWorking = isWorking,
                        onUpdateParams = { params = it },
                        onSave = {
                            LemonnSound.play(SoundCue.SLICE_TAP, HapticCue.LOCK_IN)
                            onSave(params)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CropTabContent(
    params: PhotoEditParams,
    canPanX: Boolean,
    canPanY: Boolean,
    activeAspectRatio: Float,
    cropW: Int,
    cropH: Int,
    widthInput: String,
    heightInput: String,
    isWorking: Boolean,
    onUpdateParams: (PhotoEditParams) -> Unit,
    onWidthChange: (String) -> Unit,
    onHeightChange: (String) -> Unit,
    onSavePassportSheet: (Int) -> Unit,
) {
    // Aspect ratios with mini frame preview
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CropPreset.entries.forEach { preset ->
            val active = preset == params.cropPreset
            Column(
                modifier = Modifier
                    .heightIn(min = 58.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) LemonYellow else SurfaceDark)
                    .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        onUpdateParams(
                            params.copy(
                                cropPreset = preset,
                                cropOffsetX = 0f,
                                cropOffsetY = 0f,
                            ),
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RatioGlyph(
                    ratioW = preset.ratioW,
                    ratioH = preset.ratioH,
                    color = if (active) LemonInk else LemonCream,
                )
                Text(
                    text = preset.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (active) LemonInk else LemonCream,
                )
            }
        }
    }

    // Rotate & Flip controls
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TransformChip("⟲ 90°", false, Modifier.weight(1f)) {
            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
            onUpdateParams(params.copy(rotationDeg = (params.rotationDeg + 270) % 360, cropOffsetX = 0f, cropOffsetY = 0f))
        }
        TransformChip("↻ 90°", false, Modifier.weight(1f)) {
            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
            onUpdateParams(params.copy(rotationDeg = (params.rotationDeg + 90) % 360, cropOffsetX = 0f, cropOffsetY = 0f))
        }
        TransformChip("⇄ Flip H", params.flipH, Modifier.weight(1f)) {
            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
            onUpdateParams(params.copy(flipH = !params.flipH))
        }
        TransformChip("⇅ Flip V", params.flipV, Modifier.weight(1f)) {
            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
            onUpdateParams(params.copy(flipV = !params.flipV))
        }
    }

    // Pan sliders (only shown when active aspect ratio crops horizontally or vertically!)
    if (canPanX || canPanY) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (canPanX) {
                StudioSliderRow(
                    label = "Crop Pan X",
                    valueText = "${(params.cropOffsetX * 100).roundToInt()}%",
                    value = params.cropOffsetX,
                    range = -1f..1f,
                    onValueChange = { onUpdateParams(params.copy(cropOffsetX = it)) },
                    onReset = { onUpdateParams(params.copy(cropOffsetX = 0f)) },
                )
            }
            if (canPanY) {
                StudioSliderRow(
                    label = "Crop Pan Y",
                    valueText = "${(params.cropOffsetY * 100).roundToInt()}%",
                    value = params.cropOffsetY,
                    range = -1f..1f,
                    onValueChange = { onUpdateParams(params.copy(cropOffsetY = it)) },
                    onReset = { onUpdateParams(params.copy(cropOffsetY = 0f)) },
                )
            }
        }
    }

    // Passport Pro section OR Resize section
    if (params.cropPreset == CropPreset.PASSPORT) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Passport locked: 413×531 px (35×45 mm @ 300 DPI)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = LemonYellow,
            )
            Text("Background tint (for transparent photos)", style = MaterialTheme.typography.labelSmall, color = MutedText)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PassportBgColor.entries.forEach { bg ->
                    val active = bg == params.passportBgColor
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else DockBg)
                            .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
                            .clickable {
                                LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                onUpdateParams(params.copy(passportBgColor = bg))
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(bg.colorInt))
                                .border(1.dp, Color(0xFF88847C), CircleShape),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = bg.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonInk else LemonCream,
                            maxLines = 1,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ActionDarkPill("4×6 Sheet (6-up)", enabled = !isWorking, modifier = Modifier.weight(1f)) {
                    onSavePassportSheet(6)
                }
                ActionDarkPill("4×6 Sheet (8-up)", enabled = !isWorking, modifier = Modifier.weight(1f)) {
                    onSavePassportSheet(8)
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                PhotoResizeMode.entries.forEach { mode ->
                    val active = params.resizeMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow else DockBg)
                            .clickable {
                                LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                onUpdateParams(
                                    if (mode == PhotoResizeMode.EXACT) {
                                        params.copy(
                                            resizeMode = mode,
                                            customWidth = params.customWidth ?: cropW,
                                            customHeight = if (params.aspectLocked) {
                                                ImageEngine.computeAspectLockedHeight(params.customWidth ?: cropW, activeAspectRatio)
                                            } else {
                                                params.customHeight ?: cropH
                                            },
                                        )
                                    } else {
                                        params.copy(resizeMode = mode)
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonInk else LemonCream,
                        )
                    }
                }
            }

            if (params.resizeMode == PhotoResizeMode.SCALE) {
                StudioSliderRow(
                    label = "Output Scale",
                    valueText = "${params.scalePercent}%",
                    value = params.scalePercent.toFloat(),
                    range = 10f..200f,
                    onValueChange = { onUpdateParams(params.copy(scalePercent = it.roundToInt())) },
                    onReset = { onUpdateParams(params.copy(scalePercent = 100)) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(25, 50, 75, 100, 150).forEach { pct ->
                        val active = params.scalePercent == pct
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 32.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) LemonYellow.copy(alpha = 0.22f) else DockBg)
                                .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
                                .clickable {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                    onUpdateParams(params.copy(scalePercent = pct))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${pct}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (active) LemonYellow else MutedText,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DarkNumberField(
                        label = "Width (px)",
                        value = widthInput,
                        onValueChange = onWidthChange,
                        modifier = Modifier.weight(1f),
                    )
                    DarkNumberField(
                        label = "Height (px)",
                        value = heightInput,
                        onValueChange = onHeightChange,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ratioTag = String.format(Locale.US, "%.2f", activeAspectRatio)
                    TransformChip(
                        label = if (params.aspectLocked) "🔒 Ratio ($ratioTag)" else "🔓 Unlocked",
                        active = params.aspectLocked,
                        modifier = Modifier.weight(1.4f),
                    ) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        val lockNext = !params.aspectLocked
                        val curW = (params.customWidth ?: cropW).coerceIn(64, 4096)
                        onUpdateParams(
                            params.copy(
                                aspectLocked = lockNext,
                                customWidth = curW,
                                customHeight = if (lockNext) ImageEngine.computeAspectLockedHeight(curW, activeAspectRatio) else (params.customHeight ?: cropH),
                            ),
                        )
                    }
                    listOf(640, 1080, 1920).forEach { wPreset ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(DockBg)
                                .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                                .clickable {
                                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                    val targetH = if (params.aspectLocked) {
                                        ImageEngine.computeAspectLockedHeight(wPreset, activeAspectRatio)
                                    } else {
                                        params.customHeight ?: cropH
                                    }
                                    onUpdateParams(
                                        params.copy(
                                            resizeMode = PhotoResizeMode.EXACT,
                                            customWidth = wPreset,
                                            customHeight = targetH,
                                        ),
                                    )
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${wPreset}w",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = LemonCream,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TuneTabContent(
    params: PhotoEditParams,
    onAutoEnhance: () -> Unit,
    onUpdateParams: (PhotoEditParams) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .weight(1.4f)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(LemonYellow)
                .clickable(role = Role.Button, onClick = onAutoEnhance),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✦ Auto Enhance",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = LemonInk,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(SurfaceDark)
                .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                .clickable(role = Role.Button) {
                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                    onUpdateParams(
                        params.copy(
                            brightness = 0f,
                            contrast = 1f,
                            saturation = 1f,
                            warmth = 0f,
                            sharpness = 0f,
                            vignette = 0f,
                        ),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("Reset tune", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MutedText)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        StudioSliderRow(
            label = "Brightness",
            valueText = "${if (params.brightness > 0.5f) "+" else ""}${params.brightness.roundToInt()}",
            value = params.brightness,
            range = -60f..60f,
            onValueChange = { onUpdateParams(params.copy(brightness = it)) },
            onReset = { onUpdateParams(params.copy(brightness = 0f)) },
        )
        StudioSliderRow(
            label = "Contrast",
            valueText = String.format(Locale.US, "%.2f×", params.contrast),
            value = params.contrast,
            range = 0.6f..1.6f,
            onValueChange = { onUpdateParams(params.copy(contrast = it)) },
            onReset = { onUpdateParams(params.copy(contrast = 1f)) },
        )
        StudioSliderRow(
            label = "Saturation",
            valueText = "${(params.saturation * 100).roundToInt()}%",
            value = params.saturation,
            range = 0f..2f,
            onValueChange = { onUpdateParams(params.copy(saturation = it)) },
            onReset = { onUpdateParams(params.copy(saturation = 1f)) },
        )
        StudioSliderRow(
            label = "Warmth",
            valueText = "${if (params.warmth > 0.01f) "+" else ""}${(params.warmth * 100).roundToInt()}",
            value = params.warmth,
            range = -1f..1f,
            onValueChange = { onUpdateParams(params.copy(warmth = it)) },
            onReset = { onUpdateParams(params.copy(warmth = 0f)) },
        )
        StudioSliderRow(
            label = "Sharpness",
            valueText = "${(params.sharpness * 100).roundToInt()}%",
            value = params.sharpness,
            range = 0f..1f,
            onValueChange = { onUpdateParams(params.copy(sharpness = it)) },
            onReset = { onUpdateParams(params.copy(sharpness = 0f)) },
        )
        StudioSliderRow(
            label = "Vignette",
            valueText = "${(params.vignette * 100).roundToInt()}%",
            value = params.vignette,
            range = 0f..1f,
            onValueChange = { onUpdateParams(params.copy(vignette = it)) },
            onReset = { onUpdateParams(params.copy(vignette = 0f)) },
        )
    }
    Text("Tip: tap any slider label to reset it to default.", style = MaterialTheme.typography.labelSmall, color = MutedText)
}

@Composable
private fun FiltersTabContent(
    selected: PhotoFilterPreset,
    thumbs: Map<PhotoFilterPreset, Bitmap>,
    onSelect: (PhotoFilterPreset) -> Unit,
) {
    val rows = PhotoFilterPreset.entries.chunked(4)
    rows.forEach { rowPresets ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rowPresets.forEach { preset ->
                val active = preset == selected
                val thumb = thumbs[preset]
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) LemonYellow.copy(alpha = 0.16f) else SurfaceDark)
                        .border(
                            width = if (active) 2.dp else 1.dp,
                            color = if (active) LemonYellow else BorderDark,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .clickable(role = Role.Button) { onSelect(preset) }
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(StageBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumb != null && !thumb.isRecycled) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = preset.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 11.sp,
                        ),
                        color = if (active) LemonYellow else LemonCream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Text(
        text = "Stack any filter with Tune sliders for custom looks.",
        style = MaterialTheme.typography.labelSmall,
        color = MutedText,
    )
}

@Composable
private fun MarkTabContent(
    params: PhotoEditParams,
    redactMode: Boolean,
    onToggleRedactMode: () -> Unit,
    onUpdateParams: (PhotoEditParams) -> Unit,
) {
    // Privacy Blur / Redact Brush card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Privacy Blur / Redact",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = LemonCream,
            )
            Text(
                text = "${params.redactBoxes.size} box${if (params.redactBoxes.size == 1) "" else "es"}",
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .weight(1.4f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (redactMode) LemonYellow else DockBg)
                    .border(1.dp, if (redactMode) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onToggleRedactMode),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (redactMode) "✓ Drawing on photo" else "Draw blur box",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (redactMode) LemonInk else LemonCream,
                )
            }
            Box(
                modifier = Modifier
                    .weight(0.7f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(DockBg)
                    .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                    .clickable(enabled = params.redactBoxes.isNotEmpty()) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        onUpdateParams(params.copy(redactBoxes = params.redactBoxes.dropLast(1)))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Undo",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (params.redactBoxes.isNotEmpty()) LemonCream else MutedText.copy(alpha = 0.45f),
                )
            }
            Box(
                modifier = Modifier
                    .weight(0.7f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(DockBg)
                    .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                    .clickable(enabled = params.redactBoxes.isNotEmpty()) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        onUpdateParams(params.copy(redactBoxes = emptyList()))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Clear",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (params.redactBoxes.isNotEmpty()) LemonCream else MutedText.copy(alpha = 0.45f),
                )
            }
        }
    }

    // Studio Watermark card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Studio Watermark", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = LemonCream)
        OutlinedTextField(
            value = params.watermarkText,
            onValueChange = { onUpdateParams(params.copy(watermarkText = it)) },
            placeholder = { Text("© Your name or CONFIDENTIAL", color = MutedText.copy(alpha = 0.6f)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = LemonYellow,
                unfocusedBorderColor = BorderDark,
                focusedTextColor = LemonCream,
                unfocusedTextColor = LemonCream,
                cursorColor = LemonYellow,
                focusedContainerColor = DockBg,
                unfocusedContainerColor = DockBg,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            WatermarkPosition.entries.forEach { pos ->
                TransformChip(pos.label, params.watermarkPosition == pos, Modifier.weight(1f)) {
                    LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                    onUpdateParams(params.copy(watermarkPosition = pos))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            WatermarkColor.entries.forEach { col ->
                val active = params.watermarkColor == col
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) LemonYellow else DockBg)
                        .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
                        .clickable {
                            LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                            onUpdateParams(params.copy(watermarkColor = col))
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(col.colorInt))
                            .border(1.dp, Color(0xFF7D786F), CircleShape),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        col.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (active) LemonInk else LemonCream,
                    )
                }
            }
        }
        StudioSliderRow(
            label = "Opacity",
            valueText = "${(params.watermarkOpacity * 100).roundToInt()}%",
            value = params.watermarkOpacity,
            range = 0.15f..1f,
            onValueChange = { onUpdateParams(params.copy(watermarkOpacity = it)) },
            onReset = { onUpdateParams(params.copy(watermarkOpacity = 0.72f)) },
        )
        StudioSliderRow(
            label = "Size",
            valueText = String.format(Locale.US, "%.1f×", params.watermarkSizeScale),
            value = params.watermarkSizeScale,
            range = 0.5f..2f,
            onValueChange = { onUpdateParams(params.copy(watermarkSizeScale = it)) },
            onReset = { onUpdateParams(params.copy(watermarkSizeScale = 1f)) },
        )
    }
}

@Composable
private fun ExportTabContent(
    params: PhotoEditParams,
    inputSizeBytes: Long,
    outputW: Int,
    outputH: Int,
    estimatedBytes: Long?,
    isWorking: Boolean,
    onUpdateParams: (PhotoEditParams) -> Unit,
    onSave: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        PhotoOutputFormat.entries.forEach { fmt ->
            val active = params.outputFormat == fmt
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) LemonYellow else SurfaceDark)
                    .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) {
                        LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                        onUpdateParams(params.copy(outputFormat = fmt))
                    }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    fmt.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (active) LemonInk else LemonCream,
                )
                Text(
                    fmt.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (active) LemonInk.copy(alpha = 0.78f) else MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (params.outputFormat.supportsQuality) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StudioSliderRow(
                label = "${params.outputFormat.label} Quality",
                valueText = "${params.jpegQuality}%",
                value = params.jpegQuality.toFloat(),
                range = 50f..100f,
                onValueChange = { onUpdateParams(params.copy(jpegQuality = it.roundToInt())) },
                onReset = { onUpdateParams(params.copy(jpegQuality = 92)) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(70, 82, 92, 100).forEach { q ->
                    val active = params.jpegQuality == q
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) LemonYellow.copy(alpha = 0.22f) else DockBg)
                            .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
                            .clickable {
                                LemonnSound.play(SoundCue.BUTTON_TAP, HapticCue.LIGHT_TICK)
                                onUpdateParams(params.copy(jpegQuality = q))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${q}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (active) LemonYellow else MutedText,
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val tags = params.activeEditTags()
        Text(
            text = "Output: $outputW × $outputH px · ${params.outputFormat.label}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = LemonCream,
        )
        val origTxt = if (inputSizeBytes > 0L) formatFileSize(inputSizeBytes) else "—"
        val estTxt = estimatedBytes?.let { "~${formatFileSize(it)}" } ?: "calculating…"
        Text(
            text = "Size: $origTxt → $estTxt",
            style = MaterialTheme.typography.labelSmall,
            color = LemonYellow,
        )
        Text(
            text = if (tags.isEmpty()) "No edits applied yet" else "Edits: ${tags.joinToString(" · ")}",
            style = MaterialTheme.typography.labelSmall,
            color = MutedText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (isWorking) LemonYellow.copy(alpha = 0.5f) else LemonYellow)
            .clickable(enabled = !isWorking, role = Role.Button, onClick = onSave),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isWorking) "Saving photo…" else "Save edited ${params.outputFormat.label}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = LemonInk,
        )
    }
}

@Composable
private fun RedactBrushCanvas(
    bitmap: Bitmap,
    boxCount: Int,
    onAddBox: (RedactBox) -> Unit,
    onUndo: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141312))
            .border(2.dp, LemonYellow, RoundedCornerShape(18.dp)),
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgW = bitmap.width.toFloat().coerceAtLeast(1f)
        val imgH = bitmap.height.toFloat().coerceAtLeast(1f)
        val fitScale = min(containerW / imgW, containerH / imgH)
        val dispW = imgW * fitScale
        val dispH = imgH * fitScale
        val offsetX = (containerW - dispW) / 2f
        val offsetY = (containerH - dispH) / 2f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(dispW, dispH, offsetX, offsetY) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            dragStart = pos
                            dragEnd = pos
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            dragEnd = change.position
                        },
                        onDragEnd = {
                            val s = dragStart
                            val e = dragEnd
                            if (s != null && e != null) {
                                val x1 = ((min(s.x, e.x) - offsetX) / dispW).coerceIn(0f, 1f)
                                val y1 = ((min(s.y, e.y) - offsetY) / dispH).coerceIn(0f, 1f)
                                val x2 = ((max(s.x, e.x) - offsetX) / dispW).coerceIn(0f, 1f)
                                val y2 = ((max(s.y, e.y) - offsetY) / dispH).coerceIn(0f, 1f)
                                if (x2 - x1 >= 0.025f && y2 - y1 >= 0.025f) {
                                    onAddBox(RedactBox(x1, y1, x2 - x1, y2 - y1))
                                }
                            }
                            dragStart = null
                            dragEnd = null
                        },
                        onDragCancel = {
                            dragStart = null
                            dragEnd = null
                        },
                    )
                },
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Drag to blur",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            val s = dragStart
            val e = dragEnd
            if (s != null && e != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val left = min(s.x, e.x)
                    val top = min(s.y, e.y)
                    val w = abs(e.x - s.x)
                    val h = abs(e.y - s.y)
                    drawRect(
                        color = LemonYellow.copy(alpha = 0.2f),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                    )
                    drawRect(
                        color = LemonYellow,
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                        ),
                    )
                }
            }
        }

        // Bottom control bar inside stage
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(StageBg.copy(alpha = 0.92f))
                .border(1.dp, LemonYellow.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Drag to blur ($boxCount)", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = LemonYellow)
            Text(
                "Undo",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (boxCount > 0) LemonCream else MutedText.copy(alpha = 0.45f),
                modifier = Modifier.clickable(enabled = boxCount > 0, onClick = onUndo),
            )
            Text(
                "Done",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = LemonYellow,
                modifier = Modifier.clickable(onClick = onDone),
            )
        }
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onReset),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = LemonCream)
            Text(valueText, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = LemonYellow)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = LemonYellow,
                activeTrackColor = LemonYellow,
                inactiveTrackColor = BorderDark,
            ),
            modifier = Modifier.height(30.dp),
        )
    }
}

@Composable
private fun TransformChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) LemonYellow else SurfaceDark)
            .border(1.dp, if (active) LemonYellow else BorderDark, RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (active) LemonInk else LemonCream,
            maxLines = 1,
        )
    }
}

@Composable
private fun ActionDarkPill(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) LemonYellow else LemonYellow.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = LemonInk,
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = MutedText) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = LemonYellow,
            unfocusedBorderColor = BorderDark,
            focusedTextColor = LemonCream,
            unfocusedTextColor = LemonCream,
            cursorColor = LemonYellow,
            focusedContainerColor = DockBg,
            unfocusedContainerColor = DockBg,
        ),
        modifier = modifier,
    )
}

@Composable
private fun RatioGlyph(
    ratioW: Float?,
    ratioH: Float?,
    color: Color,
) {
    Canvas(modifier = Modifier.size(width = 22.dp, height = 18.dp)) {
        val boxW: Float
        val boxH: Float
        if (ratioW == null || ratioH == null) {
            boxW = size.width * 0.85f
            boxH = size.height * 0.85f
        } else {
            val r = ratioW / ratioH
            if (r >= size.width / size.height) {
                boxW = size.width * 0.9f
                boxH = (boxW / r).coerceAtLeast(6f)
            } else {
                boxH = size.height * 0.9f
                boxW = (boxH * r).coerceAtLeast(6f)
            }
        }
        drawRect(
            color = color,
            topLeft = Offset((size.width - boxW) / 2f, (size.height - boxH) / 2f),
            size = Size(boxW, boxH),
            style = Stroke(width = 1.6.dp.toPx()),
        )
    }
}

private fun fullDimPair(realW: Int, realH: Int, previewW: Int, previewH: Int): Pair<Int, Int> {
    val w = if (realW >= previewW && realW > 0) realW else previewW
    val h = if (realH >= previewH && realH > 0) realH else previewH
    return w.coerceAtLeast(1) to h.coerceAtLeast(1)
}
