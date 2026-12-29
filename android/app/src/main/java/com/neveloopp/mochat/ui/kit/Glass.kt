package com.neveloopp.mochat.ui.kit

import com.neveloopp.mochat.ui.theme.Ink
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

@Stable
class Backdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

fun Modifier.glass(backdrop: Backdrop, tint: Color = Ink.Field, liquid: Boolean = false): Modifier = composed {
    val blurred = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    this
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawWithContent {
            val shader = com.neveloopp.mochat.ui.theme.Ink.Liquid.takeIf { liquid }
            if (Build.VERSION.SDK_INT >= 33 && shader is android.graphics.RuntimeShader) {
                fun set(name: String, vararg values: Float) = com.neveloopp.mochat.ui.theme.Shaders.float(shader, name, *values)
                set("size", size.width, size.height)
                set("radius", size.height / 2)
                set("density", density)
                val soft = com.neveloopp.mochat.ui.theme.Ink.LiquidBlur.dp.toPx()
                blurred.renderEffect = android.graphics.RenderEffect.createChainEffect(
                    android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content"),
                    android.graphics.RenderEffect.createBlurEffect(soft, soft, android.graphics.Shader.TileMode.CLAMP),
                ).asComposeRenderEffect()
                blurred.record {
                    drawRect(Ink.Black)
                    translate(backdrop.origin.x - position.x, backdrop.origin.y - position.y) { drawLayer(backdrop.layer) }
                }
                drawLayer(blurred)
                drawContent()
                return@drawWithContent
            }
            if (canBlur) {
                val radius = 24.dp.toPx()
                blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                blurred.record {
                    drawRect(Ink.Black)
                    translate(backdrop.origin.x - position.x, backdrop.origin.y - position.y) {
                        drawLayer(backdrop.layer)
                    }
                }
                drawLayer(blurred)
            }
            drawRect(tint.copy(alpha = if (canBlur) 0.72f else 0.96f))
            drawContent()
        }
}
