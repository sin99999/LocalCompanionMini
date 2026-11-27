package com.localcompanion.mini.engine

import android.content.Context

/** Concrete class so JNI can reliably find onPiece/onStatus (not a Kotlin lambda). */
class JniTokenSink(
    private val onPieceCb: (String) -> Unit,
    private val onStatusCb: (String) -> Unit = {},
) {
    fun onPiece(piece: String) {
        onPieceCb(piece)
    }

    fun onStatus(status: String) {
        onStatusCb(status)
    }
}

object LlamaBridge {
    @Volatile
    private var inited = false

    /** Absolute path of the currently loaded GGUF, or null. */
    @Volatile
    var loadedPath: String? = null
        private set

    /** Context size last loaded with, or 0. */
    @Volatile
    var loadedCtx: Int = 0
        private set

    init {
        System.loadLibrary("mini_llama")
    }

    @Synchronized
    fun ensureInit(context: Context) {
        if (inited) return
        nativeInit(context.applicationInfo.nativeLibraryDir)
        inited = true
    }

    fun version(): String = nativeVersion()

    fun systemInfo(): String = nativeSystemInfo()

    fun load(path: String, nCtx: Int = 2048, nThreads: Int = 0): String {
        val err = nativeLoad(path, nCtx, nThreads)
        if (err.isEmpty()) {
            loadedPath = path
            loadedCtx = nCtx
        } else {
            loadedPath = null
            loadedCtx = 0
        }
        return err
    }

    fun unload() {
        nativeUnload()
        loadedPath = null
        loadedCtx = 0
    }

    fun isLoaded(): Boolean = nativeIsLoaded()

    fun requestStop() = nativeRequestStop()

    /** Clear the stop flag at the start of a new job (never inside load/generate). */
    fun resetStop() = nativeResetStop()

    fun generate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        sink: JniTokenSink,
    ): String = nativeGenerate(prompt, maxTokens, temperature, topK, topP, sink)

    private external fun nativeInit(nativeLibDir: String)
    private external fun nativeVersion(): String
    private external fun nativeSystemInfo(): String
    private external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): String
    private external fun nativeUnload()
    private external fun nativeIsLoaded(): Boolean
    private external fun nativeRequestStop()
    private external fun nativeResetStop()
    private external fun nativeGenerate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        sink: JniTokenSink,
    ): String
}
