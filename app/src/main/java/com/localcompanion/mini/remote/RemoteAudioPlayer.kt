package com.localcompanion.mini.remote

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * PC の VOICEVOX から受け取った WAV を、届いた順に端末のスピーカーで再生する。
 * 失敗してもチャット本文の表示には影響させない。
 */
object RemoteAudioPlayer {
    private val lock = Any()
    private val pending = ArrayDeque<File>()
    private var player: MediaPlayer? = null
    private var activeFile: File? = null
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active

    fun playWav(context: Context, wavBytes: ByteArray): Boolean {
        stop()
        return enqueueWav(context, wavBytes)
    }

    fun enqueueWav(context: Context, wavBytes: ByteArray, accept: () -> Boolean = { true }): Boolean {
        if (wavBytes.size < 44) return false
        val tempFile = try {
            File.createTempFile("remote_tts_", ".wav", context.cacheDir).apply {
                writeBytes(wavBytes)
            }
        } catch (_: Exception) {
            return false
        }
        synchronized(lock) {
            if (!accept()) {
                tempFile.delete()
                return false
            }
            pending.addLast(tempFile)
            if (player == null) startNextLocked()
            publishLocked()
            return true
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
            publishLocked()
        }
    }

    private fun startNextLocked() {
        while (true) {
            val file = pending.removeFirstOrNull() ?: return
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                mp.setDataSource(file.absolutePath)
                mp.setOnCompletionListener { finished ->
                    synchronized(lock) {
                        if (player !== finished) {
                            releaseQuietly(finished)
                            return@synchronized
                        }
                        releasePlayerLocked()
                        deleteActiveFileLocked()
                        startNextLocked()
                        publishLocked()
                    }
                }
                mp.setOnErrorListener { failed, _, _ ->
                    synchronized(lock) {
                        if (player === failed) {
                            releasePlayerLocked()
                            deleteActiveFileLocked()
                            startNextLocked()
                            publishLocked()
                        }
                    }
                    true
                }
                mp.prepare()
                mp.start()
                player = mp
                activeFile = file
                return
            } catch (_: Exception) {
                releaseQuietly(mp)
                file.delete()
            }
        }
    }

    private fun stopLocked() {
        releasePlayerLocked()
        deleteActiveFileLocked()
        while (pending.isNotEmpty()) {
            try {
                pending.removeFirst().delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun releasePlayerLocked() {
        val current = player
        player = null
        if (current == null) return
        try {
            if (current.isPlaying) current.stop()
        } catch (_: Exception) {
        }
        releaseQuietly(current)
    }

    private fun deleteActiveFileLocked() {
        val file = activeFile
        activeFile = null
        if (file == null) return
        try {
            file.delete()
        } catch (_: Exception) {
        }
    }

    private fun publishLocked() {
        _active.value = player != null || pending.isNotEmpty()
    }

    private fun releaseQuietly(mp: MediaPlayer) {
        try {
            mp.release()
        } catch (_: Exception) {
        }
    }
}
