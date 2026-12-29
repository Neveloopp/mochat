package com.neveloopp.mochat.ui.screens

import com.neveloopp.mochat.ui.theme.Ink
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.Message
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.data.User
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.*
import kotlinx.coroutines.*

@Composable
fun StoriesRow(repository: Repository) {
    val stories by repository.stories.collectAsStateWithLifecycle()
    val conversations by repository.conversations.collectAsStateWithLifecycle()
    val since = System.currentTimeMillis() - 86_400_000
    val groups = stories.filter { it.createdAt > since }.groupBy { it.senderId }
    val people = remember(conversations) { conversations.flatMap { it.chat.members }.associateBy { it.id } }
    var watching by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            repository.postStory(text.trim(), uri)
            text = ""
            writing = false
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CircleButton(Icons.Rounded.Add, "Nuevo estado", size = 60.dp) { writing = true }
            Text("Tu estado", color = Ink.Soft, style = MaterialTheme.typography.labelSmall)
        }
        groups.keys.sortedByDescending { it == repository.me }.forEachIndexed { i, id ->
            val user: User? = people[id]
            val name = if (id == repository.me) "Yo" else user?.name ?: "Contacto"
            Column(Modifier.reveal(i).press3D().tap { watching = id }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(60.dp).border(2.dp, Ink.Primary, CircleShape), contentAlignment = Alignment.Center) {
                    Avatar(name, user?.color ?: 0, user?.avatar, 50.dp)
                }
                Text(name.take(10), color = Ink.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    watching?.let { id ->
        groups[id]?.let { items -> Viewer(repository, if (id == repository.me) "Tu estado" else people[id]?.name ?: "Contacto", items) { watching = null } }
    }
    if (writing) Sheet({ writing = false }) {
        Field(text, { text = it.take(280) }, "¿Qué estás pensando?", singleLine = false)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Publicar texto", Modifier.weight(1f), enabled = text.isNotBlank()) {
                repository.postStory(text.trim(), null)
                text = ""
                writing = false
            }
            PillButton("Con foto", Modifier.weight(1f), primary = false) { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        Text("Lo ven tus contactos de chats privados durante 24 horas.", color = Ink.Soft, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Viewer(repository: Repository, name: String, items: List<Message>, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var index by remember { mutableIntStateOf(0) }
        val message = items[index.coerceAtMost(items.lastIndex)]
        val isPhoto = message.content.has("blobId")
        var picture by remember(message.id) { mutableStateOf<ImageBitmap?>(null) }
        val progress = remember { Animatable(0f) }
        var listing by remember { mutableStateOf(false) }
        LaunchedEffect(message.id, listing) {
            if (listing) return@LaunchedEffect
            repository.seenStory(message)
            progress.snapTo(0f)
            if (isPhoto) picture = runCatching {
                withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(repository.attachments.fetch(message.content).path).asImageBitmap() }
            }.getOrNull()
            progress.animateTo(1f, tween(6000, easing = LinearEasing))
            if (index < items.lastIndex) index++ else onClose()
        }
        Box(Modifier.fillMaxSize().background(Ink.Black).tap { if (index < items.lastIndex) index++ else onClose() }, Alignment.Center) {
            val appear = (progress.value * 14f).coerceIn(0f, 1f)
            val content = Modifier.graphicsLayer { alpha = appear; scaleX = 0.96f + 0.04f * appear; scaleY = scaleX }
            if (!isPhoto) Text(message.content.optString("text"), content.padding(32.dp), Ink.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
            else picture?.let { Image(it, null, content.fillMaxSize(), contentScale = ContentScale.Fit) } ?: Box(Modifier.fillMaxWidth().height(360.dp).shimmer())
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Ink.White.copy(alpha = 0.25f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(if (i < index) 1f else if (i == index) progress.value else 0f).background(Ink.White))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Ink.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    CircleButton(Icons.Rounded.Close, "Cerrar", onClick = onClose)
                }
            }
            if (message.senderId == repository.me) {
                val seen = remember(message.id, listing) { repository.viewers(message.content.optString("story")) }
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (listing) Sheet({ listing = false }) {
                        Group(title = "Vieron tu estado") {
                            if (seen.isEmpty()) Text("Todavía nadie (o tienen ocultas las lecturas)", Modifier.padding(16.dp), color = Ink.Soft)
                            seen.forEach { user ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Avatar(user.name, user.color, user.avatar, 46.dp, online = user.online)
                                    Column(Modifier.weight(1f)) {
                                        Text(user.name, color = Ink.White, style = MaterialTheme.typography.titleSmall)
                                        Text("@" + user.username, color = Ink.Soft, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(if (user.online) "en línea" else "desconectado", color = if (user.online) Ink.Primary else Ink.Soft, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    PillButton("Visto por ${seen.size}", primary = false) { listing = !listing }
                }
            }
            message.content.optString("caption").takeIf { it.isNotBlank() }?.let {
                Text(it, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp), Ink.White, textAlign = TextAlign.Center)
            }
        }
    }
}
