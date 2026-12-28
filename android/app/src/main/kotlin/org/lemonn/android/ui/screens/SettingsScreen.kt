// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun SettingsScreen(
    settings: LemonnSettings,
    updateStatus: String,
    allFilesAllowed: Boolean = true,
    onUpdateClick: () -> Unit,
    onPickOutputFolder: () -> Unit,
    onManageFileAccess: () -> Unit = {},
    onToggleReplaceOriginal: () -> Unit,
    onToggleKeepHistory: () -> Unit,
    onToggleSoundEffects: () -> Unit,
    onClearNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenGuide: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onStartTour: () -> Unit,
    onShowIntro: () -> Unit,
    onTourAnchor: (TourTarget, Rect) -> Unit = { _, _ -> },
    onSelectTab: (BottomTab) -> Unit,
) {
    var step by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        for (i in 1..13) {
            step = i
            delay(26)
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
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineLarge,
            color = LemonInk,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .tourAnchor(TourTarget.SETTINGS_AREA, onTourAnchor),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedSettingCard(visible = step >= 1, label = "Save to", value = settings.outputFolderLabel, onClick = onPickOutputFolder)
            AnimatedSettingCard(
                visible = step >= 2,
                label = "Files & documents",
                value = if (allFilesAllowed) "Allowed" else "Allow access",
                onClick = onManageFileAccess,
            )
            AnimatedSettingCard(
                visible = step >= 3,
                label = "Replace original",
                value = if (settings.replaceOriginal) "On" else "Off",
                onClick = onToggleReplaceOriginal,
            )
            AnimatedSettingCard(
                visible = step >= 4,
                label = "Keep history",
                value = if (settings.keepHistory) "On" else "Off",
                onClick = onToggleKeepHistory,
            )
            AnimatedSettingCard(
                visible = step >= 5,
                label = "Sound effects",
                value = if (settings.soundEffectsEnabled) "On" else "Off",
                onClick = onToggleSoundEffects,
            )
            AnimatedSettingCard(
                visible = step >= 6,
                label = "Notifications",
                value = "Clear all",
                onClick = onClearNotifications,
            )
            AnimatedSettingCard(
                visible = step >= 7,
                label = "Notification settings",
                value = "Manage",
                onClick = onOpenNotificationSettings,
            )
            AnimatedSettingCard(
                visible = step >= 8,
                label = "Format & tool guide",
                value = "View notes",
                onClick = onOpenGuide,
            )
            AnimatedSettingCard(
                visible = step >= 9,
                label = "Updates",
                value = updateStatus,
                onClick = onUpdateClick,
            )
            AnimatedSettingCard(
                visible = step >= 10,
                label = "Privacy",
                value = "Files stay on this phone",
            )
            AnimatedSettingCard(
                visible = step >= 11,
                label = "Diagnostics",
                value = "Copy info",
                onClick = onCopyDiagnostics,
            )
            AnimatedSettingCard(
                visible = step >= 12,
                label = "App tour",
                value = "Replay",
                onClick = onStartTour,
            )
            AnimatedSettingCard(
                visible = step >= 13,
                label = "About & intro",
                value = "Jyothi Raditya C",
                onClick = onShowIntro,
            )
        }

        BottomPillNav(
            activeTab = BottomTab.SETTINGS,
            onSelectTab = onSelectTab,
        )
    }
}

@Composable
private fun AnimatedSettingCard(
    visible: Boolean,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically { it / 2 },
    ) {
        val base = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LemonCream)
        val mod = if (onClick != null) base.clickable(onClick = onClick) else base
        Row(
            modifier = mod.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = LemonInk,
            )
            AnimatedContent(
                targetState = value,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                label = "settingVal_$label",
            ) { v ->
                Text(
                    text = v,
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonInk,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
        }
    }
}
