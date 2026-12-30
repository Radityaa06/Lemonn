// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.ui.components.LemonnInfoCard
import org.lemonn.android.ui.components.LemonnPillButton
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonError
import org.lemonn.android.ui.theme.LemonGreen
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonInkMuted
import org.lemonn.android.ui.theme.LemonYellow

@Composable
fun RenameScreen(
    currentOutputName: String,
    formattedSize: String,
    errorMessage: String? = null,
    onSaveName: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val ext = remember(currentOutputName) { currentOutputName.substringAfterLast('.', "") }
    val initialStem = remember(currentOutputName) {
        if (ext.isNotEmpty()) currentOutputName.substringBeforeLast('.') else currentOutputName
    }
    var stemText by remember(currentOutputName) { mutableStateOf(initialStem) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { visible = true }

    val badgeScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.6f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "renameBadgeScale",
    )

    val cleanedPreview = remember(stemText, ext) {
        val cleaned = OutputWriter.sanitizeStem(stemText)
        if (cleaned.isEmpty()) "" else if (ext.isNotEmpty()) "$cleaned.$ext" else cleaned
    }
    val canSave = cleanedPreview.isNotEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        org.lemonn.android.ui.components.LemonnStudioBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        Spacer(modifier = Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .size(84.dp)
                .scale(badgeScale)
                .clip(CircleShape)
                .background(LemonGreen)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(38.dp)) {
                val w = size.width
                val h = size.height
                val check = Path().apply {
                    moveTo(w * 0.16f, h * 0.52f)
                    lineTo(w * 0.38f, h * 0.74f)
                    lineTo(w * 0.84f, h * 0.24f)
                }
                drawPath(
                    path = check,
                    color = LemonInk,
                    style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { it / 3 },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Name your file",
                    style = MaterialTheme.typography.headlineLarge,
                    color = LemonCream,
                )
                Text(
                    text = "Your conversion passed checks ($formattedSize). Rename it or keep the default name.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LemonCream.copy(alpha = 0.82f),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(org.lemonn.android.ui.theme.StudioGlass)
                        .border(1.dp, org.lemonn.android.ui.theme.StudioBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = stemText,
                        onValueChange = { stemText = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        label = { Text("File name", color = org.lemonn.android.ui.theme.StudioTextMuted) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { if (canSave) onSaveName(stemText) },
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LemonYellow,
                            unfocusedBorderColor = org.lemonn.android.ui.theme.StudioBorder,
                            focusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            unfocusedTextColor = org.lemonn.android.ui.theme.StudioText,
                            cursorColor = LemonYellow,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )
                    if (ext.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(LemonYellow)
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = ".$ext",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = LemonInk,
                            )
                        }
                    }
                }

                LemonnInfoCard(
                    label = "Saves as",
                    value = cleanedPreview.ifEmpty { "Enter a valid name" },
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LemonError,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LemonnPillButton(
                text = "Save name",
                onClick = { onSaveName(stemText) },
                containerColor = LemonYellow,
                contentColor = LemonInk,
                borderColor = LemonInk,
                enabled = canSave,
            )
            LemonnPillButton(
                text = "Keep default name",
                onClick = onSkip,
                containerColor = LemonCream,
                contentColor = LemonInk,
                borderColor = LemonInk,
            )
        }
        }
    }
}
