package com.neveloopp.mochat.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.Privacy
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.Navigator
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink

@Composable
fun SettingsPage(repository: Repository, navigator: Navigator, page: String) {
    val app = LocalContext.current
    val session by repository.session.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().background(Ink.Black).statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BackButton { navigator.back() }
            Text(mapOf("appearance" to "Apariencia", "privacy" to "Privacidad y seguridad", "notifications" to "Notificaciones", "advanced" to "Avanzado")[page].orEmpty(),
                color = Ink.White, style = MaterialTheme.typography.titleLarge)
        }
        if (page == "appearance") {
            Chips(listOf("Automático", "Oscuro", "Claro"), Ink.Mode, { Ink.chooseMode(it) })
            ThemePicker()
        }
        if (page == "privacy") Group {
            val window = (app as android.app.Activity).window
            Entry("Cifrado Signal", icon = Icons.Rounded.Shield, detail = "Activo en todos los chats y grupos")
            listOf("secure" to "Bloquear capturas de pantalla", "noReads" to "Ocultar que leí los mensajes", "noPreviews" to "No crear vistas previas de enlaces").forEach { (key, label) ->
                Toggle(label, key) { on ->
                    val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
                    if (key == "secure") { if (on) window.addFlags(flag) else window.clearFlags(flag) }
                }
            }
        }
        if (page == "notifications") Group {
            Toggle("Ocultar texto en notificaciones", "hidePreview") {}
            Toggle("Silenciar sonidos de la app", "noSounds") {}
            Entry("Ocultar el aviso «Mochat activo»", icon = Icons.Rounded.NotificationsOff) {
                app.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, "link"))
            }
        }
        if (page == "advanced") Group {
            Entry("Servidor", icon = Icons.Rounded.Dns, detail = session.server)
            Entry("Copiar informe del último fallo", icon = Icons.Rounded.BugReport) {
                val trace = java.io.File(app.filesDir, "crash.txt").takeIf { it.exists() }?.readText() ?: "Sin errores registrados"
                app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("fallo", trace))
                android.widget.Toast.makeText(app, "Informe copiado", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
private fun Toggle(label: String, key: String, changed: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(Privacy.get(key)) }
    Entry(label, trailing = { AppSwitch(on) { on = !on; Privacy.set(key, on); changed(on) } })
}
