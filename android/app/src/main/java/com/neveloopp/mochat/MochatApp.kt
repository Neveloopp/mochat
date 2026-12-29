package com.neveloopp.mochat

import android.app.Application
import android.content.Intent
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.neveloopp.mochat.data.Repository

class MochatApp : Application() {
    lateinit var repository: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        Privacy.init(this)
        Sfx.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { java.io.File(filesDir, "crash.txt").writeText(error.stackTraceToString().take(8000)) }
            previous?.uncaughtException(thread, error)
        }
        report()
        com.neveloopp.mochat.ui.theme.Ink.load(this)
        repository = Repository(this)
        Calls.init(this, repository)
        repository.alert = { chat, title, text -> notifyMessage(this, chat, title, text) }
        MainScope().launch {
            repository.session.map { it.me != null }.distinctUntilChanged().collect { logged ->
                val link = Intent(this@MochatApp, LinkService::class.java)
                runCatching { if (logged) startForegroundService(link) else stopService(link) }
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = repository.setForeground(true)
            override fun onStop(owner: LifecycleOwner) = repository.setForeground(false)
        })
    }

    private fun report() = runCatching {
        var broke = false
        val exits = if (android.os.Build.VERSION.SDK_INT >= 30) getSystemService(android.app.ActivityManager::class.java)
            .getHistoricalProcessExitReasons(packageName, 0, 3).joinToString("\n") { exit ->
                if (exit.reason in 4..6) broke = true
                val trace = if (exit.reason == 5 && android.os.Build.VERSION.SDK_INT >= 31) runCatching {
                    exit.traceInputStream?.readBytes()?.decodeToString()?.filter { it.code in 32..126 }?.take(5000)
                }.getOrNull().orEmpty() else ""
                "${exit.timestamp} motivo=${exit.reason} ${exit.description} $trace"
            } else ""
        val stack = java.io.File(filesDir, "crash.txt").takeIf { it.exists() }?.readText().orEmpty()
        if (broke || stack.isNotEmpty()) {
            val text = "Android ${android.os.Build.VERSION.SDK_INT} ${android.os.Build.MODEL}\n$exits\n$stack"
            val sender = Thread {
                runCatching {
                    val connection = java.net.URL(BuildConfig.SERVER_URL + "/api/crash").openConnection() as java.net.HttpURLConnection
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.connectTimeout = 2000
                    connection.readTimeout = 2000
                    connection.outputStream.use { it.write(text.take(18000).toByteArray()) }
                    connection.responseCode
                }
            }
            sender.start()
            sender.join(2500)
        }
    }
}
