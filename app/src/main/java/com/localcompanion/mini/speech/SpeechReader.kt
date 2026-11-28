package com.localcompanion.mini.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Android standard TTS as an extra. Never blocks or fails the chat path. */
object SpeechReader {
    private const val KEY = "tts_enabled"

    private val main = Handler(Looper.getMainLooper())
    private val epoch = AtomicInteger(0)
    private val pendingUtterances = AtomicInteger(0)
    private val pendingQueue = ArrayDeque<PendingLine>()
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ready = false

    @Volatile
    private var jaOk = false

    /** Text that arrived before async init finished; spoken from the init callback. */
    @Volatile
    private var pending: String? = null

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}

        override fun onDone(utteranceId: String?) {
            if (belongsToCurrent(utteranceId)) markUtteranceFinished()
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            if (belongsToCurrent(utteranceId)) markUtteranceFinished()
        }
    }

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
                tts?.setOnUtteranceProgressListener(progress)
                val r = tts?.setLanguage(Locale.JAPANESE)
                jaOk = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            }
            val ticket = epoch.get()
            val p = pending
            pending = null
            val queued = synchronized(pendingQueue) {
                pendingQueue.toList().also { pendingQueue.clear() }
            }
            if (!ready || !jaOk || ticket != epoch.get()) {
                if (pendingUtterances.get() == 0) _active.value = false
                return@TextToSpeech
            }
            if (p != null) speakNow(p)
            queued.filter { it.epoch == ticket }.forEach { speakAdded(it.text) }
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

    /** 先に渡した文のうしろへ続ける。生成中の読み上げ用。 */
    fun enqueue(context: Context, text: String) {
        val spoken = text.trim().take(600)
        if (spoken.isBlank() || !isEnabled(context)) return
        val ticket = epoch.get()
        val app = context.applicationContext
        main.post {
            if (ticket != epoch.get()) return@post
            ensure(app)
            if (!ready) {
                synchronized(pendingQueue) { pendingQueue.add(PendingLine(ticket, spoken)) }
                _active.value = true
                return@post
            }
            if (!jaOk) return@post
            speakAdded(spoken)
        }
    }

    private fun speakNow(text: String) {
        try {
            tts?.speak(text.take(600), TextToSpeech.QUEUE_FLUSH, null, "mini-reply")
        } catch (_: Exception) {
        }
    }

    private fun speakAdded(text: String) {
        val ticket = epoch.get()
        val id = "e$ticket-${System.nanoTime()}"
        pendingUtterances.incrementAndGet()
        _active.value = true
        try {
            tts?.speak(text.take(600), TextToSpeech.QUEUE_ADD, null, id)
        } catch (_: Exception) {
            markUtteranceFinished()
        }
    }

    fun stop() {
        epoch.incrementAndGet()
        pending = null
        synchronized(pendingQueue) { pendingQueue.clear() }
        pendingUtterances.set(0)
        _active.value = false
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
        jaOk = false
    }

    private fun belongsToCurrent(utteranceId: String?): Boolean {
        if (utteranceId.isNullOrEmpty()) return false
        return utteranceId.startsWith("e${epoch.get()}-")
    }

    private fun markUtteranceFinished() {
        while (true) {
            val cur = pendingUtterances.get()
            if (cur <= 0) return
            if (pendingUtterances.compareAndSet(cur, cur - 1)) {
                if (cur - 1 == 0) _active.value = false
                return
            }
        }
    }

    private data class PendingLine(val epoch: Int, val text: String)
}
