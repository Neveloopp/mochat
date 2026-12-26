package com.neveloopp.mochat.ui.kit

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun rubberBand(over: Float, reach: Float): Float {
    if (over == 0f) return 0f
    return sign(over) * (1f - 1f / (abs(over) * 0.55f / reach + 1f)) * reach
}

private val Tilt = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)

fun Modifier.press3D(maxTilt: Float = 7f, pressedScale: Float = 0.97f): Modifier = composed {
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    var touch by remember { mutableStateOf(Offset.Zero) }
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touch = Offset(
                    ((down.position.x / size.width) * 2f - 1f).coerceIn(-1f, 1f),
                    ((down.position.y / size.height) * 2f - 1f).coerceIn(-1f, 1f),
                )
                scope.launch { press.animateTo(1f, Tilt) }
                waitForUpOrCancellation(PointerEventPass.Initial)
                scope.launch { press.animateTo(0f, Tilt) }
            }
        }
        .graphicsLayer {
            val t = press.value
            val s = 1f - (1f - pressedScale) * t
            scaleX = s
            scaleY = s
            rotationX = -touch.y * maxTilt * t
            rotationY = touch.x * maxTilt * t
            cameraDistance = 12f * density
        }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tap(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onLongClick = onLongClick?.let {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                it()
            }
        },
        onClick = onClick,
    )
}

fun Modifier.reveal(index: Int = 0): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(8) * 35L)
        progress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 300f))
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 26f * density
    }
}
