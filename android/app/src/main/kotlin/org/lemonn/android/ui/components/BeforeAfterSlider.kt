// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.lemonn.android.ui.theme.LemonCream
import org.lemonn.android.ui.theme.LemonInk
import org.lemonn.android.ui.theme.LemonYellow

/**
 * Interactive draggable split-screen Before / After comparison viewer.
 * Shows a checkerboard behind the After layer so transparent No-BG cutouts stand out clearly.
 */
@Composable
fun BeforeAfterSlider(
    beforeBitmap: Bitmap,
    afterBitmap: Bitmap,
    modifier: Modifier = Modifier,
    beforeLabel: String = "Before",
    afterLabel: String = "After",
    darkStage: Boolean = false,
) {
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    val borderColor = if (darkStage) Color(0xFF3E3B36) else LemonInk
    val lightCheck = if (darkStage) Color(0xFF2B2926) else Color(0xFFF3F3F3)
    val darkCheck = if (darkStage) Color(0xFF22201D) else Color(0xFFDADADA)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.5.dp, borderColor, RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    splitFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
                }
            },
    ) {
        // Checkerboard transparency backdrop for the After image
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 14.dp.toPx()
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) lightCheck else darkCheck,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }

        // After image (full width underneath)
        Image(
            bitmap = afterBitmap.asImageBitmap(),
            contentDescription = afterLabel,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(6.dp),
        )

        // Before image clipped to left side of split line
        Image(
            bitmap = beforeBitmap.asImageBitmap(),
            contentDescription = beforeLabel,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .drawWithContent {
                    val clipX = size.width * splitFraction
                    clipRect(left = 0f, top = 0f, right = clipX, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
                .padding(6.dp),
        )

        // Vertical handle line + knob
        Canvas(modifier = Modifier.fillMaxSize()) {
            val x = size.width * splitFraction
            drawLine(
                color = LemonYellow,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 3.dp.toPx(),
            )
            drawCircle(color = LemonInk, radius = 15.dp.toPx(), center = Offset(x, size.height / 2f))
            drawCircle(color = LemonYellow, radius = 11.dp.toPx(), center = Offset(x, size.height / 2f))
        }

        // Corner labels
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(LemonInk.copy(alpha = 0.78f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(beforeLabel, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = LemonCream)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(LemonInk.copy(alpha = 0.78f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(afterLabel, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = LemonYellow)
        }
    }
}
