package com.localcompanion.mini.remote

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File

/**
 * PC の VOICEVOX から受け取った WAV バイト列を端末のスピーカーで再生する。
 * 失敗してもチャット本文の表示には影響させない。
 */
object RemoteAudioPlayer {
    private val lock = Any()
    private var player: MediaPlayer? = null
    private var activeFile: File? = null

    fun playWav(context: Context, wavBytes: ByteArray): Boolean {
        if (wavBytes.size < 44) return false
        synchronized(lock) {
            stopLocked()
            val tempFile = try {
                File.createTempFile("remote_tts_", ".wav", context.cacheDir).apply {
                    writeBytes(wavBytes)
                }
            } catch (_: Exception) {
                return false
            }

            val mp = MediaPlayer()
            return try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                mp.setDataSource(tempFile.absolutePath)
                mp.setOnCompletionListener { finished ->
                    synchronized(lock) {
                        if (player === finished) {
                            stopLocked()
                        } else {
                            try {
                                finished.release()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
                mp.setOnErrorListener { failed, _, _ ->
                    synchronized(lock) {
                        if (player === failed) stopLocked()
                    }
                    true
                }
                mp.prepare()
                mp.start()
                player = mp
                activeFile = tempFile
                true
            } catch (_: Exception) {
                try {
                    mp.release()
                } catch (_: Exception) {
                }
                tempFile.delete()
                false
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        val current = player
        player = null
        if (current != null) {
            try {
                if (current.isPlaying) current.stop()
            } catch (_: Exception) {
            }
            try {
                current.release()
            } catch (_: Exception) {
            }
        }
        val f = activeFile
        activeFile = null
        if (f != null) {
            try {
                f.delete()
            } catch (_: Exception) {
            }
        }
    }
}
