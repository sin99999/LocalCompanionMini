package com.localcompanion.mini.chat

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

/** チャット本文の文字サイズを端末内に覚える。 */
object ChatFontPref {
    private const val KEY = "chat_font_sp"
    private val loaded = AtomicBoolean(false)
    private val _sp = MutableStateFlow(ChatFontScale.DEFAULT_SP)
    val sp: StateFlow<Int> = _sp

    fun ensureLoaded(context: Context) {
        if (!loaded.compareAndSet(false, true)) return
        _sp.value = ChatFontScale.clamp(
            prefs(context).getInt(KEY, ChatFontScale.DEFAULT_SP),
        )
    }

    fun setSp(context: Context, sp: Int) {
        val next = ChatFontScale.clamp(sp)
        loaded.set(true)
        _sp.value = next
        prefs(context).edit().putInt(KEY, next).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE)
}
