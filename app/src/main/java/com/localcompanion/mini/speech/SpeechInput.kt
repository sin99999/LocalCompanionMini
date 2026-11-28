package com.localcompanion.mini.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * 端末の音声認識で、入力欄に入れる文字列を受け取る。
 * 追加のライブラリは使わず、Android 標準の SpeechRecognizer だけを使う。
 */
object SpeechInput {
    private var recognizer: SpeechRecognizer? = null
    private var generation: Int = 0

    fun start(
        context: Context,
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onEnd: () -> Unit,
        onError: (Int) -> Unit,
    ): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return false
        cancel()
        val gen = ++generation
        val engine = try {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        } catch (_: Exception) {
            return false
        }
        recognizer = engine
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                if (gen != generation) return
                destroy()
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    onEnd()
                } else {
                    onError(error)
                }
            }

            override fun onResults(results: Bundle?) {
                if (gen != generation) return
                destroy()
                val text = firstText(results)
                if (text.isNotEmpty()) onResult(text) else onEnd()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (gen != generation) return
                val text = firstText(partialResults)
                if (text.isNotEmpty()) onPartial(text)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        return try {
            engine.startListening(intent)
            true
        } catch (_: Exception) {
            destroy()
            false
        }
    }

    /** ここまでの認識結果は受け取ってから終える。 */
    fun finish() {
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    /** 結果を捨てて認識を止める。 */
    fun cancel() {
        generation++
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        destroy()
    }

    private fun firstText(results: Bundle?): String {
        return results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
    }

    private fun destroy() {
        val current = recognizer
        recognizer = null
        try {
            current?.destroy()
        } catch (_: Exception) {
        }
    }
}
