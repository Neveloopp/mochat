package com.neveloopp.mochat

import android.content.Context
import android.content.SharedPreferences

object Privacy {
    private lateinit var prefs: SharedPreferences
    fun init(context: Context) { prefs = context.getSharedPreferences("privacy", Context.MODE_PRIVATE) }
    fun get(key: String) = prefs.getBoolean(key, false)
    fun set(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
}
