package com.localcompanion.mini.chat

import android.content.Context

/** Persists the Gemma 4 thinking (推論) toggle. Prompt assembly stays in PromptBuilder. */
object ReasoningPref {
    private const val KEY = "reasoning_enabled"

    fun isOn(context: Context): Boolean =
        context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, on).apply()
    }
}
