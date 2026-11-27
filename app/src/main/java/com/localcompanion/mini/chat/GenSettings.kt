package com.localcompanion.mini.chat

import kotlin.math.abs

/** Clamp/defaults for generation knobs. Persistence is GenPref. */
data class GenSettings(
    val temperature: Float,
    val topK: Int,
    val topP: Float,
    val nCtx: Int,
    val maxTokens: Int,
) {
    fun replyLimit(reasoning: Boolean): Int =
        if (reasoning) (maxTokens * 2).coerceAtMost(1024) else maxTokens

    companion object {
        const val TEMP_DEF = 0.3f
        const val TOP_K_DEF = 40
        const val TOP_P_DEF = 0.95f
        const val CTX_DEF = 2048
        const val TOKENS_DEF = 256
        val ctxChoices = intArrayOf(1024, 2048, 4096)

        fun defaults(): GenSettings = GenSettings(
            temperature = TEMP_DEF,
            topK = TOP_K_DEF,
            topP = TOP_P_DEF,
            nCtx = CTX_DEF,
            maxTokens = TOKENS_DEF,
        )

        fun clamp(
            temperature: Float,
            topK: Int,
            topP: Float,
            nCtx: Int,
            maxTokens: Int,
        ): GenSettings {
            val t = if (temperature.isNaN()) TEMP_DEF else temperature.coerceIn(0f, 2f)
            val p = if (topP.isNaN()) TOP_P_DEF else topP.coerceIn(0.05f, 1f)
            return GenSettings(
                temperature = t,
                topK = topK.coerceIn(1, 100),
                topP = p,
                nCtx = snapCtx(nCtx),
                maxTokens = maxTokens.coerceIn(64, 512),
            )
        }

        fun snapCtx(n: Int): Int {
            var best = CTX_DEF
            var bestDist = Int.MAX_VALUE
            for (c in ctxChoices) {
                val d = abs(c - n)
                if (d < bestDist) {
                    best = c
                    bestDist = d
                }
            }
            return best
        }
    }
}
