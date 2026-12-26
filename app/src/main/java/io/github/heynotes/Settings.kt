package io.github.heynotes

import android.content.Context

/** The key stays in app-private storage. It is never part of the source code. */
object Settings {
    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun geminiKey(context: Context): String = prefs(context).getString("gemini_key", "").orEmpty()
    fun saveGeminiKey(context: Context, key: String) = prefs(context).edit().putString("gemini_key", key).apply()
}
