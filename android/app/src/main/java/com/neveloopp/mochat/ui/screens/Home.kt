package com.neveloopp.mochat.ui.screens

import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import com.neveloopp.mochat.ui.kit.themeShader
import com.neveloopp.mochat.ui.kit.SkeletonRows
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.*
import com.neveloopp.mochat.ui.Navigator
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import com.neveloopp.mochat.ui.theme.Motion
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(repository: Repository, navigator: Navigator) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val conversations by repository.conversations.collectAsStateWithLifecycle()
    val backdrop = rememberBackdrop()
    val icons = listOf(Icons.Rounded.ChatBubble, Icons.Rounded.Group, Icons.Rounded.Search, Icons.Rounded.Settings)
    val waiting = conversations.firstOrNull { it.unread > 0 && !it.muted }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Ink.Black).themeShader("home").backdropSource(backdrop)) {
            val pager = androidx.compose.foundation.pager.rememberPagerState(tab) { 4 }
            LaunchedEffect(tab) { if (pager.targetPage != tab) pager.animateScrollToPage(tab) }
            LaunchedEffect(pager) { androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { tab = it } }
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> ChatsTab(repository, navigator, conversations, groupsOnly = false)
                    1 -> ChatsTab(repository, navigator, conversations.filter { it.chat.isGroup }, groupsOnly = true)
                    2 -> PeopleTab(repository, navigator)
                    else -> SettingsTab(repository, navigator)
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var shown by remember { mutableStateOf<Conversation?>(null) }
            waiting?.let { shown = it }
            AnimatedVisibility(
                waiting != null && tab < 2,
                enter = slideInVertically(Motion.NavSlide) { it } + fadeIn(),
                exit = slideOutVertically(Motion.NavSlide) { it } + fadeOut(),
            ) {
                shown?.let { }
            }
            if (tab == 0) CircleButton(Icons.Rounded.Add, "Nuevo mensaje", Modifier.align(Alignment.End), filled = true, size = 58.dp) { tab = 2 }
            NavBar(icons, tab, backdrop, { tab = it })
        }
    }
}

@Composable
private fun ResumeCard(me: String, item: Conversation, backdrop: Backdrop, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).press3D(maxTilt = 4f).clip(RoundedCornerShape(22.dp)).glass(backdrop)
            .tap(onClick = onOpen).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(item.chat.name(me), item.chat.tint(me), item.chat.picture(me), 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.chat.name(me), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(item.last?.preview().orEmpty(), style = MaterialTheme.typography.bodySmall, color = Ink.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Badge(item.unread)
    }
}

