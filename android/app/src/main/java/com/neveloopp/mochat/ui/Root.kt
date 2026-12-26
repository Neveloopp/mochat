package com.neveloopp.mochat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.screens.*
import com.neveloopp.mochat.ui.theme.Ink
import com.neveloopp.mochat.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun CoroutineScope.attempt(repository: Repository, block: suspend () -> Unit) = launch {
    try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        repository.notices.emit(error.message ?: "Algo salió mal")
    }
}

class Navigator(val stack: MutableList<String>) {
    fun go(route: String) {
        if (stack.last() != route) stack.add(route)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun openChat(id: String) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack.add("chat/$id")
    }

    fun home() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}

@Composable
fun Root(repository: Repository) {
    val session by repository.session.collectAsStateWithLifecycle()
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { repository.notices.collect { toast = it } }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3200)
            toast = null
        }
    }

    Box(Modifier.fillMaxSize().background(Ink.Black)) {
        AnimatedContent(
            targetState = session.me != null,
            transitionSpec = { (fadeIn(Motion.NavFade) + scaleIn(Motion.NavFade, initialScale = 0.96f)) togetherWith fadeOut(Motion.NavFade) },
            label = "gate",
        ) { signedIn ->
            if (signedIn) Signed(repository) else AuthScreen(repository)
        }
        var shown by remember { mutableStateOf("") }
        toast?.let { shown = it }
        AnimatedVisibility(
            visible = toast != null,
            enter = slideInVertically(Motion.NavSlide) { -it * 2 } + fadeIn(),
            exit = slideOutVertically(Motion.NavSlide) { -it * 2 } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
        ) {
            Box(Modifier.clip(CircleShape).background(Ink.Cluster).padding(horizontal = 20.dp, vertical = 13.dp)) {
                Text(shown, style = MaterialTheme.typography.labelLarge, color = Ink.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Signed(repository: Repository) {
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(save = { it.toList() }, restore = { it.toMutableStateList() }),
    ) { mutableStateListOf("home") }
    val navigator = remember(stack) { Navigator(stack) }
    val holder = rememberSaveableStateHolder()
    var depth by remember { mutableIntStateOf(stack.size) }
    val forward = stack.size >= depth
    SideEffect { depth = stack.size }
    BackHandler(stack.size > 1) { navigator.back() }

    AnimatedContent(
        targetState = stack.last(),
        transitionSpec = {
            val direction = if (forward) 1 else -1
            (slideInHorizontally(Motion.NavSlide) { it * direction / if (forward) 1 else 3 } + fadeIn(Motion.NavFade)) togetherWith
                (slideOutHorizontally(Motion.NavSlide) { -it * direction / if (forward) 3 else 1 } + fadeOut(Motion.NavFade))
        },
        label = "nav",
    ) { route ->
        holder.SaveableStateProvider(route) {
            Box(Modifier.fillMaxSize().background(Ink.Black)) {
                val id = route.substringAfter('/', "")
                when (route.substringBefore('/')) {
                    "chat" -> ChatScreen(repository, navigator, id)
                    "info" -> InfoScreen(repository, navigator, id)
                    "group" -> NewGroupScreen(repository, navigator)
                    "profile" -> ProfileScreen(repository, navigator)
                    "appearance", "privacy", "notifications", "advanced" -> com.neveloopp.mochat.ui.screens.SettingsPage(repository, navigator, route.substringBefore('/'))
                    else -> HomeScreen(repository, navigator)
                }
            }
        }
    }
}
