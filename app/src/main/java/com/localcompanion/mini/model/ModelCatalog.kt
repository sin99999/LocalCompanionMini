package com.localcompanion.mini.model

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

/**
 * Catalog of GGUF files under filesDir/models plus the active selection.
 * Import copies from a SAF uri (e.g. the phone Download folder) into models/.
 */
class ModelCatalog(private val context: Context) {
    private val prefs
        get() = context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE)

    fun modelsDir(): File = File(context.filesDir, "models").apply { mkdirs() }

    fun list(): List<File> =
        modelsDir().listFiles { f -> f.isFile && ModelNames.isGguf(f.name) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

    fun activeName(): String =
        prefs.getString(KEY_ACTIVE_MODEL, DefaultModel.fileName) ?: DefaultModel.fileName

    fun setActive(name: String) {
        prefs.edit().putString(KEY_ACTIVE_MODEL, name).apply()
    }

    /** The selected model when present, else the default model, else null. */
    fun activeFile(): File? {
        val chosen = File(modelsDir(), activeName())
        if (chosen.isFile && chosen.length() > MIN_BYTES) return chosen
        val fallback = File(modelsDir(), DefaultModel.fileName)
        return if (fallback.isFile && fallback.length() > MIN_BYTES) fallback else null
    }

    /** Deletes leftover .part files. Call at app start, before any import can run. */
    fun cleanupParts() {
        modelsDir().listFiles { f -> f.isFile && f.name.endsWith(".part") }?.forEach { it.delete() }
    }

    fun import(
        uri: Uri,
        onProgress: (copied: Long, total: Long) -> Unit,
        shouldStop: () -> Boolean,
        onBeforeReplace: (File) -> Unit = {},
    ): String {
        val resolver = context.contentResolver
        var rawName: String? = null
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) rawName = c.getString(ni)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
        val name = ModelNames.validImportName(rawName) ?: return "not-gguf"
        val dest = File(modelsDir(), name)
        if (dest.isFile && size > 0 && dest.length() == size) {
            // Same size is not proof of same bytes; keep the source untouched.
            return ""
        }
        if (size > 0 && modelsDir().usableSpace < size + SPACE_MARGIN) {
            return "no-space"
        }
        val tmp = File(dest.absolutePath + ".part")
        try {
            resolver.openInputStream(uri).use { input ->
                if (input == null) return "open-failed"
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(1024 * 1024)
                    var copied = 0L
                    while (true) {
                        if (shouldStop()) {
                            tmp.delete()
                            return "stopped"
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                        onProgress(copied, size)
                    }
                }
            }
            if (size > 0 && tmp.length() != size) {
                tmp.delete()
                return "size-mismatch"
            }
            if (tmp.length() < MIN_BYTES) {
                tmp.delete()
                return "too-small"
            }
            if (dest.exists()) {
                onBeforeReplace(dest)
                dest.delete()
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            // Per plan: delete the Download copy only after byte sizes match. Best effort.
            if (size > 0 && dest.length() == size) tryDeleteSource(uri)
            return ""
        } catch (e: Exception) {
            tmp.delete()
            return e.javaClass.simpleName
        }
    }

    private fun tryDeleteSource(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (_: Exception) {
            // Source stays; user can remove it manually.
        }
    }

    companion object {
        private const val KEY_ACTIVE_MODEL = "active_model"
        private const val MIN_BYTES = 1_000_000L
        private const val SPACE_MARGIN = 512L * 1024 * 1024
    }
}
