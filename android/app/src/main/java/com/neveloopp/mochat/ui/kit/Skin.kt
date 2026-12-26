package com.neveloopp.mochat.ui.kit

import com.neveloopp.mochat.ui.theme.Shaders
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.neveloopp.mochat.ui.theme.Ink

fun Modifier.themeShader(target: String): Modifier = composed {
    val shader = Ink.Effects[target]
    if (Build.VERSION.SDK_INT < 33 || shader !is RuntimeShader) return@composed this
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shader) {
        if (!Shaders.has(shader, "time")) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1e9f }
    }
    fun feed(width: Float, height: Float, density: Float) {
        Shaders.float(shader, "size", width, height)
        Shaders.float(shader, "time", time.floatValue)
        Shaders.float(shader, "density", density)
        Shaders.color(shader, "accent", Ink.Primary.toArgb())
        Shaders.color(shader, "background", Ink.Black.toArgb())
    }
    if (target == "screen" && Shaders.has(shader, "content")) graphicsLayer {
        feed(size.width, size.height, density)
        renderEffect = runCatching { RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect() }.getOrNull()
    } else if (target != "screen") drawBehind {
        feed(size.width, size.height, density)
        drawRect(ShaderBrush(shader))
    } else this
}
