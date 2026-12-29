@file:Suppress("DEPRECATION")

package com.neveloopp.mochat.ui.screens

import com.neveloopp.mochat.ui.kit.CircleButton
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import com.neveloopp.mochat.ui.kit.press3D
import com.neveloopp.mochat.ui.kit.themeShader
import com.neveloopp.mochat.ui.kit.shimmer
import com.neveloopp.mochat.ui.kit.reveal
import androidx.compose.material.icons.rounded.EmojiEmotions
import com.neveloopp.mochat.ui.kit.SkeletonBubbles
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.*
import com.neveloopp.mochat.ui.Navigator
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import com.neveloopp.mochat.ui.theme.Motion
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private class Recorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean = runCatching {
        val target = File.createTempFile("voice", ".m4a", context.cacheDir)
        file = target
        recorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(64_000)
            setAudioSamplingRate(44_100)
            setOutputFile(target.path)
            prepare()
            start()
        }
        startedAt = SystemClock.elapsedRealtime()
    }.onFailure { cancel() }.isSuccess

    fun finish(): Pair<ByteArray, Long>? {
        val length = SystemClock.elapsedRealtime() - startedAt
        val stopped = runCatching { recorder?.stop() }.isSuccess
        val bytes = if (stopped && length > 600) file?.readBytes() else null
        cancel()
        return bytes?.let { it to length }
    }

    fun cancel() {
        recorder?.release()
        recorder = null
        file?.delete()
        file = null
    }
}

