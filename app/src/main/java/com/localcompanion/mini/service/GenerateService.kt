package com.localcompanion.mini.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.CharacterStore
import com.localcompanion.mini.chat.ChatEngine
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.chat.PromptTexts
import com.localcompanion.mini.engine.LlamaBridge
import com.localcompanion.mini.model.ModelCatalog
import com.localcompanion.mini.model.ModelDownloader
import com.localcompanion.mini.speech.SpeechReader
import com.localcompanion.mini.ui.ChatBus

class GenerateService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // Restart without work; the model died with the old process anyway.
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        startForegroundNow(getString(R.string.notify_working))
        val action = intent.getStringExtra(EXTRA_ACTION) ?: ACTION_CHAT
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val uriStr = intent.getStringExtra(EXTRA_URI).orEmpty()
        Thread {
            try {
                LlamaBridge.resetStop()
                when (action) {
                    ACTION_DOWNLOAD -> download()
                    ACTION_IMPORT -> importModel(uriStr)
                    ACTION_RELOAD -> reloadModel()
                    else -> chat(text)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "work failed", t)
                ChatBus.setStatus(t.javaClass.simpleName)
            } finally {
                ChatEngine.unlock()
                ChatBus.setBusy(false)
                if (LlamaBridge.isLoaded()) {
                    startForegroundNow(getString(R.string.notify_idle))
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }.start()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        LlamaBridge.requestStop()
        ChatBus.setStatus(getString(R.string.status_timeout))
        ChatEngine.unlock()
        ChatBus.setBusy(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundNow(text: String) {
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, n)
        }
    }

    private fun download() {
        ChatBus.setStatus(getString(R.string.status_download))
        val dl = ModelDownloader(this)
        val err = dl.download(
            onProgress = { copied, total ->
                ChatBus.setStatus(
                    if (total > 0) getString(R.string.status_download_pct, (copied * 100 / total).toInt())
                    else getString(R.string.status_download_bytes, copied),
                )
            },
            shouldStop = { ChatBus.stopRequested },
        )
        if (err.isEmpty()) {
            val loadErr = loadActive()
            ChatBus.setStatus(if (loadErr.isEmpty()) getString(R.string.status_ready) else loadErr)
        } else {
            ChatBus.setStatus(err)
        }
    }

    private fun importModel(uriStr: String) {
        if (uriStr.isBlank()) return
        val catalog = ModelCatalog(this)
        ChatBus.setStatus(getString(R.string.status_import_start))
        val err = catalog.import(
            Uri.parse(uriStr),
            onProgress = { copied, total ->
                ChatBus.setStatus(
                    if (total > 0) getString(R.string.status_import_pct, (copied * 100 / total).toInt())
                    else getString(R.string.status_import_mb, copied / (1024 * 1024)),
                )
            },
            shouldStop = { ChatBus.stopRequested },
            onBeforeReplace = { f ->
                // Never overwrite a file that is currently mmapped by llama.
                if (LlamaBridge.loadedPath == f.absolutePath) LlamaBridge.unload()
            },
        )
        ChatBus.setStatus(
            when (err) {
                "" -> getString(R.string.status_imported)
                "not-gguf" -> getString(R.string.status_not_gguf)
                "no-space" -> getString(R.string.status_no_space)
                "stopped" -> getString(R.string.status_ready)
                else -> err
            },
        )
    }

    private fun reloadModel() {
        LlamaBridge.unload()
        val loadErr = loadActive()
        ChatBus.setStatus(
            when {
                loadErr.isEmpty() -> getString(R.string.status_reloaded)
                loadErr == "stopped" -> getString(R.string.status_ready)
                else -> loadErr
            },
        )
    }

    private fun loadActive(): String {
        val active = ModelCatalog(this).activeFile() ?: return getString(R.string.status_need_model)
        return ChatEngine.loadIfNeeded(this, active.absolutePath) { ChatBus.setStatus(it) }
    }

    private fun chat(text: String) {
        if (text.isBlank()) return
        val active = ModelCatalog(this).activeFile()
        if (active == null) {
            ChatBus.setStatus(getString(R.string.status_need_model))
            return
        }
        val character = CharacterStore(this).active()
        val store = ChatStore(this)
        val conversationId = store.activeOrCreate(character.id)
        val system = PromptTexts.systemFor(
            if (character.id == CharacterStore.DEFAULT_ID) "" else character.name,
            character.persona,
        )
        // Persist before load/generate so a timeout still leaves the line in
        // the next prompt ("もう一回" after a failed こんにちは).
        store.add(conversationId, character.id, "user", text)
        ChatBus.appendUser(text)
        val loadErr = ChatEngine.loadIfNeeded(this, active.absolutePath) { ChatBus.setStatus(it) }
        if (loadErr.isNotEmpty()) {
            ChatBus.setStatus(if (loadErr == "stopped") getString(R.string.status_ready) else loadErr)
            return
        }
        if (ChatBus.stopRequested) {
            ChatBus.setStatus(getString(R.string.status_ready))
            return
        }
        ChatBus.beginAssistant()
        // Reply is applied once after sanitize (no raw token streaming to the bubble).
        val result = ChatEngine.reply(
            this,
            store,
            character.id,
            conversationId,
            system,
            text,
            persistUser = false,
        ) { cleaned ->
            ChatBus.setAssistantText(cleaned)
        }
        ChatBus.finishAssistant()
        ChatBus.setStatus(
            when {
                result.error == "stopped" -> getString(R.string.status_ready)
                result.error.isNotEmpty() -> result.error
                result.text.isBlank() -> getString(R.string.status_empty_reply)
                else -> getString(R.string.status_ready)
            },
        )
        if (result.error.isEmpty()) {
            SpeechReader.speak(this, result.text)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notify_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        private const val TAG = "MiniGen"
        const val CHANNEL = "generate"
        const val EXTRA_ACTION = "action"
        const val EXTRA_TEXT = "text"
        const val EXTRA_URI = "uri"
        const val ACTION_CHAT = "chat"
        const val ACTION_DOWNLOAD = "download"
        const val ACTION_IMPORT = "import"
        const val ACTION_RELOAD = "reload"
    }
}
