package com.neveloopp.mochat

import com.neveloopp.mochat.ui.theme.Ink
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import android.content.ContentValues
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Slider
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.*
import kotlinx.coroutines.*
import java.io.File

class ViewerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val file = File(intent.getStringExtra("path") ?: return finish())
        val mime = intent.getStringExtra("mime") ?: return finish()
        val video = mime.startsWith("video/")
        val once = intent.getBooleanExtra("once", false)
        if (once || Privacy.get("secure")) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val keep: (() -> Unit)? = if (Build.VERSION.SDK_INT >= 29 && !once) ({ save(file, mime, video) }) else null
        setContent { MochatTheme { Viewer(file, video, keep, ::finish) } }
    }

    override fun onDestroy() {
        if (intent.getBooleanExtra("once", false) && isFinishing) intent.getStringExtra("path")?.let { File(it).delete() }
        super.onDestroy()
    }

    private fun save(file: File, mime: String, video: Boolean) {
        val target = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "mochat_${System.currentTimeMillis()}")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/Mochat" else "Pictures/Mochat")
        }
        val ok = runCatching {
            val uri = contentResolver.insert(target, values)!!
            contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.isSuccess
        Toast.makeText(this, if (ok) "Guardado en la galería" else "No se pudo guardar", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Viewer(file: File, video: Boolean, onSave: (() -> Unit)?, onClose: () -> Unit) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, Motion.Snappy) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val gestures = rememberTransformableState { factor, pan, _ ->
        zoom = (zoom * factor).coerceIn(1f, 5f)
        shift = if (zoom == 1f) Offset.Zero else shift + pan
    }
    val repository = (LocalContext.current.applicationContext as MochatApp).repository
    val message = remember { repository.messages.value.firstOrNull { it.content.toString().contains(file.nameWithoutExtension) && !it.content.optBoolean("once") } }
    val sender = remember { repository.conversations.value.flatMap { it.chat.members }.firstOrNull { it.id == message?.senderId }?.name.orEmpty() }
    var reply by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Ink.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().background(Ink.Sheet).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BackButton(onClose)
            Column(Modifier.weight(1f)) {
                Text(if (message?.senderId == repository.me) "Tú" else sender, color = Ink.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                message?.let { Text(java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(it.createdAt)), color = Ink.Soft, style = MaterialTheme.typography.bodySmall) }
            }
            onSave?.let { CircleButton(Icons.Rounded.Download, "Guardar en galería", onClick = it) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), Alignment.Center) {
            val content = Modifier.fillMaxSize().transformable(gestures, enabled = !video).graphicsLayer {
                alpha = enter.value.coerceIn(0f, 1f)
                scaleX = (0.92f + 0.08f * enter.value) * zoom
                scaleY = scaleX
                translationX = shift.x
                translationY = shift.y
            }
            if (video) Player(file, Modifier.fillMaxSize()) else {
                val picture = remember { runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)).asImageBitmap() }.getOrNull() }
                picture?.let { Image(it, null, content, contentScale = ContentScale.Fit) }
            }
        }
        message?.let { source ->
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(reply, { reply = it }, "Responder", Modifier.weight(1f))
                if (reply.isBlank()) listOf("❤️", "🥺").forEach { emoji ->
                    Text(emoji, Modifier.tap { repository.toggleReaction(source, emoji); onClose() }.padding(6.dp), style = MaterialTheme.typography.titleLarge)
                } else CircleButton(Icons.AutoMirrored.Rounded.Send, "Enviar", filled = true) { repository.sendText(source.chatId, reply.trim(), source.id); onClose() }
            }
        }
    }
}

@Composable
private fun Player(file: File, modifier: Modifier) {
    var playing by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(view) {
        while (true) {
            view?.let { if (it.duration > 0) progress = it.currentPosition / it.duration.toFloat() }
            delay(200)
        }
    }
    Box(modifier.tap { playing = !playing }, Alignment.Center) {
        AndroidView(
            { context -> VideoView(context).apply { setVideoPath(file.path); setOnPreparedListener { ready = true }; setOnCompletionListener { playing = false }; view = this } },
            update = { if (playing) it.start() else it.pause() },
        )
        if (!ready) androidx.compose.material3.Text("Cargando vídeo…", color = Ink.White)
        AnimatedVisibility(!playing, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            CircleButton(Icons.Rounded.PlayArrow, "Reproducir", filled = true, size = 64.dp) { playing = true }
        }
        Slider(progress, { value -> progress = value; view?.let { it.seekTo((value * it.duration).toInt()) } }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
}
