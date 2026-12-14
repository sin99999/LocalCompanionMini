package com.localcompanion.mini.remote

import android.content.Context
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.chat.ReasoningPref
import com.localcompanion.mini.speech.SpeechReader
import com.localcompanion.mini.ui.ChatBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal fun textToKeepAfterRemoteTurn(reply: String): String? {
    val trimmed = reply.trim()
    return trimmed.ifEmpty { null }
}

/**
 * 遠隔チャット送信の実行ロックとストリーミング制御を担当する。
 * Compose の StateFlow 遅延に頼らず、AtomicBoolean の実体ロックで排他を守る。
 */
object RemoteChatController {
    private val busyLock = AtomicBoolean(false)
    private val stopFlag = AtomicBoolean(false)
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    private val activeJob = AtomicReference<Job?>(null)
    private val activeSpeech = AtomicReference<RemoteSpeechQueue?>(null)

    fun isBusy(): Boolean = busyLock.get()

    fun tryLock(): Boolean = busyLock.compareAndSet(false, true)

    fun unlock() {
        busyLock.set(false)
    }

    fun stop(context: Context) {
        stopFlag.set(true)
        ChatBus.stopRequested = true
        activeConnection.getAndSet(null)?.let { conn ->
            try {
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
        activeJob.get()?.cancel()
        activeSpeech.get()?.cancel()
        RemoteAudioPlayer.stop()
        SpeechReader.stop()
        if (busyLock.get()) {
            ChatBus.setStatus(context.getString(R.string.status_stopping))
        }
    }

    fun send(context: Context, userText: String, scope: CoroutineScope, imageBase64: String? = null) {
        val text = userText.trim()
        val image = imageBase64?.trim().orEmpty()
        if (text.isEmpty() && image.isEmpty()) return

        val appCtx = context.applicationContext
        val settings = RemoteSettingsStore.load(appCtx)
        if (!settings.isConfigured) {
            ChatBus.setStatus(appCtx.getString(R.string.status_need_connection))
            return
        }

        if (!busyLock.compareAndSet(false, true)) {
            ChatBus.setStatus(appCtx.getString(R.string.status_busy))
            return
        }

        stopFlag.set(false)
        ChatBus.stopRequested = false
        ChatBus.setBusy(true)
        activeSpeech.get()?.cancel()
        RemoteAudioPlayer.stop()
        SpeechReader.stop()

        val job = scope.launch(Dispatchers.IO) {
            val store = ChatStore(appCtx)
            val reply = StringBuilder()
            var speech: RemoteSpeechQueue? = null
            var convId: Long? = null
            val charKey = settings.selectedPresetFileName
            var streamError: String? = null
            var failure: RemoteCallException? = null
            var failed = false
            try {
                val id = store.activeOrCreate(charKey)
                convId = id
                val shown = when {
                    text.isNotEmpty() && image.isNotEmpty() -> "$text\n${appCtx.getString(R.string.history_image_only)}"
                    text.isNotEmpty() -> text
                    else -> appCtx.getString(R.string.history_image_only)
                }
                store.add(id, charKey, "user", shown)
                ChatBus.appendUser(shown)
                ChatBus.beginAssistant()
                ChatBus.setStatus(appCtx.getString(R.string.status_sending))
                if (settings.voicevoxEnabled || SpeechReader.isEnabled(appCtx)) {
                    speech = RemoteSpeechQueue(appCtx, settings) { stopFlag.get() }
                    activeSpeech.set(speech)
                }

                val useReasoning = ReasoningPref.isOn(appCtx)

                RemoteHttpClient.streamChat(
                    endpoint = settings.endpoint,
                    token = settings.token,
                    message = text,
                    presetFileName = charKey,
                    useReasoning = useReasoning,
                    imageBase64 = image.ifEmpty { null },
                    shouldStop = { stopFlag.get() },
                    onConnectionOpened = { conn -> activeConnection.set(conn) },
                    onEvent = { ev ->
                        when (ev) {
                            is RemoteStreamEvent.Content -> {
                                reply.append(ev.text)
                                ChatBus.appendAssistant(ev.text)
                                speech?.offer(reply.toString(), flush = false)
                            }
                            is RemoteStreamEvent.Thought -> {
                                ChatBus.setStatus(appCtx.getString(R.string.status_thinking))
                            }
                            is RemoteStreamEvent.Error -> {
                                streamError = ev.message
                            }
                            RemoteStreamEvent.Done -> Unit
                        }
                    },
                )
            } catch (ex: RemoteCallException) {
                failure = ex
                failed = true
            } catch (_: Exception) {
                failed = true
            } finally {
                val keep = textToKeepAfterRemoteTurn(reply.toString())
                val id = convId
                if (id != null && keep != null) {
                    store.add(id, charKey, "assistant", keep)
                    ChatBus.setAssistantText(keep)
                } else {
                    ChatBus.finishAssistant()
                }

                val stopped = stopFlag.get() || failure?.kind == RemoteErrorKind.CANCELLED
                when {
                    stopped -> {
                        speech?.cancel()
                        ChatBus.setStatus(appCtx.getString(R.string.status_stopped))
                    }
                    failure != null -> {
                        finishSpeechAfterFailure(speech, reply)
                        ChatBus.setStatus(describeError(appCtx, failure))
                    }
                    failed -> {
                        speech?.cancel()
                        ChatBus.setStatus(appCtx.getString(R.string.status_connect_failed))
                    }
                    keep == null -> {
                        speech?.cancel()
                        ChatBus.setStatus(
                            streamError?.ifBlank { null }
                                ?: appCtx.getString(R.string.status_empty_reply),
                        )
                    }
                    else -> {
                        speech?.offer(keep, flush = true)
                        speech?.finish()
                        ChatBus.setStatus(appCtx.getString(R.string.status_connected))
                    }
                }

                activeConnection.set(null)
                activeJob.set(null)
                store.close()
                busyLock.set(false)
                ChatBus.setBusy(false)
            }
        }
        activeJob.set(job)
    }

    private fun finishSpeechAfterFailure(speech: RemoteSpeechQueue?, reply: StringBuilder) {
        if (stopFlag.get()) {
            speech?.cancel()
            return
        }
        val partial = reply.toString().trim()
        if (partial.isEmpty()) {
            speech?.cancel()
            return
        }
        speech?.offer(partial, flush = true)
        speech?.finish()
    }

    fun describeError(context: Context, ex: RemoteCallException): String {
        return when (ex.kind) {
            RemoteErrorKind.INVALID_ENDPOINT -> context.getString(R.string.error_invalid_endpoint)
            RemoteErrorKind.UNAUTHORIZED -> context.getString(R.string.error_unauthorized)
            RemoteErrorKind.FORBIDDEN -> context.getString(R.string.error_voicevox_disabled)
            RemoteErrorKind.CONFLICT -> context.getString(R.string.error_remote_busy)
            RemoteErrorKind.BAD_REQUEST -> ex.message.ifBlank { context.getString(R.string.error_bad_request) }
            RemoteErrorKind.CANCELLED -> context.getString(R.string.status_stopped)
            RemoteErrorKind.NETWORK, RemoteErrorKind.SERVER -> context.getString(R.string.status_connect_failed)
        }
    }
}
