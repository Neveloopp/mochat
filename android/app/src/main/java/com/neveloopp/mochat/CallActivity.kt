package com.neveloopp.mochat

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.ui.kit.CircleButton
import com.neveloopp.mochat.ui.theme.Ink
import com.neveloopp.mochat.ui.theme.MochatTheme
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

class CallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val chat = intent.getStringExtra("chat")
        if (chat == null && Calls.call.value == null) return finish()
        setContent { MochatTheme { CallScreen(chat) } }
    }

    @Composable
    private fun CallScreen(chat: String?) {
        val call by Calls.call.collectAsStateWithLifecycle()
        val remote by Calls.remote.collectAsStateWithLifecycle()
        val local by Calls.local.collectAsStateWithLifecycle()
        var muted by remember { mutableStateOf(false) }
        var camera by remember { mutableStateOf(true) }
        var speaker by remember { mutableStateOf(intent.getBooleanExtra("video", false)) }
        var started by remember { mutableStateOf(false) }
        var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
        val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.RECORD_AUDIO] == true) pending?.invoke() else { Calls.hangup(); finish() }
        }
        fun withPermissions(video: Boolean, action: () -> Unit) {
            pending = action
            permissions.launch(if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        LaunchedEffect(Unit) {
            if (chat != null && Calls.call.value == null) {
                val video = intent.getBooleanExtra("video", false)
                withPermissions(video) { Calls.start(chat, intent.getStringExtra("peer")!!, intent.getStringExtra("name").orEmpty(), video) }
            }
        }
        LaunchedEffect(call) { if (call != null) started = true else if (started) finish() }
        Box(Modifier.fillMaxSize().background(Ink.Black)) {
            remote?.let { Video(it, false, Modifier.fillMaxSize()) }
            local?.let { if (camera) Video(it, true, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(110.dp, 165.dp)) }
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(call?.name ?: intent.getStringExtra("name").orEmpty(), color = Ink.White, style = MaterialTheme.typography.headlineMedium)
                Text(mapOf("calling" to "Llamando…", "ringing" to "Llamada entrante", "connecting" to "Conectando…", "connected" to "En llamada · cifrada")[call?.status].orEmpty(), color = Ink.Soft)
            }
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val current = call
                if (current?.status == "ringing") {
                    CircleButton(Icons.Rounded.CallEnd, "Rechazar", size = 68.dp) { Calls.hangup() }
                    CircleButton(Icons.Rounded.Call, "Contestar", filled = true, size = 68.dp) { withPermissions(current.video) { Calls.accept() } }
                } else {
                    CircleButton(Icons.Rounded.MicOff, "Silenciar", filled = muted, size = 56.dp) { muted = !muted; Calls.mute(muted) }
                    CircleButton(Icons.Rounded.VolumeUp, "Altavoz", filled = speaker, size = 56.dp) { speaker = !speaker; Calls.speaker(speaker) }
                    if (current?.video == true) {
                        CircleButton(Icons.Rounded.VideocamOff, "Cámara", filled = !camera, size = 56.dp) { camera = !camera; Calls.camera(camera) }
                        CircleButton(Icons.Rounded.Cameraswitch, "Girar", size = 56.dp) { Calls.flip() }
                    }
                    CircleButton(Icons.Rounded.CallEnd, "Colgar", filled = true, size = 68.dp) { Calls.hangup(); finish() }
                }
            }
        }
    }

    @Composable
    private fun Video(track: VideoTrack, mirror: Boolean, modifier: Modifier) {
        key(track) {
            var view by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
            AndroidView({ context ->
                SurfaceViewRenderer(context).apply {
                    init(Calls.egl.eglBaseContext, null)
                    setMirror(mirror)
                    if (mirror) setZOrderMediaOverlay(true)
                    track.addSink(this)
                    view = this
                }
            }, modifier)
            DisposableEffect(Unit) { onDispose { view?.let { runCatching { track.removeSink(it) }; it.release() } } }
        }
    }
}
