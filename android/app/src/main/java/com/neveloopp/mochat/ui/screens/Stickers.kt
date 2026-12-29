package com.neveloopp.mochat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.data.Stickers
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import kotlinx.coroutines.*
import java.io.File

private object Beside : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = if (anchorBounds.right + popupContentSize.width <= windowSize.width) anchorBounds.right else (anchorBounds.left - popupContentSize.width).coerceAtLeast(0)
        return IntOffset(x, anchorBounds.top.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

@Composable
fun StickerThumb(file: File, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    val ready = picture
    if (ready == null) Box(modifier.clip(RoundedCornerShape(16.dp)).shimmer())
    else Image(ready, "Sticker", modifier, contentScale = ContentScale.Fit)
}

@Composable
fun StickerSheet(onDismiss: () -> Unit, onWrite: (File) -> Unit, onPack: (String, List<File>) -> Unit, onSend: (File, String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    val packs = remember(version) { Stickers.packs(context) }
    val pack = packs[tab.coerceIn(packs.indices)]
    val stickers = remember(version, pack) { Stickers.items(context, pack) }
    var held by remember(pack) { mutableStateOf<File?>(null) }
    var text by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        scope.launch {
            withContext(Dispatchers.IO) { uris.forEach { runCatching { Stickers.add(context, pack, it) } } }
            version++
        }
    }
    fun send(file: File, caption: String) {
        onSend(file, caption)
        onDismiss()
    }
    Sheet(onDismiss) {
        Chips(packs, tab, { tab = it })
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.fillMaxWidth().height(260.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(stickers, key = { it.path }) { file ->
                val fade by animateFloatAsState(if (held == null || held == file) 1f else 0.25f, label = "dim")
                Box(Modifier.animateItem().graphicsLayer { alpha = fade }) {
                    StickerThumb(file, Modifier.fillMaxWidth().aspectRatio(1f).press3D().tap(onLongClick = { held = file }) { send(file, "") })
                    if (held == file) Popup(Beside, { held = null }, PopupProperties(focusable = true)) {
                        Column(Modifier.width(200.dp).reveal(0).clip(RoundedCornerShape(22.dp)).background(Ink.Cluster).padding(6.dp)) {
                            val favorite = if (pack == Stickers.FAVORITES) "Quitar de favoritos" else "Favorito (añadir o quitar)"
                            listOf<Pair<String, () -> Unit>>(
                                "Enviar" to { send(file, "") },
                                "Enviar con texto" to { onWrite(file); onDismiss() },
                                favorite to { Stickers.toggle(context, file); held = null; version++ },
                                "Eliminar" to { Stickers.delete(context, file); held = null; version++ },
                            ).forEach { (label, action) ->
                                Text(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).tap { action() }.padding(horizontal = 14.dp, vertical = 12.dp),
                                    color = if (label == "Eliminar") Ink.Danger else Ink.White)
                            }
                        }
                    }
                }
            }
            if (stickers.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Aún no hay stickers aquí", color = Ink.Soft) }
        }
        Spacer(Modifier.height(12.dp))
        if (stickers.isNotEmpty()) PillButton("Enviar pack «$pack»", Modifier.fillMaxWidth(), primary = false) { onPack(pack, stickers); onDismiss() }
        if (naming) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(name, { name = it.take(24) }, "Nombre del pack", Modifier.weight(1f))
            CircleButton(Icons.Rounded.Check, "Crear", filled = true, size = 52.dp) { Stickers.create(context, name); name = ""; naming = false; version++ }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Crear sticker", Modifier.weight(1f)) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            PillButton("Nuevo pack", Modifier.weight(1f), primary = false) { naming = true }
        }
    }
}
