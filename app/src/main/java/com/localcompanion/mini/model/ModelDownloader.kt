package com.localcompanion.mini.model

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class ModelDownloader(private val context: Context) {
    fun modelsDir(): File = File(context.filesDir, "models").apply { mkdirs() }

    fun defaultPath(): File = File(modelsDir(), DefaultModel.fileName)

    fun ready(): Boolean {
        val f = defaultPath()
        return f.isFile && f.length() > 1_000_000L
    }

    fun download(
        onProgress: (copied: Long, total: Long) -> Unit,
        shouldStop: () -> Boolean,
    ): String {
        if (!WifiCheck.onWifi(context)) {
            return "wifi-required"
        }
        val dest = defaultPath()
        val tmp = File(dest.absolutePath + ".part")
        var lastErr = "download-failed"
        repeat(DefaultModel.maxAutoRetries) { attempt ->
            if (shouldStop()) return "stopped"
            lastErr = oneTry(tmp, dest, onProgress, shouldStop)
            if (lastErr.isEmpty()) return ""
            if (!WifiCheck.onWifi(context)) return "wifi-required"
            if (attempt == DefaultModel.maxAutoRetries - 1) return lastErr
        }
        return lastErr
    }

    private fun oneTry(
        tmp: File,
        dest: File,
        onProgress: (Long, Long) -> Unit,
        shouldStop: () -> Boolean,
    ): String {
        if (tmp.exists()) tmp.delete()
        val conn = (URL(DefaultModel.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            conn.connect()
            if (conn.responseCode !in 200..299) {
                return "http-${conn.responseCode}"
            }
            val total = conn.contentLengthLong.coerceAtLeast(-1L)
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var copied = 0L
                    while (true) {
                        if (shouldStop()) return "stopped"
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                        onProgress(copied, total)
                    }
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            return if (dest.length() > 1_000_000L) "" else "too-small"
        } catch (e: Exception) {
            return e.javaClass.simpleName
        } finally {
            conn.disconnect()
        }
    }
}
