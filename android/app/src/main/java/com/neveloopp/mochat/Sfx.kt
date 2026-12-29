package com.neveloopp.mochat

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

object Sfx {
    private var pool: SoundPool? = null
    private val ids = mutableMapOf<String, Int>()

    fun init(context: Context) {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val created = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attributes).build()
        mapOf("send" to R.raw.send, "receive" to R.raw.receive, "record" to R.raw.record, "react" to R.raw.react)
            .forEach { (name, resource) -> ids[name] = created.load(context, resource, 1) }
        pool = created
    }

    fun play(name: String) {
        if (Privacy.get("noSounds")) return
        ids[name]?.let { pool?.play(it, 0.7f, 0.7f, 1, 0, 1f) }
    }
}
