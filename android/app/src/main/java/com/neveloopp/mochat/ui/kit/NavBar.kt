package com.neveloopp.mochat.ui.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.theme.Ink
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val Lead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
private val Trail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
private val Rise = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
private val Settle = spring<Float>(dampingRatio = 0.7f, stiffness = 300f)

private class Pill(initial: Int) {
    val start = Animatable(initial.toFloat())
    val end = Animatable(initial.toFloat())
    val lift = Animatable(0f)

    suspend fun moveTo(target: Float) = coroutineScope {
        val right = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (right) Trail else Lead) }
        end.animateTo(target, if (right) Lead else Trail)
    }
}

@Composable
fun NavBar(icons: List<ImageVector>, selected: Int, backdrop: Backdrop, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val pill = remember { Pill(selected) }
    val haptics = LocalHapticFeedback.current
    val pick by rememberUpdatedState(onPick)
    LaunchedEffect(selected) { pill.moveTo(selected.toFloat()) }

    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .press3D(maxTilt = 4f, pressedScale = 0.985f)
            .clip(CircleShape)
            .glass(backdrop, liquid = true)
            .border(0.6.dp, Ink.White.copy(alpha = 0.07f), CircleShape),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp)
                .drawBehind {
                    val slot = size.width / icons.size
                    val grow = pill.lift.value * 3.dp.toPx()
                    val top = 8.dp.toPx() - grow
                    val left = pill.start.value * slot + 2.dp.toPx() - grow
                    val width = (pill.end.value + 1f) * slot - 2.dp.toPx() + grow - left
                    val height = size.height - top * 2f
                    drawRoundRect(
                        Ink.White.copy(alpha = 0.1f * (1f + 0.7f * pill.lift.value)),
                        Offset(left, top),
                        Size(width, height),
                        CornerRadius(height / 2f),
                    )
                }
                .pointerInput(icons.size) {
                    coroutineScope {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val slot = size.width.toFloat() / icons.size
                            fun tabAt(x: Float) = (x / slot - 0.5f).coerceIn(0f, icons.size - 1f)
                            var x = down.position.x
                            var hovered = tabAt(x).roundToInt()
                            launch { pill.lift.animateTo(1f, Rise) }
                            launch { pill.moveTo(tabAt(x)) }
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                x = change.position.x
                                change.consume()
                                val over = tabAt(x).roundToInt()
                                if (over != hovered) {
                                    hovered = over
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                launch { pill.moveTo(tabAt(x)) }
                            }
                            val target = tabAt(x).roundToInt()
                            launch { pill.lift.animateTo(0f, Settle) }
                            launch { pill.moveTo(target.toFloat()) }
                            pick(target)
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icons.forEachIndexed { index, icon ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val middle = (pill.start.value + pill.end.value) / 2f
                    val lit = (1f - abs(middle - index)).coerceIn(0f, 1f)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = lerp(Ink.Soft, Ink.White, lit),
                        modifier = Modifier.size(24.dp).graphicsLayer {
                            scaleX = 1f + 0.08f * lit
                            scaleY = 1f + 0.08f * lit
                        },
                    )
                        androidx.compose.material3.Text(listOf("Chats", "Grupos", "Contactos", "Ajustes").getOrElse(index) { "" }, color = lerp(Ink.Soft, Ink.White, lit), style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
