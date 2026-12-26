package com.neveloopp.mochat.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink

@Composable
fun AuthScreen(repository: Repository) {
    val session by repository.session.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var server by rememberSaveable { mutableStateOf(session.server) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = !busy && server.isNotBlank() && username.length >= 3 && password.length >= 8 && (mode == 0 || name.isNotBlank())

    Box(Modifier.fillMaxSize()) {
        Glow(Ink.tint(0), Ink.tint(4))
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(56.dp))
            Text("Habla libre.\nSolo ustedes\nlo leen.", style = MaterialTheme.typography.displaySmall, modifier = Modifier.reveal(0))
            Spacer(Modifier.height(20.dp))
            Chips(listOf("Entrar", "Crear cuenta"), mode, { mode = it }, Modifier.reveal(1))
            AnimatedVisibility(mode == 1) { Field(name, { name = it.take(40) }, "Tu nombre") }
            Field(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) }, "Usuario", Modifier.reveal(2))
            Field(password, { password = it.take(128) }, "Contraseña (mínimo 8)", Modifier.reveal(3), secret = true)
            Field(server, { server = it }, "Servidor (https://…)", Modifier.reveal(4), keyboard = KeyboardType.Uri)
            PillButton(
                if (busy) "Preparando tus claves…" else if (mode == 0) "Entrar" else "Crear cuenta",
                Modifier.fillMaxWidth().reveal(5),
                enabled = ready,
            ) {
                busy = true
                scope.attempt(repository) {
                    repository.authenticate(server, username, password.trim(), name.trim().takeIf { mode == 1 })
                }.invokeOnCompletion { busy = false }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = Ink.Soft, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Cifrado de extremo a extremo con Signal Protocol", color = Ink.Soft, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
