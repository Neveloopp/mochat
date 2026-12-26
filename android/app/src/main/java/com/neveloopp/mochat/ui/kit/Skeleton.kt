package com.neveloopp.mochat.ui.kit

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.theme.Ink

fun Modifier.shimmer(base: Color = Ink.Field): Modifier = composed {
    val move by rememberInfiniteTransition(label = "shimmer")
        .animateFloat(-1f, 2f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    drawBehind {
        drawRect(base)
        val glow = listOf(Color.Transparent, Color.White.copy(alpha = 0.12f), Color.Transparent)
        drawRect(Brush.linearGradient(glow, Offset(size.width * (move - 0.6f), 0f), Offset(size.width * (move + 0.6f), size.height)))
    }
}

@Composable
fun SkeletonRows() = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
    repeat(7) { i ->
        Row(Modifier.reveal(i), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).shimmer())
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.width((110 + i * 37 % 80).dp).height(15.dp).clip(CircleShape).shimmer())
                Box(Modifier.width((160 + i * 53 % 90).dp).height(12.dp).clip(CircleShape).shimmer())
            }
        }
    }
}

@Composable
fun SkeletonBubbles() = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    listOf(180 to false, 240 to false, 130 to true, 210 to false, 160 to true, 250 to true).forEachIndexed { i, (width, mine) ->
        Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.reveal(i).width(width.dp).height(if (i % 3 == 1) 66.dp else 44.dp).clip(RoundedCornerShape(22.dp)).shimmer())
        }
    }
}
