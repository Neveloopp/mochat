package com.neveloopp.mochat.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.neveloopp.mochat.data.Chat
import com.neveloopp.mochat.data.Repository
import com.neveloopp.mochat.ui.attempt
import com.neveloopp.mochat.ui.kit.PillButton
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun GroupBanner(repository: Repository, chat: Chat) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.attempt(repository) {
            val bytes = withContext(Dispatchers.IO) {
                if (context.contentResolver.getType(uri) == "image/gif") context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                else repository.attachments.picture(uri, 1280, 85).first
            }
            require(bytes.size <= 8 * 1024 * 1024) { "El banner no puede pasar de 8 MB" }
            repository.updateGroup(chat.id, JSONObject().put("banner", repository.attachments.upload(bytes).toString()))
        }
    }
    PillButton("Cambiar banner del grupo", Modifier.fillMaxWidth(), primary = false) {
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}
