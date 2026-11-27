package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class GenSettingsTest {
    @Test
    fun defaults_matchMiniHardcoded() {
        val d = GenSettings.defaults()
        assertEquals(0.3f, d.temperature, 0.0001f)
        assertEquals(40, d.topK)
        assertEquals(0.95f, d.topP, 0.0001f)
        assertEquals(2048, d.nCtx)
        assertEquals(256, d.maxTokens)
    }

    @Test
    fun clamp_cutsHostileValues() {
        val s = GenSettings.clamp(
            temperature = 99f,
            topK = 0,
            topP = 2f,
            nCtx = -1,
            maxTokens = 8,
        )
        assertEquals(2f, s.temperature, 0.0001f)
        assertEquals(1, s.topK)
        assertEquals(1f, s.topP, 0.0001f)
        assertEquals(1024, s.nCtx)
        assertEquals(64, s.maxTokens)
    }

    @Test
    fun snapCtx_picksNearestAllowed() {
        assertEquals(1024, GenSettings.snapCtx(1000))
        assertEquals(2048, GenSettings.snapCtx(2500))
        assertEquals(4096, GenSettings.snapCtx(4000))
    }

    @Test
    fun replyLimit_doublesWhenReasoning() {
        val s = GenSettings.defaults()
        assertEquals(256, s.replyLimit(false))
        assertEquals(512, s.replyLimit(true))
    }

    @Test
    fun nanTemp_fallsBackToDefault() {
        val s = GenSettings.clamp(Float.NaN, 40, 0.95f, 2048, 256)
        assertEquals(GenSettings.TEMP_DEF, s.temperature, 0.0001f)
    }
}
