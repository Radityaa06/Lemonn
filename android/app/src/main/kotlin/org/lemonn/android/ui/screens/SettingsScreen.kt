// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.lemonn.android.model.BottomTab
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.ui.components.BottomPillNav
import org.lemonn.android.ui.components.LemonnStudioBackdrop
import org.lemonn.android.ui.components.TourTarget
import org.lemonn.android.ui.components.tourAnchor
import org.lemonn.android.ui.theme.AppLanguage
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow
import org.lemonn.android.ui.theme.LocalLemonnStrings
import org.lemonn.android.ui.theme.StudioBorder
import org.lemonn.android.ui.theme.StudioGlass
import org.lemonn.android.ui.theme.StudioGlassElevated
import org.lemonn.android.ui.theme.StudioText
import org.lemonn.android.ui.theme.StudioTextMuted

@Composable
fun SettingsScreen(
    settings: LemonnSettings,
    versionLabel: String,
    updateStatus: String,
    allFilesAllowed: Boolean = true,
    presetsCount: Int = 0,
    onManagePresets: () -> Unit = {},
    onPickLanguage: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenDuplicates: () -> Unit = {},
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
    val strings = LocalLemonnStrings.current
    val currentLang = AppLanguage.fromCode(settings.languageCode)
    var visibleGroups by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        for (i in 1..5) {
            visibleGroups = i
            delay(36)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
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
                    text = strings.settings,
                    style = MaterialTheme.typography.headlineLarge,
                    color = StudioText,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(StudioGlassElevated)
                        .border(1.dp, StudioBorder, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onUpdateClick)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = versionLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = LemonYellow,
                    )
                }
            }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .tourAnchor(TourTarget.SETTINGS_AREA, onTourAnchor),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Files & Storage
            SettingsSection(title = strings.filesAndStorage, visible = visibleGroups >= 1) {
                SettingsValueRow(
                    title = strings.savedTo,
                    subtitle = "Default output folder",
                    value = settings.outputFolderLabel,
                    showChevron = true,
                    onClick = onPickOutputFolder,
                )
                SectionDivider()
                SettingsStatusRow(
                    title = "Files & documents",
                    subtitle = "Read PDFs, ZIPs, and docs across storage",
                    badge = if (allFilesAllowed) "Allowed" else "Allow",
                    positive = allFilesAllowed,
                    onClick = onManageFileAccess,
                )
                SectionDivider()
                SettingsToggleRow(
                    title = strings.replaceOriginal,
                    subtitle = "Delete source file after verified save",
                    checked = settings.replaceOriginal,
                    onToggle = onToggleReplaceOriginal,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.privateVault,
                    subtitle = "AES-256 PIN-locked folder hidden from Gallery",
                    value = strings.openLabel,
                    showChevron = true,
                    onClick = onOpenVault,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.duplicateFinder,
                    subtitle = "Scan folders via SHA-256 to free space",
                    value = strings.scanLabel,
                    showChevron = true,
                    onClick = onOpenDuplicates,
                )
            }

            // 2. Preferences
            SettingsSection(title = strings.preferences, visible = visibleGroups >= 2) {
                SettingsValueRow(
                    title = strings.language,
                    subtitle = strings.languageSubtitle,
                    value = currentLang.nativeLabel,
                    showChevron = true,
                    onClick = onPickLanguage,
                )
                SectionDivider()
                SettingsToggleRow(
                    title = strings.keepHistory,
                    subtitle = "Save converted file list locally",
                    checked = settings.keepHistory,
                    onToggle = onToggleKeepHistory,
                )
                SectionDivider()
                SettingsToggleRow(
                    title = strings.soundEffects,
                    subtitle = "Action audio cues & haptics",
                    checked = settings.soundEffectsEnabled,
                    onToggle = onToggleSoundEffects,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.savedPresets,
                    subtitle = "Quick actions shown first in Share menu",
                    value = if (presetsCount == 0) "None" else "$presetsCount saved",
                    showChevron = true,
                    onClick = onManagePresets,
                )
            }

            // 3. Notifications
            SettingsSection(title = strings.notifications, visible = visibleGroups >= 3) {
                SettingsValueRow(
                    title = "Notification settings",
                    subtitle = "System alerts & channels",
                    value = "Manage",
                    showChevron = true,
                    onClick = onOpenNotificationSettings,
                )
                SectionDivider()
                SettingsValueRow(
                    title = "Notifications",
                    subtitle = "Dismiss active Lemonn alerts",
                    value = strings.clearAll,
                    showChevron = false,
                    onClick = onClearNotifications,
                )
            }

            // 4. Help & Updates
            SettingsSection(title = strings.helpAndUpdates, visible = visibleGroups >= 4) {
                SettingsValueRow(
                    title = strings.formatGuide,
                    subtitle = "Notes on PNG, PDF, ZIP, WAV, OCR",
                    value = strings.openLabel,
                    showChevron = true,
                    onClick = onOpenGuide,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.updates,
                    subtitle = "Check GitHub Releases for new APKs",
                    value = updateStatus,
                    showChevron = true,
                    onClick = onUpdateClick,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.appTour,
                    subtitle = "Replay the 6-step spotlight guide",
                    value = "Replay",
                    showChevron = true,
                    onClick = onStartTour,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.diagnostics,
                    subtitle = "Copy version & device summary",
                    value = "Copy",
                    showChevron = false,
                    onClick = onCopyDiagnostics,
                )
            }

            // 5. About
            SettingsSection(title = strings.about, visible = visibleGroups >= 5) {
                SettingsStatusRow(
                    title = strings.privacy,
                    subtitle = "All conversions stay offline on this phone",
                    badge = "Local",
                    positive = true,
                    onClick = null,
                )
                SectionDivider()
                SettingsValueRow(
                    title = strings.aboutAndIntro,
                    subtitle = "Developed by Jyothi Raditya C",
                    value = "View",
                    showChevron = true,
                    onClick = onShowIntro,
                )
            }

            Text(
                text = "Lemonn for Android · © 2026 Jyothi Raditya C",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = StudioTextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp),
            )
        }

        BottomPillNav(
            activeTab = BottomTab.SETTINGS,
            onSelectTab = onSelectTab,
        )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    visible: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically { it / 5 },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    fontSize = 11.sp,
                ),
                color = LemonYellow.copy(alpha = 0.88f),
                modifier = Modifier.padding(start = 6.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(StudioGlass.copy(alpha = 0.92f))
                    .border(1.dp, StudioBorder, RoundedCornerShape(20.dp)),
                content = content,
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = Color.White.copy(alpha = 0.08f),
    )
}