@Composable
fun ChatScreen(repository: Repository, navigator: Navigator, chatId: String) {
    val conversations by repository.conversations.collectAsStateWithLifecycle()
    val messages by repository.messages.collectAsStateWithLifecycle()
    val loaded by repository.loaded.collectAsStateWithLifecycle()
    val typing by repository.typing.collectAsStateWithLifecycle()
    val chat = conversations.firstOrNull { it.chat.id == chatId }?.chat
    val me = repository.me
    val backdrop = rememberBackdrop()
    val list = rememberLazyListState()
    val context = LocalContext.current

    var draft by rememberSaveable(chatId) { mutableStateOf("") }
    var replyId by rememberSaveable(chatId) { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var attaching by remember { mutableStateOf(false) }
    var polling by remember { mutableStateOf(false) }

    DisposableEffect(chatId) {
        repository.open(chatId)
        onDispose { repository.open(null) }
    }

    if (chat == null) {
        LaunchedEffect(Unit) { navigator.home() }
        return
    }

    val byId = remember(messages) { messages.associateBy { it.id } }
    val newest = remember(messages) { messages.filterNot { it.content.has("story") }.asReversed() }
    LaunchedEffect(newest.firstOrNull()?.id) {
        val first = newest.firstOrNull() ?: return@LaunchedEffect
        if (first.senderId == me || list.firstVisibleItemIndex < 3) list.animateScrollToItem(0)
    }

    var chosen by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var editorOpen by remember { mutableStateOf(false) }
    var stickerSheet by remember { mutableStateOf(false) }
    var pendingSticker by remember { mutableStateOf<java.io.File?>(null) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris: List<Uri> ->
        if (uris.isNotEmpty()) { chosen = uris; editorOpen = true }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            repository.sendFile(chatId, it, replyId)
            replyId = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxSize().backdropSource(backdrop).background(Ink.Black)) {
        if (Ink.Wallpaper == null) ChatPattern()
        Ink.Wallpaper?.let {
            androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Ink.Black.copy(alpha = Ink.Dim)))
        }
        Box(Modifier.fillMaxSize().themeShader("chat"))
                    Glow(Ink.tint(chat.tint(me)).copy(alpha = 0.6f), Ink.tint(chat.tint(me) + 2).copy(alpha = 0.4f))
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = list,
                        reverseLayout = true,
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 120.dp, bottom = 8.dp),
                    ) {
                        itemsIndexed(newest, key = { _, m -> m.id }) { index, message ->
                            val older = newest.getOrNull(index + 1)
                            val newer = newest.getOrNull(index - 1)
                            Column(Modifier.animateItem()) {
                                if (older == null || !sameDay(older.createdAt, message.createdAt)) Chip(day(message.createdAt))
                                if (message.type == Type.SYSTEM) {
                                    Chip(message.preview())
                                } else {
                                    val mine = message.senderId == me
                                    val face: @Composable () -> Unit = {
                                        val user = chat.members.firstOrNull { it.id == message.senderId }
                                        if (user != null && newer?.senderId != message.senderId) Avatar(user.name, user.color, user.avatar, 30.dp, Modifier.padding(bottom = 8.dp))
                                        else Spacer(Modifier.width(30.dp))
                                    }
                                    Row(Modifier.padding(bottom = if (newer?.senderId == message.senderId && chat.members.any { it.id == message.senderId && it.isBot }) 7.dp else 0.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!mine) face()
                                        Column(Modifier.weight(1f)) {
                                            Bubble(
                                        repository = repository,
                                        message = message,
                                        quoted = message.replyTo?.let(byId::get),
                                        author = if (chat.isGroup && !mine && older?.senderId != message.senderId) {
                                            chat.members.firstOrNull { it.id == message.senderId }
                                        } else null,
                                        mine = mine,
                                        tail = newer?.senderId != message.senderId,
                                        onReply = { replyId = message.id },
                                        onMenu = { selected = message },
                                    )
                                            if (chat.members.any { it.id == message.senderId && it.isBot }) BotUi(repository, message)
                                        }
                                        if (mine) face()
                                    }
                                }
                            }
                        }
                        if (loaded != chatId) item { SkeletonBubbles() } else if (newest.isEmpty()) item { Chip("Los mensajes van cifrados de extremo a extremo") }
                    }
                }
                Row(
                    Modifier.statusBarsPadding().padding(10.dp).fillMaxWidth().height(64.dp).clip(CircleShape).glass(backdrop).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackButton { navigator.back() }
                    Spacer(Modifier.width(10.dp))
                    Row(Modifier.weight(1f).tap { navigator.go("info/$chatId") }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(chat.name(me), chat.tint(me), chat.picture(me), 42.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(chat.name(me), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val writer = typing[chatId]?.let { id -> chat.members.firstOrNull { it.id == id } }
                            val peer = chat.peer(me)
                            val status = when {
                                writer != null -> if (chat.isGroup) "${writer.name} está escribiendo…" else "escribiendo…"
                                chat.isGroup -> "${chat.members.size} miembros"
                                peer?.online == true -> "en línea"
                                peer != null && peer.lastSeen > 0 -> "visto ${stamp(peer.lastSeen)}"
                                else -> "toca para ver el perfil"
                            }
                            Text(status, color = if (writer != null || peer?.online == true) Ink.Online else Ink.Soft, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                    chat.peer(me)?.takeIf { !chat.isGroup && !it.isBot }?.let { other ->
                        val app = androidx.compose.ui.platform.LocalContext.current
                        fun dial(video: Boolean) = app.startActivity(android.content.Intent(app, com.neveloopp.mochat.CallActivity::class.java)
                            .putExtra("chat", chatId).putExtra("peer", other.id).putExtra("name", chat.name(me)).putExtra("video", video))
                        CircleButton(androidx.compose.material.icons.Icons.Rounded.Videocam, "Videollamada", size = 40.dp) { dial(true) }
                        Spacer(Modifier.width(6.dp))
                        CircleButton(androidx.compose.material.icons.Icons.Rounded.Call, "Llamar", size = 40.dp) { dial(false) }
                    }
                }
            }
            val processing by repository.processing.collectAsStateWithLifecycle()
            if (chatId in processing) Text("Procesando vídeo, se enviará solo…", Modifier.padding(horizontal = 24.dp).clip(CircleShape).shimmer().padding(horizontal = 14.dp, vertical = 6.dp), color = Ink.White, style = MaterialTheme.typography.labelMedium)
            if (!chat.canWrite(repository.me)) Text("Solo los administradores pueden escribir", Modifier.fillMaxWidth().padding(16.dp), color = Ink.Soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            else Composer(
                context = context,
                sticker = pendingSticker,
                onStickerClear = { pendingSticker = null },
                draft = draft,
                banner = editing?.let { "Editando: ${it.preview()}" } ?: replyId?.let(byId::get)?.let { "Respondiendo: ${it.preview()}" },
                onBannerClose = {
                    if (editing != null) draft = ""
                    editing = null
                    replyId = null
                },
                onDraft = {
                    if (draft.isEmpty() || (it.length / 12) != (draft.length / 12)) repository.sendTyping(chatId)
                    draft = it.take(8000)
                },
                onAttach = { attaching = true },
                onSend = {
                    val text = draft.trim()
                    com.neveloopp.mochat.Sfx.play("send")
                    val chosenSticker = pendingSticker
                    if (chosenSticker != null && editing == null) {
                        repository.sendSticker(chatId, chosenSticker, text, replyId)
                        pendingSticker = null
                        draft = ""
                        replyId = null
                    } else if (text.isNotEmpty()) {
                        val target = editing
                        if (target != null) repository.edit(target, text)
                        else repository.sendText(chatId, text, replyId)
                        draft = ""
                        editing = null
                        replyId = null
                    }
                },
                onVoice = { bytes, length ->
                    repository.sendVoice(chatId, bytes, length, replyId)
                    replyId = null
                },
            )
        }
    }

    if (attaching) {
        Sheet({ attaching = false }) {
            val choices = listOf(
                Triple("Galería", Icons.Rounded.Image, Color(0xFF1E88FF)) to { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                Triple("Documento", Icons.AutoMirrored.Rounded.InsertDriveFile, Color(0xFF8E6CFF)) to { files.launch("*/*") },
                Triple("Sticker", Icons.Rounded.EmojiEmotions, Color(0xFF00C49A)) to { stickerSheet = true },
                Triple("Encuesta", Icons.Rounded.Poll, Color(0xFFFFB300)) to { polling = true },
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                choices.forEachIndexed { i, (look, action) ->
                    Column(Modifier.reveal(i).press3D().tap { attaching = false; action() }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(width = 68.dp, height = 54.dp).clip(CircleShape).background(Ink.Field), contentAlignment = Alignment.Center) {
                            Icon(look.second, look.first, tint = look.third)
                        }
                        Text(look.first, color = Ink.Soft, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    if (stickerSheet) StickerSheet({ stickerSheet = false }, { pendingSticker = it }, { name, files -> repository.sendPack(chatId, name, files) }) { file, text ->
        repository.sendSticker(chatId, file, text, replyId)
        replyId = null
    }
    if (polling) PollSheet({ polling = false }) { repository.post(chatId, Type.POLL, it) }
    selected?.let { message ->
        MessageMenu(
            message = message,
            mine = message.senderId == me,
            onDismiss = { selected = null },
            onReact = { com.neveloopp.mochat.Sfx.play("react"); repository.toggleReaction(message, it) },
            onReply = { replyId = message.id },
            onEdit = {
                editing = message
                draft = message.content.optString("text")
            },
            onDelete = { repository.delete(message) },
        )
    }
    androidx.compose.animation.AnimatedVisibility(
        editorOpen,
        enter = androidx.compose.animation.slideInVertically(com.neveloopp.mochat.ui.theme.Motion.NavSlide) { it / 3 } + androidx.compose.animation.fadeIn(com.neveloopp.mochat.ui.theme.Motion.NavFade),
        exit = androidx.compose.animation.slideOutVertically(com.neveloopp.mochat.ui.theme.Motion.NavSlide) { it / 3 } + androidx.compose.animation.fadeOut(com.neveloopp.mochat.ui.theme.Motion.NavFade),
    ) {
        Editor(chosen, { editorOpen = false }) { uris, jobs, caption, once ->
            repository.sendMedia(chatId, uris, jobs, caption, replyId, once)
            replyId = null
            editorOpen = false
        }
    }
}

@Composable
private fun Chip(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.clip(CircleShape).background(Ink.Field).padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text(text, color = Ink.Soft, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun DraftPreview(draft: String) {
    val url = com.neveloopp.mochat.data.LinkPreview.link.find(draft)?.value?.takeUnless { com.neveloopp.mochat.Privacy.get("noPreviews") }
    var card by remember(url) { mutableStateOf(url?.let { com.neveloopp.mochat.data.LinkPreview.cache[it] }) }
    LaunchedEffect(url) {
        if (url != null && card == null) {
            kotlinx.coroutines.delay(600)
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.neveloopp.mochat.data.LinkPreview.fetch(url) } ?: JSONObject()
            com.neveloopp.mochat.data.LinkPreview.cache[url] = found
            card = found
        }
    }
    AnimatedVisibility(url != null && card?.length() != 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Field).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val ready = card
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ready == null) {
                    Box(Modifier.width(180.dp).height(14.dp).clip(CircleShape).shimmer(Ink.Cluster))
                    Box(Modifier.width(240.dp).height(10.dp).clip(CircleShape).shimmer(Ink.Cluster))
                } else {
                    Text(ready.optString("title"), color = Ink.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(ready.optString("description"), color = Ink.Soft, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                }
            }
            CircleButton(Icons.Rounded.Close, "Quitar vista previa", size = 30.dp) {
                url?.let { com.neveloopp.mochat.data.LinkPreview.cache[it] = JSONObject() }
                card = JSONObject()
            }
        }
    }
}

@Composable
private fun Composer(
    context: Context,
    sticker: java.io.File?,
    onStickerClear: () -> Unit,
    draft: String,
    banner: String?,
    onBannerClose: () -> Unit,
    onDraft: (String) -> Unit,
    onAttach: () -> Unit,
    onSend: () -> Unit,
    onVoice: (ByteArray, Long) -> Unit,
) {
    val recorder = remember { Recorder(context.applicationContext) }
    var recording by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
        var shown by remember { mutableStateOf("") }
        banner?.let { shown = it }
        AnimatedVisibility(banner != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Field).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(shown, color = Ink.Soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                CircleButton(Icons.Rounded.Close, "Cancelar", size = 30.dp, onClick = onBannerClose)
            }
        }
        DraftPreview(draft)
        Row(verticalAlignment = Alignment.Bottom) {
            if (recording) {
                CircleButton(Icons.Rounded.Delete, "Descartar", size = 52.dp) {
                    recorder.cancel()
                    recording = false
                }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(52.dp).clip(CircleShape).background(Ink.Danger.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Text("Grabando nota de voz…", color = Ink.Danger, style = MaterialTheme.typography.titleSmall)
                }
            } else {
                CircleButton(Icons.Rounded.Add, "Adjuntar", size = 52.dp, onClick = onAttach)
                sticker?.let {
                    Box(Modifier.padding(start = 8.dp).size(52.dp).reveal(0).tap { onStickerClear() }) {
                        StickerThumb(it, Modifier.fillMaxSize())
                        Text("✕", Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Ink.Cluster).padding(horizontal = 4.dp), color = Ink.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Field(draft, onDraft, "Mensaje", Modifier.weight(1f).padding(horizontal = 8.dp), singleLine = false)
            }
            val mode = if (draft.isNotBlank() || sticker != null) 0 else if (recording) 1 else 2
            AnimatedContent(mode, transitionSpec = {
                (scaleIn(Motion.Snappy, 0.6f) + fadeIn()) togetherWith (scaleOut(Motion.Snappy, 0.6f) + fadeOut())
            }, label = "send") { state ->
                val icon = if (state == 2) Icons.Rounded.Mic else Icons.AutoMirrored.Rounded.Send
                CircleButton(icon, if (state == 2) "Grabar" else "Enviar", filled = state != 2, size = 52.dp) {
                    when (state) {
                        0 -> onSend()
                        1 -> {
                            recording = false
                            recorder.finish()?.let { onVoice(it.first, it.second) }
                        }
                        else -> if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            recording = recorder.start()
                            if (recording) com.neveloopp.mochat.Sfx.play("record")
                        } else {
                            permission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PollSheet(onDismiss: () -> Unit, onCreate: (JSONObject) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    Sheet(onDismiss) {
        Text("Nueva encuesta", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Field(question, { question = it.take(200) }, "Pregunta")
        options.forEachIndexed { index, value ->
            Spacer(Modifier.height(8.dp))
            Field(value, { options[index] = it.take(80) }, "Opción ${index + 1}")
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Otra opción", Modifier.weight(1f), primary = false, enabled = options.size < 8) { options.add("") }
            val filled = options.map { it.trim() }.filter { it.isNotEmpty() }
            PillButton("Enviar", Modifier.weight(1f), enabled = question.isNotBlank() && filled.size >= 2) {
                onCreate(JSONObject().put("question", question.trim()).put("options", JSONArray(filled)))
                onDismiss()
            }
        }
    }
}

@Composable
private fun MessageMenu(
    message: Message,
    mine: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var details by remember { mutableStateOf(false) }
    fun done(action: () -> Unit) {
        action()
        onDismiss()
    }
    val alive = message.type != "deleted"
    Sheet(onDismiss) {
        if (alive) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("👍", "❤️", "😂", "😮", "😢", "🔥", "👎", "👏", "🙏", "🎉", "😍", "🤣", "😡", "🤔", "😎", "🥺", "💀", "👀", "💯", "✅", "🤝", "💔", "🫡", "🤡").forEachIndexed { index, emoji ->
                    Box(
                        Modifier.reveal(index).size(48.dp).press3D(pressedScale = 0.8f).clip(CircleShape).background(Ink.White.copy(alpha = 0.08f)).tap { done { onReact(emoji) } },
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, style = MaterialTheme.typography.headlineSmall) }
                }
            }
        }
        Group {
            if (alive) Entry("Responder", icon = Icons.AutoMirrored.Rounded.Reply) { done(onReply) }
            if (message.type == Type.TEXT) {
                Entry("Copiar", icon = Icons.Rounded.ContentCopy) {
                    done {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("mensaje", message.content.optString("text")))
                    }
                }
                if (mine) Entry("Editar", icon = Icons.Rounded.Edit) { done(onEdit) }
            }
            if (mine && alive) Entry("Eliminar para todos", icon = Icons.Rounded.Delete, danger = true) { done(onDelete) }
            Entry("Datos del mensaje", icon = Icons.Rounded.Info) { details = !details }
        }
        AnimatedVisibility(details) {
            Column(Modifier.padding(12.dp)) {
                listOf("id" to message.id, "type" to message.type, "senderType" to message.senderType, "chatId" to message.chatId, "v" to "${message.version}").forEach { (key, value) ->
                    Text("$key: $value", color = Ink.Soft, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
