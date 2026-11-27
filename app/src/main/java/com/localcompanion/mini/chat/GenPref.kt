package com.localcompanion.mini.chat

import android.content.Context

/** SharedPreferences for GenSettings. */
object GenPref {
    private const val FILE = "mini_prefs"
    private const val TEMP = "gen_temperature"
    private const val TOP_K = "gen_top_k"
    private const val TOP_P = "gen_top_p"
    private const val CTX = "gen_n_ctx"
    private const val TOKENS = "gen_max_tokens"

    fun read(context: Context): GenSettings {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return GenSettings.clamp(
            temperature = p.getFloat(TEMP, GenSettings.TEMP_DEF),
            topK = p.getInt(TOP_K, GenSettings.TOP_K_DEF),
            topP = p.getFloat(TOP_P, GenSettings.TOP_P_DEF),
            nCtx = p.getInt(CTX, GenSettings.CTX_DEF),
            maxTokens = p.getInt(TOKENS, GenSettings.TOKENS_DEF),
        )
    }

    fun write(context: Context, settings: GenSettings) {
        val s = GenSettings.clamp(
            settings.temperature,
            settings.topK,
            settings.topP,
            settings.nCtx,
            settings.maxTokens,
        )
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat(TEMP, s.temperature)
            .putInt(TOP_K, s.topK)
            .putFloat(TOP_P, s.topP)
            .putInt(CTX, s.nCtx)
            .putInt(TOKENS, s.maxTokens)
            .apply()
    }

    fun reset(context: Context): GenSettings {
        val d = GenSettings.defaults()
        write(context, d)
        return d
    }
}
