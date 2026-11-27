package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTextsTest {
    @Test
    fun blankNameAndPersona_fallsBackToDefault() {
        assertEquals(PromptTexts.defaultSystem, PromptTexts.systemFor("", ""))
        assertEquals(PromptTexts.defaultSystem, PromptTexts.systemFor("  ", "   \n"))
    }

    @Test
    fun namedCharacter_getsNameLinePersonaAndStyle() {
        val sys = PromptTexts.systemFor("アカリ", "明るい口調で話す。")
        assertTrue(sys.startsWith("あなたの名前はアカリです。"))
        assertTrue(sys.contains("明るい口調で話す。"))
        assertTrue(sys.contains(PromptTexts.styleRules))
    }

    @Test
    fun nameOnly_stillGetsNameLineAndStyle() {
        val sys = PromptTexts.systemFor("ミナト", "")
        assertTrue(sys.startsWith("あなたの名前はミナトです。"))
        assertTrue(sys.contains(PromptTexts.styleRules))
    }

    @Test
    fun styleRules_forbidNarrationAndThinkingProcess() {
        assertTrue(PromptTexts.styleRules.contains("実況"))
        assertTrue(PromptTexts.styleRules.contains("ThinkingProcess"))
        assertTrue(PromptTexts.styleRules.contains("一つだけ"))
        assertFalse(PromptTexts.styleRules.contains("短く書いて"))
    }
}
