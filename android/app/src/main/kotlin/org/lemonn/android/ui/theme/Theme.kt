// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LemonnColorScheme = lightColorScheme(
    primary = LemonInk,
    onPrimary = LemonCream,
    secondary = LemonGreen,
    onSecondary = LemonInk,
    background = LemonYellow,
    onBackground = LemonInk,
    surface = LemonCream,
    onSurface = LemonInk,
    surfaceVariant = LemonCream,
    onSurfaceVariant = LemonInk,
    outline = LemonInk,
    error = LemonError,
    onError = LemonCream,
)

@Composable
fun LemonnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LemonnColorScheme,
        typography = LemonnTypography,
        content = content,
    )
}