@Composable
private fun SettingsValueRow(
    title: String,
    subtitle: String,
    value: String,
    showChevron: Boolean,
    onClick: (() -> Unit)?,
) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 58.dp)
    val mod = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    Row(
        modifier = mod.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = StudioText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = StudioTextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LemonYellow,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showChevron) {
                Text(
                    text = "›",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = StudioTextMuted,
                )
            }
        }
    }
}

@Composable
private fun SettingsStatusRow(
    title: String,
    subtitle: String,
    badge: String,
    positive: Boolean,
    onClick: (() -> Unit)?,
) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 58.dp)
    val mod = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    Row(
        modifier = mod.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = StudioText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = StudioTextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (positive) LemonGreen.copy(alpha = 0.22f) else LemonYellow.copy(alpha = 0.22f))
                .border(
                    width = 1.dp,
                    color = if (positive) LemonGreen.copy(alpha = 0.65f) else LemonYellow.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                ),
                color = if (positive) LemonGreen else LemonYellow,
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = StudioText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = StudioTextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LemonnToggleSwitch(checked = checked)
    }
}

@Composable
private fun LemonnToggleSwitch(checked: Boolean) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) LemonGreen else StudioGlassElevated,
        animationSpec = tween(180),
        label = "switchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "switchThumb",
    )
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, if (checked) LemonGreen else StudioBorder, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Spacer(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(21.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else StudioTextMuted),
        )
    }
}
