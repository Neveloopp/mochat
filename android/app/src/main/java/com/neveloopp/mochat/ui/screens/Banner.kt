package com.neveloopp.mochat.ui.screens

import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun Banner(repository: Repository, banner: String) {
    if (banner.isBlank()) return
    var drawable by remember(banner) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(banner) {
        drawable = runCatching {
            withContext(Dispatchers.IO) { ImageDecoder.decodeDrawable(ImageDecoder.createSource(repository.attachments.fetch(JSONObject(banner)))) }
        }.getOrNull()
    }
    val shape = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(24.dp))
    val ready = drawable
    if (ready == null) Box(shape.shimmer())
    else AndroidView({ ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } }, shape, update = {
        it.setImageDrawable(ready)
        (ready as? Animatable)?.start()
    })
}

@Composable
fun Cover(repository: Repository, banner: String, portrait: @Composable () -> Unit) {
    if (banner.isBlank()) return portrait()
    Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Banner(repository, banner)
        Box(Modifier.padding(top = 74.dp)) { portrait() }
    }
}

@Composable
fun BannerEditor(repository: Repository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by repository.session.collectAsStateWithLifecycle()
    val current = JSONObject(session.me?.extra ?: "{}").optString("banner")
    var busy by remember { mutableStateOf(false) }
    fun save(value: String) = JSONObject().put("extra", JSONObject().put("banner", value))
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.attempt(repository) {
            busy = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    val raw = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    if (context.contentResolver.getType(uri) == "image/gif" || context.contentResolver.getType(uri) == "image/webp") raw
                    else repository.attachments.picture(uri, 1280, 85).first
                }
                if (bytes.size > 8 * 1024 * 1024) Toast.makeText(context, "El banner no puede pasar de 8 MB", Toast.LENGTH_LONG).show()
                else repository.updateProfile(save(repository.attachments.upload(bytes).toString()))
            } finally { busy = false }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton(if (busy) "Subiendo…" else "Elegir banner (foto o GIF)", Modifier.weight(1f), primary = false, enabled = !busy) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (current.isNotBlank()) PillButton("Quitar", primary = false, danger = true) { scope.attempt(repository) { repository.updateProfile(save("")) } }
    }
}
