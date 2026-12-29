package com.neveloopp.mochat

import com.neveloopp.mochat.ui.kit.themeShader
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.neveloopp.mochat.ui.Root
import com.neveloopp.mochat.ui.theme.MochatTheme

class MainActivity : ComponentActivity() {
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 4) com.neveloopp.mochat.ui.theme.Ink.use(0)
        return super.dispatchTouchEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Privacy.get("secure")) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val repository = (application as MochatApp).repository
        val links = object : UriHandler {
            override fun openUri(uri: String) {
                if (!uri.startsWith("http")) return
                val server = repository.session.value.server.trimEnd('/')
                if (uri.startsWith("$server/join/")) return repository.join(uri.substringAfter("/join/"))
                val tab = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                tab.putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
                runCatching { startActivity(tab) }
            }
        }
        setContent { MochatTheme { androidx.compose.runtime.LaunchedEffect(com.neveloopp.mochat.ui.theme.Ink.selected) { com.neveloopp.mochat.ui.theme.Ink.arm(); kotlinx.coroutines.delay(10000); com.neveloopp.mochat.ui.theme.Ink.disarm() }; CompositionLocalProvider(LocalUriHandler provides links) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.themeShader("screen")) { Root(repository) } } } }
    }
}
