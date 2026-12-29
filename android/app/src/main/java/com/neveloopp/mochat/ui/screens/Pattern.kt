package com.neveloopp.mochat.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.theme.Ink

@Composable
fun ChatPattern() = Canvas(Modifier.fillMaxSize()) {
    val step = 56.dp.toPx()
    val line = Stroke(1.5.dp.toPx())
    val color = Ink.Primary.copy(alpha = 0.06f)
    var row = 0
    var y = step / 2
    while (y < size.height) {
        var x = if (row % 2 == 0) step / 2 else step
        var column = 0
        while (x < size.width) {
            val r = 7.dp.toPx()
            when ((row + column) % 3) {
                0 -> drawCircle(color, r, Offset(x, y), style = line)
                1 -> drawRoundRect(color, Offset(x - r * 1.3f, y - r), Size(r * 2.6f, r * 1.8f), CornerRadius(r * 0.7f), style = line)
                else -> {
                    drawLine(color, Offset(x - r, y), Offset(x + r, y), line.width)
                    drawLine(color, Offset(x, y - r), Offset(x, y + r), line.width)
                }
            }
            x += step
            column++
        }
        y += step
        row++
    }
}
