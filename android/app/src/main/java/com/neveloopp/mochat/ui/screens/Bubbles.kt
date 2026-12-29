package com.neveloopp.mochat.ui.screens

import com.neveloopp.mochat.ui.kit.themeShader
import com.neveloopp.mochat.ui.kit.shimmer
import androidx.compose.material.icons.rounded.LooksOne
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.neveloopp.mochat.data.*
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun view(context: Context, file: File, mime: String) {
    if (mime.startsWith("image/") || mime.startsWith("video/")) {
        context.startActivity(Intent(context, com.neveloopp.mochat.ViewerActivity::class.java).putExtra("path", file.path).putExtra("mime", mime))
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, "Abrir con"))
}

@Composable
fun Bubble(
    repository: Repository,
    message: Message,
    quoted: Message?,
    author: User?,
    mine: Boolean,
    tail: Boolean,
    onReply: () -> Unit,
    onMenu: () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    var raw by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val reply by rememberUpdatedState(onReply)
    val sticker = message.content.optBoolean("sticker")
    val ink = if (sticker) Ink.White else Ink.on(if (mine) Ink.Mine else Ink.Other)
    val soft = if (sticker) Ink.Soft else ink.copy(alpha = 0.6f)
    val corner = Ink.Corner.dp
    val small = 7.dp
    val shape = RoundedCornerShape(
        topStart = corner,
        topEnd = corner,
        bottomStart = if (!mine && tail) small else corner,
        bottomEnd = if (mine && tail) small else corner,
    )

    Box(Modifier.fillMaxWidth().padding(bottom = if (tail) 8.dp else 2.dp)) {
        Icon(
            Icons.AutoMirrored.Rounded.Reply, null, tint = Ink.Soft,
            modifier = Modifier.align(Alignment.CenterStart).graphicsLayer {
                alpha = (offset.value / 120f).coerceIn(0f, 1f)
                scaleX = 0.6f + 0.4f * alpha
                scaleY = scaleX
            },
        )
        Column(
            Modifier.fillMaxWidth().graphicsLayer { translationX = offset.value }.pointerInput(message.id) {
                val release: () -> Unit = {
                    if (offset.value > 110f) reply()
                    scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 420f)) }
                }
                detectHorizontalDragGestures(onDragStart = { raw = 0f }, onDragEnd = release, onDragCancel = release) { change, amount ->
                    change.consume()
                    raw = (raw + amount).coerceAtLeast(0f)
                    scope.launch { offset.snapTo(rubberBand(raw, 260f)) }
                }
            },
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            message.content.optJSONObject("preview")?.let { LinkCard(it, Ink.White) }
            Column(
                Modifier.widthIn(max = 300.dp).press3D(maxTilt = 3f, pressedScale = 0.98f).clip(shape)
                    .background(if (sticker) Color.Transparent else if (mine) Ink.Mine else Ink.Other)
                    .themeShader(if (sticker) "" else if (mine) "bubbleMine" else "bubbleOther")
                    .tap(onLongClick = onMenu) {}
                    .animateContentSize()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                if (author != null) {
                    Text(author.name + if (author.isBot) " · bot" else "", color = Ink.tint(author.color), style = MaterialTheme.typography.labelMedium)
                }
                quoted?.let {
                    Column(Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(ink.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(it.preview(), color = soft, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                when (message.type) {
                    Type.STICKER -> Sticker(repository, message.content, message.senderId == repository.me, onMenu)
                    Type.TEXT -> Text(rich(message.content.optString("text")), color = ink, style = MaterialTheme.typography.bodyLarge)
                    Type.IMAGE -> if (message.content.has("pack")) PackCard(repository, message.content, ink) else if (message.content.optBoolean("sticker")) Sticker(repository, message.content, message.senderId == repository.me, onMenu) else if (message.content.optBoolean("once")) Once(repository, message.content, message.senderId == repository.me, ink, onMenu) else if (message.content.has("items")) Album(repository, message.content, ink, onMenu) else Picture(repository, message.content, ink, onMenu)
                    Type.FILE -> if (message.content.optString("mime").startsWith("audio/")) Music(repository, message.content, ink, onMenu)
                        else if (message.content.optString("mime").startsWith("video/")) Clip(repository, message.content, ink, onMenu)
                        else Document(repository, message.content, ink, soft, onMenu)
                    Type.VOICE -> Voice(repository, message.content, mine)
                    Type.POLL -> Poll(repository, message, ink, soft)
                    else -> Text(message.preview(), color = soft, style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.align(Alignment.End).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (message.editedAt > 0) Text("editado · ", color = soft, style = MaterialTheme.typography.labelSmall)
                    Text(clock(message.createdAt), color = soft, style = MaterialTheme.typography.labelSmall)
                    if (mine) {
                        val icon = when (message.status) {
                            Status.PENDING -> Icons.Rounded.Schedule
                            Status.FAILED -> Icons.Rounded.ErrorOutline
                            Status.SENT -> Icons.Rounded.Done
                            else -> Icons.Rounded.DoneAll
                        }
                        val tint = when (message.status) {
                            Status.READ -> Color(0xFF1F7AE0)
                            Status.FAILED -> Color(0xFFC62828)
                            else -> soft
                        }
                        Icon(icon, message.status.name, tint = tint, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                    }
                }
            }
            Buttons(message.replyMarkup)
            val reactions = message.reactions.keys().asSequence().map { message.reactions.getString(it) }.groupingBy { it }.eachCount()
            if (reactions.isNotEmpty()) {
                Row(Modifier.padding(top = 3.dp).clip(CircleShape).background(Ink.Cluster).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    reactions.forEach { (emoji, count) ->
                        Text(if (count > 1) "$emoji $count " else "$emoji ", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Buttons(markup: org.json.JSONObject?) {
    val rows = markup?.optJSONArray("inline") ?: return
    val handler = LocalUriHandler.current
    Column(Modifier.widthIn(max = 300.dp).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (index in 0 until rows.length()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.getJSONArray(index).objects().forEach { button ->
                    PillButton(button.optString("text"), Modifier.weight(1f), primary = false) {
                        val url = button.optString("url")
                        if (url.startsWith("https://")) handler.openUri(url)
                    }
                }
            }
        }
    }
}

@Composable
private fun Picture(repository: Repository, content: org.json.JSONObject, ink: Color, onMenu: () -> Unit, side: androidx.compose.ui.unit.Dp? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = rememberPicture(content.textOrNull("thumb"))
    var full by remember(content.optString("blobId")) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var slow by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); slow = true }
    LaunchedEffect(content.optString("blobId")) {
        runCatching {
            val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val target = repository.attachments.fetch(content)
                target to android.graphics.BitmapFactory.decodeFile(target.path)
            }
            file = loaded.first
            full = loaded.second
        }.onFailure { failed = true }
    }
    val ratio = (content.optInt("width", 1).toFloat() / content.optInt("height", 1).coerceAtLeast(1)).coerceIn(0.6f, 1.8f)
    Box(
        Modifier.width(side ?: 260.dp).aspectRatio(if (side != null) 1f else ratio).clip(RoundedCornerShape(14.dp)).background(Ink.Cluster)
            .tap(onLongClick = onMenu) { file?.let { scope.attempt(repository) { view(context, it, "image/*") } } },
    ) {
        (full ?: preview)?.let { Image(it.asImageBitmap(), "Foto", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (full == null && slow && !failed) Box(Modifier.fillMaxSize().shimmer(Color.Transparent))
    }
    content.optString("caption").takeIf { it.isNotBlank() }?.let { Text(it, color = ink, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun Once(repository: Repository, content: org.json.JSONObject, mine: Boolean, ink: Color, onMenu: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val seen = context.getSharedPreferences("once", android.content.Context.MODE_PRIVATE)
    val id = content.optString("blobId")
    var opened by remember(id) { mutableStateOf(seen.getBoolean(id, false)) }
    Row(
        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.08f))
            .tap(onLongClick = onMenu) {
                if (!mine && !opened) scope.attempt(repository) {
                    val file = repository.attachments.fetch(content)
                    seen.edit().putBoolean(id, true).apply()
                    opened = true
                    context.startActivity(Intent(context, com.neveloopp.mochat.ViewerActivity::class.java)
                        .putExtra("path", file.path).putExtra("mime", "image/jpeg").putExtra("once", true))
                }
            }.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.LooksOne, null, tint = ink.copy(alpha = if (opened) 0.4f else 1f))
        Text(if (mine) "Foto de una sola vista" else if (opened) "Foto abierta" else "Toca para ver", color = ink, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Album(repository: Repository, content: org.json.JSONObject, ink: Color, onMenu: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        content.getJSONArray("items").objects().chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                pair.forEach { item -> androidx.compose.runtime.key(item.optString("blobId")) { Picture(repository, item, ink, onMenu, 128.dp) } }
            }
        }
    }
    content.optString("caption").takeIf { it.isNotBlank() }?.let { Text(it, color = ink, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun StickerActions(source: File, picture: android.graphics.Bitmap?, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = com.neveloopp.mochat.data.Stickers
    var favorite by remember { mutableStateOf(store.isFavorite(context, store.stored(context, source))) }
    var packs by remember { mutableStateOf(false) }
    val create = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching { store.add(context, store.LOOSE, uri) }
        onClose()
    }
    fun done(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    com.neveloopp.mochat.ui.kit.Sheet(onClose) {
        picture?.let { Image(it.asImageBitmap(), "Sticker", Modifier.fillMaxWidth().height(180.dp).padding(bottom = 12.dp), contentScale = ContentScale.Fit) }
        com.neveloopp.mochat.ui.kit.Group {
            com.neveloopp.mochat.ui.kit.Entry(if (favorite) "Quitar de favoritos" else "Añadir a favoritos") {
                if (favorite) store.toggle(context, store.stored(context, source)) else store.keep(context, source)
                favorite = !favorite
            }
            com.neveloopp.mochat.ui.kit.Entry("Añadir a un paquete de stickers") { packs = !packs }
            if (packs) store.packs(context).filter { it != store.FAVORITES }.forEach { pack ->
                com.neveloopp.mochat.ui.kit.Entry("    $pack") { store.receive(context, pack, source); done("Añadido a $pack"); onClose() }
            }
            com.neveloopp.mochat.ui.kit.Entry("Crear el tuyo") {
                create.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }
}

@Composable
private fun Sticker(repository: Repository, content: org.json.JSONObject, mine: Boolean, onMenu: () -> Unit) {
    val context = LocalContext.current
    val id = content.optString("blobId")
    var file by remember(id) { mutableStateOf<File?>(null) }
    var picture by remember(id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(id) {
        runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                repository.attachments.fetch(content).let { it to android.graphics.BitmapFactory.decodeFile(it.path) }
            }
        }.onSuccess { file = it.first; picture = it.second }
    }
    content.optString("caption").takeIf { it.isNotBlank() }?.let {
        Text(rich(it), Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) Ink.Primary else Ink.FieldFocused).padding(horizontal = 14.dp, vertical = 9.dp),
            color = if (mine) Ink.Black else Ink.White, style = MaterialTheme.typography.bodyLarge)
    }
    var sheet by remember { mutableStateOf(false) }
    file?.let { if (sheet) StickerActions(it, picture) { sheet = false } }
    Box(Modifier.size(150.dp).tap(onLongClick = onMenu) { sheet = file != null }) {
        val ready = picture
        if (ready == null) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).shimmer())
        else Image(ready.asImageBitmap(), "Sticker", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun Music(repository: Repository, content: org.json.JSONObject, ink: Color, onMenu: () -> Unit) {
    val scope = rememberCoroutineScope()
    val id = content.optString("blobId")
    var player by remember(id) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(id) { mutableStateOf(false) }
    var progress by remember(id) { mutableFloatStateOf(0f) }
    val cover = remember(id) {
        runCatching {
            val bytes = android.util.Base64.decode(content.getString("cover"), android.util.Base64.NO_WRAP)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
        }.getOrNull()
    }
    DisposableEffect(id) { onDispose { player?.release() } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { progress = it.currentPosition.toFloat() / it.duration.coerceAtLeast(1) }
            delay(100)
        }
    }
    fun toggle() {
        val current = player
        if (current != null) {
            if (playing) current.pause() else current.start()
            playing = !playing
        } else scope.attempt(repository) {
            val file = repository.attachments.fetch(content)
            if (player == null) player = MediaPlayer().apply {
                setDataSource(file.path)
                prepare()
                setOnCompletionListener { playing = false; progress = 0f }
                start()
                playing = true
            }
        }
    }
    Column(Modifier.width(250.dp)) {
        Row(Modifier.tap(onLongClick = onMenu) { toggle() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(ink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                cover?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Text(if (playing) "❚❚" else "▶", color = if (cover == null) ink else Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f)) {
                Text(content.optString("title").ifEmpty { content.optString("name") }, color = ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(content.optString("artist").ifEmpty { "Audio" }, color = ink.copy(alpha = 0.7f), maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
        }
        androidx.compose.material3.Slider(
            progress,
            { value -> progress = value; player?.let { it.seekTo((value * it.duration).toInt()) } },
            enabled = player != null,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = ink.copy(alpha = 0.2f),
                disabledThumbColor = ink.copy(alpha = 0.4f), disabledActiveTrackColor = ink.copy(alpha = 0.4f), disabledInactiveTrackColor = ink.copy(alpha = 0.2f),
            ),
        )
    }
}

@Composable
private fun LinkCard(card: org.json.JSONObject, ink: Color) {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val url = card.optString("url")
    val image = remember(url) {
        runCatching {
            val bytes = android.util.Base64.decode(card.getString("image"), android.util.Base64.NO_WRAP)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
        }.getOrNull()
    }
    Column(Modifier.width(260.dp).padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(ink.copy(alpha = 0.08f)).tap { links.openUri(url) }) {
        image?.let { Image(it, null, Modifier.fillMaxWidth().height(130.dp), contentScale = ContentScale.Crop) }
        Column(Modifier.padding(10.dp)) {
            Text(card.optString("title"), color = ink, maxLines = 2, style = MaterialTheme.typography.titleSmall)
            card.optString("description").takeIf { it.isNotBlank() }?.let { Text(it, color = ink.copy(alpha = 0.7f), maxLines = 2, style = MaterialTheme.typography.bodySmall) }
            Text(android.net.Uri.parse(url).host.orEmpty(), color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Clip(repository: Repository, content: org.json.JSONObject, ink: Color, onMenu: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cover = remember(content.optString("blobId")) {
        runCatching {
            val bytes = android.util.Base64.decode(content.getString("cover"), android.util.Base64.NO_WRAP)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
        }.getOrNull()
    }
    var loading by remember { mutableStateOf(false) }
    Box(Modifier.width(240.dp).height(280.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).tap(onLongClick = onMenu) {
        if (!loading) scope.attempt(repository) {
            loading = true
            try {
                val file = repository.attachments.fetch(content)
                context.startActivity(Intent(context, com.neveloopp.mochat.ViewerActivity::class.java).putExtra("path", file.path).putExtra("mime", "video/mp4"))
            } finally { loading = false }
        }
    }, contentAlignment = Alignment.Center) {
        cover?.let { Image(it, "Vídeo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (loading) Box(Modifier.fillMaxSize().shimmer(Color.Black.copy(alpha = 0.4f)))
        Text(if (loading) "Cargando…" else "▶", Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, style = MaterialTheme.typography.titleLarge)
    }
    content.optString("caption").takeIf { it.isNotBlank() }?.let { Text(rich(it), color = ink, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun PackCard(repository: Repository, content: org.json.JSONObject, ink: Color) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val items = content.getJSONArray("items")
    Column(Modifier.width(230.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pack «${content.optString("pack")}» · ${items.length()} stickers", color = ink, style = MaterialTheme.typography.titleSmall)
        com.neveloopp.mochat.ui.kit.PillButton(if (busy) "Guardando…" else "Añadir pack", Modifier.fillMaxWidth(), primary = false, enabled = !busy) {
            scope.attempt(repository) {
                busy = true
                try {
                    for (i in 0 until minOf(items.length(), 30)) com.neveloopp.mochat.data.Stickers.receive(context, content.optString("pack"), repository.attachments.fetch(items.getJSONObject(i)))
                    android.widget.Toast.makeText(context, "Pack añadido", android.widget.Toast.LENGTH_SHORT).show()
                } finally { busy = false }
            }
        }
    }
}

@Composable
private fun Document(repository: Repository, content: org.json.JSONObject, ink: Color, soft: Color, onMenu: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(
        Modifier.tap(onLongClick = onMenu) {
            busy = true
            scope.attempt(repository) { view(context, repository.attachments.fetch(content), content.optString("mime", "*/*")) }
                .invokeOnCompletion { busy = false }
        }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = ink, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(content.optString("name"), color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text(if (busy) "Descifrando…" else weight(content.optLong("size")), color = soft, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Voice(repository: Repository, content: org.json.JSONObject, mine: Boolean) {
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val total = content.optLong("durationMs")
    val ink = if (mine) Ink.Black else Ink.White

    DisposableEffect(Unit) { onDispose { player?.release() } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { progress = it.currentPosition.toFloat() / it.duration.coerceAtLeast(1) }
            delay(50)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).press3D(pressedScale = 0.9f).clip(CircleShape).background(ink.copy(alpha = 0.12f)).tap {
                val current = player
                if (current == null) {
                    scope.attempt(repository) {
                        val file = repository.attachments.fetch(content)
                        if (player == null) {
                            player = MediaPlayer().apply {
                                setDataSource(file.path)
                                prepare()
                                setOnCompletionListener {
                                    playing = false
                                    progress = 0f
                                }
                                start()
                            }
                            playing = true
                        }
                    }
                } else {
                    if (playing) current.pause() else current.start()
                    playing = !playing
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir", tint = ink)
        }
        Spacer(Modifier.width(10.dp))
        val seed = content.optString("blobId").hashCode()
        Row(Modifier.width(150.dp).height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(28) { bar ->
                val level = 6 + Math.floorMod(seed * (bar + 7) * 31, 20)
                Box(Modifier.width(3.dp).height(level.dp).clip(CircleShape).background(ink.copy(alpha = if (bar / 28f < progress) 1f else 0.3f)))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(duration(total), color = ink, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Poll(repository: Repository, message: Message, ink: Color, soft: Color) {
    val options = message.content.optJSONArray("options")?.strings().orEmpty()
    val votes = message.content.optJSONObject("votes")
    val picks = votes?.keys()?.asSequence()?.map { votes.getInt(it) }?.toList().orEmpty()
    val mine = votes?.optInt(repository.me, -1) ?: -1

    Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(message.content.optString("question"), color = ink, style = MaterialTheme.typography.titleMedium)
        options.forEachIndexed { index, option ->
            val count = picks.count { it == index }
            val share by animateFloatAsState(if (picks.isEmpty()) 0f else count.toFloat() / picks.size, spring(dampingRatio = 0.82f, stiffness = 260f), label = "poll")
            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp)).background(ink.copy(alpha = 0.07f)).tap { repository.castVote(message, index) }) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(ink.copy(alpha = if (index == mine) 0.22f else 0.11f)))
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(option, color = ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$count", color = soft, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
