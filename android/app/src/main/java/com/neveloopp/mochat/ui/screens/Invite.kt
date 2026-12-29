package com.neveloopp.mochat.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import org.json.JSONObject

@Composable
fun InviteSection(repository: Repository, chatId: String) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var requests by remember { mutableStateOf(emptyList<JSONObject>()) }
    LaunchedEffect(chatId, version) { requests = runCatching { repository.joinRequests(chatId) }.getOrDefault(emptyList()) }
    fun copy(revoke: Boolean) = scope.attempt(repository) {
        clipboard.setText(AnnotatedString(repository.inviteLink(chatId, revoke)))
        repository.notices.tryEmit("Enlace copiado")
    }
    Group(title = "Invitación") {
        Entry("Copiar enlace de invitación") { copy(false) }
        Entry("Crear enlace nuevo (anula el anterior)") { copy(true) }
    }
    if (requests.isNotEmpty()) Group(title = "Solicitudes de ingreso") {
        requests.forEach { person ->
            Entry(person.optString("name"), detail = "@" + person.optString("username"), trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Aceptar" to true, "No" to false).forEach { (label, accept) ->
                        PillButton(label, primary = accept) { scope.attempt(repository) { repository.answerRequest(chatId, person.getString("id"), accept); version++ } }
                    }
                }
            })
        }
    }
}
