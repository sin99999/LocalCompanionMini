package com.localcompanion.mini.remote

import android.content.Context
import com.localcompanion.mini.R
import com.localcompanion.mini.speech.SpeechCursor
import com.localcompanion.mini.speech.SpeechReader
import com.localcompanion.mini.ui.ChatBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 返事が伸びるたびに、読み上げてよい文だけを PC の VOICEVOX へ送り、
 * 届いた音声を順番に再生する。チャットの表示は止めない。
 */
class RemoteSpeechQueue(
    private val context: Context,
    private val settings: RemoteConnectionSettings,
    private val shouldStop: () -> Boolean,
) {
    private val cursor = SpeechCursor(MAX_CHUNK_CHARS, MAX_TOTAL_CHARS)
    private val slices = Channel<String>(Channel.UNLIMITED)
    private val gate = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var closed = false
    @Volatile private var cancelled = false

    init {
        scope.launch {
            var voicevoxDown = false
            for (slice in slices) {
                if (cancelled || shouldStop()) break
                val outcome = if (settings.voicevoxEnabled && !voicevoxDown) {
                    speakWithPc(slice)
                } else {
                    SpeakOutcome.FAILED
                }
                when (outcome) {
                    SpeakOutcome.PLAYED -> continue
                    SpeakOutcome.STOPPED -> break
                    SpeakOutcome.FAILED -> {
                        if (settings.voicevoxEnabled && !voicevoxDown) {
                            voicevoxDown = true
                            ChatBus.setStatus(context.getString(R.string.status_voicevox_unavailable))
                        }
                        if (!cancelled && !shouldStop() && SpeechReader.isEnabled(context)) {
                            SpeechReader.enqueue(context, slice)
                        }
                    }
                }
            }
        }
    }

    fun offer(replySoFar: String, flush: Boolean) {
        val pieces = synchronized(gate) {
            if (closed || cancelled) return
            cursor.push(replySoFar, flush)
        }
        for (piece in pieces) {
            slices.trySend(piece)
        }
    }

    fun finish() {
        synchronized(gate) { closed = true }
        slices.close()
    }

    fun cancel() {
        if (cancelled) {
            RemoteAudioPlayer.stop()
            SpeechReader.stop()
            return
        }
        cancelled = true
        synchronized(gate) { closed = true }
        slices.close()
        scope.cancel()
        RemoteAudioPlayer.stop()
        SpeechReader.stop()
    }

    private fun speakWithPc(slice: String): SpeakOutcome {
        val wav = try {
            RemoteHttpClient.synthesizeTts(
                endpoint = settings.endpoint,
                token = settings.token,
                text = slice.take(MAX_REQUEST_CHARS),
            )
        } catch (_: Exception) {
            return SpeakOutcome.FAILED
        }
        if (cancelled || shouldStop()) return SpeakOutcome.STOPPED
        val queued = RemoteAudioPlayer.enqueueWav(context, wav) { !cancelled && !shouldStop() }
        if (cancelled || shouldStop()) return SpeakOutcome.STOPPED
        return if (queued) SpeakOutcome.PLAYED else SpeakOutcome.FAILED
    }

    private enum class SpeakOutcome {
        PLAYED,
        STOPPED,
        FAILED,
    }

    private companion object {
        const val MAX_CHUNK_CHARS = 150
        const val MAX_TOTAL_CHARS = 10_001
        const val MAX_REQUEST_CHARS = 1000
    }
}
