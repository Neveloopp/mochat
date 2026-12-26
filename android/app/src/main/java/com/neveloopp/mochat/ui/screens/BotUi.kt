package com.neveloopp.mochat.ui.screens

import java.net.URL
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.neveloopp.mochat.data.Stickers
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import android.net.Uri
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.data.Message
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.Ink
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray?.list() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

@Composable
fun BotUi(repository: Repository, message: Message) {
    val ui = message.content.optJSONObject("ui") ?: return
    if (message.senderId == repository.me) return
    val links = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var page by remember(message.id) { mutableIntStateOf(0) }
    var answer by remember(message.id) { mutableStateOf<Int?>(null) }
    fun press(data: String) = repository.press(message.chatId, message.senderId, message.id, data)

    @Composable
    fun Buttons(rows: JSONArray?) {
        if (rows == null) return
        for (r in 0 until rows.length()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.optJSONArray(r).list().forEach { button ->
                PillButton(button.optString("text"), Modifier.weight(1f), primary = false) {
                    when {
                        button.has("url") -> links.openUri(button.getString("url"))
                        button.has("copy") -> clipboard.setText(AnnotatedString(button.getString("copy")))
                        button.has("page") -> page = button.optInt("page")
                        else -> press(button.optString("data"))
                    }
                }
            }
        }
    }

    Column(Modifier.widthIn(max = 300.dp).padding(top = 4.dp).reveal(0), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val current = ui.optJSONArray("pages").list().getOrNull(page)
        current?.optString("text")?.takeIf { it.isNotBlank() }?.let {
            Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.Field).padding(12.dp), color = Ink.White)
        }
        Buttons(current?.optJSONArray("buttons") ?: ui.optJSONArray("buttons"))
        ui.optJSONObject("list")?.let { list ->
            Group(title = list.optString("title")) {
                list.optJSONArray("items").list().forEach { item ->
                    Entry(item.optString("title"), detail = item.optString("subtitle")) { press(item.optString("data")) }
                }
            }
        }
        ui.optJSONArray("carousel")?.let { cards ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.list().forEach { card ->
                    Column(Modifier.width(220.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Field).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(card.optString("title"), color = Ink.White, style = MaterialTheme.typography.titleSmall)
                        Text(card.optString("text"), color = Ink.Soft, style = MaterialTheme.typography.bodySmall)
                        Buttons(card.optJSONArray("buttons"))
                    }
                }
            }
        }
        ui.optString("image").takeIf { it.startsWith("https://") }?.let { Remote(it, Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(18.dp))) }
        ui.optJSONObject("progress")?.let {
            Text(it.optString("label"), color = Ink.White, style = MaterialTheme.typography.bodySmall)
            val value = it.optDouble("value", 0.0).toFloat().coerceIn(0f, 1f)
            androidx.compose.material3.LinearProgressIndicator({ value }, Modifier.fillMaxWidth(), color = Ink.Primary, trackColor = Ink.Field)
        }
        ui.optJSONObject("checklist")?.let { check ->
            val items = check.optJSONArray("items") ?: JSONArray()
            val chosen = remember(message.id) { mutableStateListOf<Int>() }
            Group(title = check.optString("title")) {
                for (i in 0 until items.length()) Entry(items.optString(i), trailing = { Text(if (i in chosen) "☑" else "☐", color = Ink.Primary) }) {
                    if (!chosen.remove(i)) chosen.add(i)
                }
            }
            PillButton("Enviar selección", Modifier.fillMaxWidth()) { press(check.optString("data", "check") + ":" + chosen.sorted().joinToString(",")) }
        }
        ui.optJSONObject("input")?.let { input ->
            var typed by remember(message.id) { mutableStateOf("") }
            Field(typed, { typed = it.take(120) }, input.optString("placeholder"))
            PillButton("Enviar", Modifier.fillMaxWidth(), enabled = typed.isNotBlank()) {
                press(input.optString("data", "input") + ":" + typed.trim())
                typed = ""
            }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        val scope = rememberCoroutineScope()
        fun save(pack: String, urls: List<String>) {
            scope.launch {
                val done = withContext(Dispatchers.IO) {
                    runCatching {
                        Stickers.create(context, pack)
                        val name = pack.filter { it.isLetterOrDigit() || it == ' ' }.trim().take(24).ifEmpty { Stickers.LOOSE }
                        urls.filter { it.startsWith("https://") }.take(30).forEach { url ->
                            val file = File.createTempFile("bot", null, context.cacheDir)
                            URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                            Stickers.add(context, name, Uri.fromFile(file))
                            file.delete()
                        }
                    }.isSuccess
                }
                android.widget.Toast.makeText(context, if (done) "Stickers guardados" else "No se pudieron guardar", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        ui.optJSONObject("sticker")?.optString("url")?.let { url ->
            Remote(url, Modifier.size(150.dp))
            PillButton("Guardar sticker", primary = false) { save(Stickers.LOOSE, listOf(url)) }
        }
        ui.optJSONObject("stickerPack")?.let { pack ->
            val array = pack.optJSONArray("stickers") ?: JSONArray()
            val urls = (0 until array.length()).map { array.optString(it) }
            PillButton("Añadir pack «${pack.optString("name")}» (${urls.size})", Modifier.fillMaxWidth()) { save(pack.optString("name"), urls) }
        }
        ui.optJSONObject("quiz")?.let { quiz ->
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.Field).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(quiz.optString("question"), color = Ink.White, style = MaterialTheme.typography.titleSmall)
                val options = quiz.optJSONArray("options") ?: JSONArray()
                for (i in 0 until options.length()) {
                    val mark = if (answer == null) "" else if (i == quiz.optInt("correct")) "✅ " else if (i == answer) "❌ " else ""
                    PillButton(mark + options.optString(i), Modifier.fillMaxWidth(), primary = false) {
                        if (answer == null) { answer = i; press("quiz:$i") }
                    }
                }
                if (answer != null) Text(quiz.optString("explanation"), color = Ink.Soft, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Remote(url: String, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            runCatching { if (url.startsWith("https://")) URL(url).openStream().use { BitmapFactory.decodeStream(it).asImageBitmap() } else null }.getOrNull()
        }
    }
    image?.let { Image(it, null, modifier, contentScale = ContentScale.Fit) } ?: Box(modifier.shimmer())
}
