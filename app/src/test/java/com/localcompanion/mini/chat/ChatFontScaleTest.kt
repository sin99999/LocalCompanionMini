package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFontScaleTest {
    @Test
    fun clamp_keepsValuesInsideTheRange() {
        assertEquals(ChatFontScale.MIN_SP, ChatFontScale.clamp(0))
        assertEquals(ChatFontScale.MIN_SP, ChatFontScale.clamp(13))
        assertEquals(18, ChatFontScale.clamp(18))
        assertEquals(ChatFontScale.MAX_SP, ChatFontScale.clamp(24))
        assertEquals(ChatFontScale.MAX_SP, ChatFontScale.clamp(99))
    }

    @Test
    fun default_isLargerThanTheOldBodySize() {
        assertTrue(ChatFontScale.DEFAULT_SP > ChatFontScale.MIN_SP)
        assertEquals(18, ChatFontScale.DEFAULT_SP)
    }

    @Test
    fun lineHeight_isTallerThanTheGlyph() {
        assertEquals(21, ChatFontScale.lineHeightSp(14))
        assertEquals(27, ChatFontScale.lineHeightSp(18))
        assertTrue(ChatFontScale.lineHeightSp(99) >= ChatFontScale.MAX_SP)
    }
}
