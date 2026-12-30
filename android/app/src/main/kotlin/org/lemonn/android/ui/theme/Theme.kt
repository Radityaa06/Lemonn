// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LemonnColorScheme = darkColorScheme(
    primary = LemonYellow,
    onPrimary = LemonInk,
    secondary = LemonGreen,
    onSecondary = LemonInk,
    background = StudioBgMid,
    onBackground = StudioText,
    surface = StudioGlass,
    onSurface = StudioText,
    surfaceVariant = StudioGlassElevated,
    onSurfaceVariant = StudioTextMuted,
    outline = StudioBorderStrong,
    error = LemonError,
    onError = StudioText,
)

@Composable
fun LemonnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LemonnColorScheme,
        typography = LemonnTypography,
        content = content,
    )
}