@Composable
private fun Badge(count: Int) {
    Box(Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).clip(CircleShape).background(Ink.Amber).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(if (count > 99) "99+" else "$count", color = Ink.Black, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun Header(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun ChatsTab(repository: Repository, navigator: Navigator, conversations: List<Conversation>, groupsOnly: Boolean) {
    val synced by repository.synced.collectAsStateWithLifecycle()
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(8000); waited = true }
    val session by repository.session.collectAsStateWithLifecycle()
    val typing by repository.typing.collectAsStateWithLifecycle()
    val me = session.me ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val visible = conversations.filter {
        it.chat.name(me.id).contains(query.trim(), ignoreCase = true) && (filter != 1 || it.unread > 0) && (filter != 2 || it.pinned)
    }
    val pinned = conversations.filter { it.pinned }

    Box(Modifier.fillMaxSize()) {
        Glow(
            Ink.tint(conversations.getOrNull(0)?.chat?.tint(me.id) ?: me.color),
            Ink.tint(conversations.getOrNull(1)?.chat?.tint(me.id) ?: (me.color + 3)),
        )
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp)) {
            item {
                var menu by remember { mutableStateOf(false) }
                Header(if (groupsOnly) "Grupos" else "Mochat") {
                    CircleButton(Icons.Rounded.MoreVert, "Más opciones") { menu = true }
                }
                if (menu) com.neveloopp.mochat.ui.kit.Sheet({ menu = false }) {
                    com.neveloopp.mochat.ui.kit.Group {
                        listOf("Todos los chats", "No leídos", "Fijados").forEachIndexed { i, label ->
                            com.neveloopp.mochat.ui.kit.Entry(if (filter == i) "✓ $label" else label) { filter = i; menu = false }
                        }
                        com.neveloopp.mochat.ui.kit.Entry("Nuevo grupo", icon = Icons.Rounded.Add) { menu = false; navigator.go("group") }
                        com.neveloopp.mochat.ui.kit.Entry("Mi perfil") { menu = false; navigator.go("profile") }
                    }
                }
                Field(query, { query = it }, "Buscar chats", leading = Icons.Rounded.Search)
                Spacer(Modifier.height(8.dp))
            }
            if (!groupsOnly && query.isEmpty()) item { StoriesRow(repository) }
            if (!groupsOnly && pinned.isNotEmpty() && query.isEmpty() && filter == 0) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        items(pinned, key = { it.chat.id }) { item ->
                            Column(
                                Modifier.width(112.dp).press3D(maxTilt = 10f).clip(RoundedCornerShape(24.dp)).background(Ink.Field)
                                    .tap { navigator.go("chat/${item.chat.id}") }.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Avatar(item.chat.name(me.id), item.chat.tint(me.id), item.chat.picture(me.id), 60.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(item.chat.name(me.id), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            itemsIndexed(visible, key = { _, item -> item.chat.id }) { index, item ->
                SwipeRow(
                    onRight = { repository.toggleFlag("pinned", item.chat.id) },
                    onLeft = { repository.toggleFlag("muted", item.chat.id) },
                    modifier = Modifier.animateItem().reveal(index),
                ) {
                    ChatRow(me.id, item, typing[item.chat.id]) { navigator.go("chat/${item.chat.id}") }
                }
            }
            if (!synced && !waited && repository.conversations.value.isEmpty()) {
                item { SkeletonRows() }
            } else if (visible.isEmpty()) {
                item {
                    Text(
                        if (conversations.isEmpty()) "Aún no hay conversaciones.\nBusca a alguien por su usuario para empezar." else "Nada por aquí.",
                        color = Ink.Soft,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 40.dp, horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeRow(onRight: () -> Unit, onLeft: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        androidx.compose.runtime.CompositionLocalProvider(LocalRowMenu provides { menu = true }) { content() }
    }
    if (menu) com.neveloopp.mochat.ui.kit.Sheet({ menu = false }) {
        com.neveloopp.mochat.ui.kit.Group {
            com.neveloopp.mochat.ui.kit.Entry("Fijar o quitar de fijados", icon = Icons.Rounded.PushPin) { onRight(); menu = false }
            com.neveloopp.mochat.ui.kit.Entry("Silenciar o activar sonido", icon = Icons.Rounded.NotificationsOff) { onLeft(); menu = false }
        }
    }
}

private val LocalRowMenu = androidx.compose.runtime.compositionLocalOf<() -> Unit> { {} }

@Composable
private fun ChatRow(me: String, item: Conversation, typing: String?, onOpen: () -> Unit) {
    val chat = item.chat
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).tap(onLongClick = LocalRowMenu.current, onClick = onOpen).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(chat.name(me), chat.tint(me), chat.picture(me), 56.dp, online = !chat.isGroup && chat.peer(me)?.online == true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(chat.name(me), color = Ink.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (chat.peer(me)?.isBot == true && !chat.isGroup) Icon(Icons.Rounded.SmartToy, "Bot", tint = Ink.Amber, modifier = Modifier.padding(start = 4.dp).size(15.dp))
                    if (item.muted) Icon(Icons.Rounded.NotificationsOff, "Silenciado", tint = Ink.Soft, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                }
                item.last?.let { Text(stamp(it.createdAt), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = Ink.Soft) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val preview = item.last?.let { (if (it.senderId == me) "Tú: " else "") + it.preview() } ?: "Toca para escribir"
                Text(
                    if (typing != null) "escribiendo…" else preview,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (typing != null) Ink.Online else Ink.Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.unread > 0) Box(Modifier.padding(start = 8.dp)) { Badge(item.unread) }
                else if (item.pinned) Icon(Icons.Rounded.PushPin, "Fijado", tint = Ink.Soft, modifier = Modifier.padding(start = 8.dp).size(15.dp))
            }
        }
    }
}

@Composable
fun rememberSearch(repository: Repository, query: String): List<User> {
    var results by remember { mutableStateOf<List<User>>(emptyList()) }
    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            results = emptyList()
        } else {
            delay(300)
            results = try {
                repository.search(query.trim())
            } catch (error: java.io.IOException) {
                repository.notices.emit(error.message ?: "Sin conexión")
                emptyList()
            }
        }
    }
    return results
}

@Composable
private fun PeopleTab(repository: Repository, navigator: Navigator) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = rememberSearch(repository, query)
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)) {
        item {
            Header("Buscar")
            Field(query, { query = it }, "Nombre o @usuario", leading = Icons.Rounded.Search)
            Spacer(Modifier.height(14.dp))
            Group {
                Entry("Nuevo grupo", icon = Icons.Rounded.Group, detail = "Con cifrado de extremo a extremo") { navigator.go("group") }
            }
            Spacer(Modifier.height(10.dp))
        }
        itemsIndexed(results, key = { _, user -> user.id }) { index, user ->
            Entry(
                user.name,
                Modifier.reveal(index),
                detail = "@${user.username}",
                leading = { Avatar(user.name, user.color, user.avatar, 48.dp, online = user.online) },
            ) {
                scope.attempt(repository) { navigator.openChat(repository.startDirect(user.id)) }
            }
        }
    }
}

@Composable
private fun SettingsTab(repository: Repository, navigator: Navigator) {
    val session by repository.session.collectAsStateWithLifecycle()
    val me = session.me ?: return
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)) {
        item {
            Header("Ajustes")
            Row(
                Modifier.fillMaxWidth().press3D().clip(RoundedCornerShape(28.dp)).background(Ink.Field).tap { navigator.go("profile") }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(me.name, me.color, me.avatar, 70.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(me.name, style = MaterialTheme.typography.titleLarge)
                    Text("@${me.username}", color = Ink.Soft, style = MaterialTheme.typography.bodyMedium)
                    Text(me.about.ifEmpty { "Añade algo sobre ti" }, color = Ink.Soft, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            Group(title = "Cuenta") {
                Entry("Editar perfil", icon = Icons.Rounded.Person) { navigator.go("profile") }
                Entry("Cambiar contraseña", icon = Icons.Rounded.Key) { sheet = "password" }
                Entry("Cerrar sesión", icon = Icons.AutoMirrored.Rounded.Logout) { scope.attempt(repository) { repository.logout() } }
            }
            Group(title = "Preferencias") {
                Entry("Apariencia", icon = Icons.Rounded.Palette, detail = "Temas y shaders") { navigator.go("appearance") }
                Entry("Privacidad y seguridad", icon = Icons.Rounded.Shield) { navigator.go("privacy") }
                Entry("Notificaciones", icon = Icons.Rounded.Notifications) { navigator.go("notifications") }
                Entry("Avanzado", icon = Icons.Rounded.Dns, detail = "Servidor e informes") { navigator.go("advanced") }
            }
            Spacer(Modifier.height(14.dp))
            Group { Entry("Eliminar cuenta", icon = Icons.Rounded.Delete, danger = true) { sheet = "delete" } }
        }
    }

    var first by remember(sheet) { mutableStateOf("") }
    var second by remember(sheet) { mutableStateOf("") }
    if (sheet == "password") {
        Sheet({ sheet = null }) {
            Text("Cambiar contraseña", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            Field(first, { first = it }, "Contraseña actual", secret = true)
            Spacer(Modifier.height(8.dp))
            Field(second, { second = it }, "Nueva (mínimo 8)", secret = true)
            Spacer(Modifier.height(14.dp))
            PillButton("Guardar", Modifier.fillMaxWidth(), enabled = second.length >= 8) {
                scope.attempt(repository) {
                    repository.changePassword(first, second)
                    sheet = null
                    repository.notices.emit("Contraseña actualizada")
                }
            }
        }
    }
    if (sheet == "delete") {
        Sheet({ sheet = null }) {
            Text("Eliminar cuenta", style = MaterialTheme.typography.headlineSmall)
            Text("Se borran tu perfil y los datos de este teléfono. No se puede deshacer.", color = Ink.Soft)
            Spacer(Modifier.height(14.dp))
            Field(first, { first = it }, "Tu contraseña", secret = true)
            Spacer(Modifier.height(14.dp))
            PillButton("Eliminar para siempre", Modifier.fillMaxWidth(), danger = true, enabled = first.isNotEmpty()) {
                scope.attempt(repository) { repository.deleteAccount(first) }
            }
        }
    }
}
