package com.localcompanion.mini.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Android standard TTS as an extra. Never blocks or fails the chat path. */
object SpeechReader {
    private const val KEY = "tts_enabled"

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ready = false

    @Volatile
    private var jaOk = false

    /** Text that arrived before async init finished; spoken from the init callback. */
    @Volatile
    private var pending: String? = null

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, on).apply()
        if (on) {
            ensure(context)
        } else {
            shutdown()
        }
    }

    @Synchronized
    fun ensure(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                val r = tts?.setLanguage(Locale.JAPANESE)
                jaOk = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            }
            val p = pending
            pending = null
            if (ready && jaOk && p != null) {
                speakNow(p)
            }
        }
    }

    /** Speaks when enabled; queues once while the engine is still initializing. */
    fun speak(context: Context, text: String) {
        if (text.isBlank() || !isEnabled(context)) return
        ensure(context)
        if (!ready) {
            pending = text
            return
        }
        if (!jaOk) return
        speakNow(text)
    }

    private fun speakNow(text: String) {
        try {
            tts?.speak(text.take(600), TextToSpeech.QUEUE_FLUSH, null, "mini-reply")
        } catch (_: Exception) {
        }
    }

    fun stop() {
        pending = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun shutdown() {
        pending = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
        jaOk = false
    }
}
