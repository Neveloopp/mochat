package com.neveloopp.mochat.ui.screens

import androidx.compose.material.icons.rounded.NotificationsOff
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.crypto.b64
import com.neveloopp.mochat.data.*
import com.neveloopp.mochat.ui.Navigator
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
private fun Page(tint: Int, navigator: Navigator, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Glow(Ink.tint(tint), Ink.tint(tint + 3))
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth()) { BackButton { navigator.back() } }
            content()
        }
    }
}

@Composable
private fun rememberPhotoPicker(repository: Repository, onPicked: suspend (String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            scope.attempt(repository) {
                val encoded = withContext(Dispatchers.IO) { repository.attachments.picture(uri, 320, 80).first.b64() }
                onPicked(encoded)
            }
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
private fun Portrait(name: String, color: Int, picture: String?, onChange: (() -> Unit)?) {
    Box(Modifier.padding(vertical = 12.dp).press3D(maxTilt = 14f).then(if (onChange != null) Modifier.tap(onClick = onChange) else Modifier)) {
        Avatar(name, color, picture, 132.dp)
        if (onChange != null) Icon(Icons.Rounded.CameraAlt, "Cambiar foto", tint = Ink.White, modifier = Modifier.align(Alignment.BottomEnd).size(30.dp))
    }
}

private val ProfileFields = listOf("pronouns" to "Pronombres", "birthday" to "Cumpleaños", "location" to "Ciudad", "link" to "Enlace")

@Composable
fun ProfileScreen(repository: Repository, navigator: Navigator) {
    val session by repository.session.collectAsStateWithLifecycle()
    val me = session.me ?: return
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(me.name) }
    var about by remember { mutableStateOf(me.about) }
    val saved = remember { JSONObject(me.extra) }
    val extra = remember { ProfileFields.map { mutableStateOf(saved.optString(it.first)) } }
    val pick = rememberPhotoPicker(repository) { repository.updateProfile(JSONObject().put("avatar", it)) }

    Page(me.color, navigator) {
        Cover(repository, JSONObject(me.extra).optString("banner")) { Portrait(me.name, me.color, me.avatar, pick) }
        Text("@${me.username}", color = Ink.Soft)
        Spacer(Modifier.height(20.dp))
        BannerEditor(repository)
        Spacer(Modifier.height(10.dp))
        Field(name, { name = it.take(40) }, "Nombre")
        Spacer(Modifier.height(10.dp))
        Field(about, { about = it.take(140) }, "Sobre ti", singleLine = false)
        ProfileFields.forEachIndexed { i, (key, label) ->
            Spacer(Modifier.height(10.dp))
            Field(extra[i].value, { extra[i].value = it.take(if (key == "link") 100 else 20) }, label)
        }
        Spacer(Modifier.height(16.dp))
        PillButton("Guardar", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
            scope.attempt(repository) {
                repository.updateProfile(JSONObject().put("name", name.trim()).put("about", about.trim())
                    .put("extra", JSONObject().also { json -> ProfileFields.forEachIndexed { i, field -> json.put(field.first, extra[i].value.trim()) } }))
                navigator.back()
            }
        }
    }
}

@Composable
fun InfoScreen(repository: Repository, navigator: Navigator, chatId: String) {
    val conversations by repository.conversations.collectAsStateWithLifecycle()
    val conversation = conversations.firstOrNull { it.chat.id == chatId }
    if (conversation == null) {
        LaunchedEffect(Unit) { navigator.home() }
        return
    }
    if (conversation.chat.isGroup) GroupInfo(repository, navigator, conversation) else PersonInfo(repository, navigator, conversation)
}

@Composable
private fun Flags(repository: Repository, conversation: Conversation) {
    Group(title = "Conversación") {
        Entry("Silenciar", icon = Icons.Rounded.NotificationsOff, trailing = {
            AppSwitch(conversation.muted) { repository.toggleFlag("muted", conversation.chat.id) }
        })
        Entry("Fijar arriba", icon = Icons.Rounded.PushPin, trailing = {
            AppSwitch(conversation.pinned) { repository.toggleFlag("pinned", conversation.chat.id) }
        })
    }
}

@Composable
private fun PersonInfo(repository: Repository, navigator: Navigator, conversation: Conversation) {
    val peer = conversation.chat.peer(repository.me) ?: return
    val number by produceState<String?>(null, peer.id) { value = withContext(Dispatchers.IO) { repository.safetyNumber(peer.id) } }
    Page(peer.color, navigator) {
        Cover(repository, JSONObject(peer.extra).optString("banner")) { Portrait(peer.name, peer.color, peer.avatar, null) }
        Text(peer.name, style = MaterialTheme.typography.headlineMedium)
        Text("@${peer.username}" + if (peer.isBot) " · bot" else "", color = Ink.Soft)
        if (peer.about.isNotEmpty()) Text(peer.about, modifier = Modifier.padding(top = 8.dp))
        val info = JSONObject(peer.extra)
        val links = androidx.compose.ui.platform.LocalUriHandler.current
        if (ProfileFields.any { info.optString(it.first).isNotEmpty() }) Group(title = "Perfil") {
            ProfileFields.forEach { (key, label) ->
                val value = info.optString(key)
                if (value.isNotEmpty()) Entry(value, detail = label, onClick = if (key == "link") ({
                    links.openUri(if (value.startsWith("http")) value else "https://$value")
                }) else null)
            }
        }
        Flags(repository, conversation)
        Group(title = "Código de seguridad") {
            Text(
                number?.chunked(5)?.chunked(4)?.joinToString("\n") { it.joinToString("  ") }
                    ?: "Aparecerá después del primer mensaje.",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(18.dp),
            )
            if (number != null) Text("Compáralo en persona con ${peer.name}. Si coincide, nadie está en medio.", color = Ink.Soft, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun GroupInfo(repository: Repository, navigator: Navigator, conversation: Conversation) {
    val chat = conversation.chat
    val me = repository.me
    val mine = chat.members.firstOrNull { it.id == me }?.role ?: "member"
    val admin = mine != "member"
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var member by remember { mutableStateOf<User?>(null) }
    val pick = rememberPhotoPicker(repository) { repository.updateGroup(chat.id, JSONObject().put("avatar", it)) }

    Page(chat.color, navigator) {
        val canEdit = admin || chat.rule("edit") == "all"
        Cover(repository, chat.banner) { Portrait(chat.title, chat.color, chat.avatar, if (canEdit) pick else null) }
        if (canEdit) GroupBanner(repository, chat)
        if (admin) InviteSection(repository, chat.id)
        if (admin) Group(title = "Permisos") {
            listOf("send" to "Solo admins escriben", "edit" to "Solo admins editan la info", "add" to "Solo admins añaden miembros", "approve" to "Aprobar a quien entra por enlace").forEach { (key, label) ->
                val on = chat.rule(key) == "admins"
                Entry(label, trailing = {
                    AppSwitch(on) { scope.attempt(repository) { repository.updateGroup(chat.id, JSONObject().put("settings", JSONObject().put(key, if (on) "all" else "admins"))) } }
                })
            }
        }
        Text(chat.title, style = MaterialTheme.typography.headlineMedium)
        if (chat.about.isNotEmpty()) Text(chat.about, color = Ink.Soft)
        Flags(repository, conversation)
        Group(title = "${chat.members.size} miembros") {
            if (admin) {
                Entry("Editar grupo", icon = Icons.Rounded.Edit) { renaming = true }
                Entry("Añadir persona", icon = Icons.Rounded.Add) { adding = true }
            }
            chat.members.forEach { user ->
                val role = when (user.role) {
                    "owner" -> "Creador"
                    "admin" -> "Admin"
                    else -> null
                }
                Entry(
                    if (user.id == me) "Tú" else user.name,
                    detail = "@${user.username}" + (role?.let { " · $it" } ?: ""),
                    leading = { Avatar(user.name, user.color, user.avatar, 44.dp, online = user.online) },
                    onClick = if (user.id != me) ({ member = user }) else null,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Group {
            Entry("Salir del grupo", icon = Icons.AutoMirrored.Rounded.Logout, danger = true) {
                scope.attempt(repository) { repository.removeMember(chat.id, me) }
            }
        }
    }

    member?.let { user ->
        Sheet({ member = null }) {
            Text(user.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 10.dp))
            Group {
                Entry("Enviar mensaje", icon = Icons.Rounded.ChatBubble) {
                    member = null
                    scope.attempt(repository) { navigator.openChat(repository.startDirect(user.id)) }
                }
                if (mine == "owner") {
                    val promote = user.role == "member"
                    Entry(if (promote) "Hacer admin" else "Quitar admin", icon = Icons.Rounded.Shield) {
                        member = null
                        scope.attempt(repository) { repository.setRole(chat.id, user.id, if (promote) "admin" else "member") }
                    }
                }
                if (mine == "owner" || (mine == "admin" && user.role == "member")) {
                    Entry("Eliminar del grupo", icon = Icons.Rounded.Delete, danger = true) {
                        member = null
                        scope.attempt(repository) { repository.removeMember(chat.id, user.id) }
                    }
                }
            }
        }
    }
    if (adding) {
        var query by remember { mutableStateOf("") }
        val results = rememberSearch(repository, query).filter { found -> chat.members.none { it.id == found.id } }
        Sheet({ adding = false }) {
            Field(query, { query = it }, "Nombre o @usuario", leading = Icons.Rounded.Search)
            results.take(6).forEach { user ->
                Entry(user.name, detail = "@${user.username}", leading = { Avatar(user.name, user.color, user.avatar, 44.dp) }) {
                    adding = false
                    scope.attempt(repository) { repository.addMember(chat.id, user.id) }
                }
            }
        }
    }
    if (renaming) {
        var title by remember { mutableStateOf(chat.title) }
        var about by remember { mutableStateOf(chat.about) }
        Sheet({ renaming = false }) {
            Field(title, { title = it.take(60) }, "Nombre del grupo")
            Spacer(Modifier.height(8.dp))
            Field(about, { about = it.take(200) }, "Descripción")
            Spacer(Modifier.height(12.dp))
            PillButton("Guardar", Modifier.fillMaxWidth(), enabled = title.isNotBlank()) {
                renaming = false
                scope.attempt(repository) { repository.updateGroup(chat.id, JSONObject().put("title", title.trim()).put("about", about.trim())) }
            }
        }
    }
}

@Composable
fun NewGroupScreen(repository: Repository, navigator: Navigator) {
    val conversations by repository.conversations.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val chosen = remember { mutableStateMapOf<String, User>() }
    val results = rememberSearch(repository, query)
    val contacts = conversations.filter { !it.chat.isGroup }.mapNotNull { it.chat.peer(repository.me) }
    val people = (chosen.values + if (query.trim().length < 2) contacts else results).distinctBy { it.id }

    Page(4, navigator) {
        Header("Nuevo grupo")
        Field(title, { title = it.take(60) }, "Nombre del grupo")
        Spacer(Modifier.height(8.dp))
        Field(about, { about = it.take(200) }, "Descripción (opcional)")
        Spacer(Modifier.height(8.dp))
        Field(query, { query = it }, "Buscar personas", leading = Icons.Rounded.Search)
        Spacer(Modifier.height(12.dp))
        PillButton("Crear grupo (${chosen.size})", Modifier.fillMaxWidth(), enabled = !busy && title.isNotBlank() && chosen.isNotEmpty()) {
            busy = true
            scope.attempt(repository) { navigator.openChat(repository.createGroup(title.trim(), about.trim(), chosen.keys.toList())) }
                .invokeOnCompletion { busy = false }
        }
        Spacer(Modifier.height(12.dp))
        if (people.isNotEmpty()) {
            Group {
                people.forEach { user ->
                    val picked = user.id in chosen
                    Entry(
                        user.name,
                        detail = "@${user.username}",
                        leading = { Avatar(user.name, user.color, user.avatar, 44.dp) },
                        trailing = { AppSwitch(picked) { if (it) chosen[user.id] = user else chosen.remove(user.id) } },
                    )
                }
            }
        }
    }
}
