package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards Gemma 4 turn format. Gemma 3 markers must not come back. */
class PromptBuilderTest {
    @Test
    fun emptyHistory_usesSystemTurnAndSkipsThought() {
        val out = PromptBuilder.build("短く答えて", emptyList(), "こんばんは")
        assertTrue(out.startsWith("<|turn>system\n短く答えて<turn|>\n"))
        assertTrue(out.contains("<|turn>user\nこんばんは<turn|>\n"))
        assertTrue(out.contains("<|turn>model\n"))
        assertTrue(out.contains("<|channel>thought\n<channel|>"))
        assertFalse(out.contains("<start_of_turn>"))
        assertFalse(out.contains("短く答えて\n\nこんばんは"))
    }

    @Test
    fun history_keepsUserThenModelThenNewUser() {
        val hist = listOf(
            ChatLine("user", "こんにちは"),
            ChatLine("assistant", "やあ"),
        )
        val out = PromptBuilder.build("短く", hist, "こんばんは")
        assertTrue(out.contains("<|turn>system\n短く<turn|>\n"))
        assertTrue(out.contains("<|turn>user\nこんにちは<turn|>\n"))
        assertTrue(out.contains("<|turn>model\nやあ<turn|>\n"))
        assertTrue(out.contains("<|turn>user\nこんばんは<turn|>\n"))
        assertTrue(out.endsWith("<|channel>thought\n<channel|>"))
        assertFalse(out.contains("<start_of_turn>"))
    }

    @Test
    fun orphanUserThenRetry_mergesIntoOneUserTurn() {
        val hist = listOf(ChatLine("user", "こんにちは"))
        val out = PromptBuilder.build("短く", hist, "もう一回")
        val userTurns = Regex("""<\|turn>user\n""").findAll(out).count()
        assertEquals(1, userTurns)
        assertTrue(out.contains("こんにちは"))
        assertTrue(out.contains("もう一回"))
        val first = out.indexOf("こんにちは")
        val second = out.indexOf("もう一回")
        assertTrue(first >= 0 && second > first)
    }

    @Test
    fun reasoningOn_addsThinkTokenAndLeavesThoughtOpen() {
        val out = PromptBuilder.build("短く", emptyList(), "こんばんは", useReasoning = true)
        assertTrue(out.startsWith("<|turn>system\n<|think|>\n短く<turn|>\n"))
        assertTrue(out.endsWith("<|turn>model\n<|channel>thought\n"))
        assertFalse(out.endsWith("<|channel>thought\n<channel|>"))
        assertFalse(out.contains("<start_of_turn>"))
    }

    @Test
    fun reasoningOff_closesThoughtChannelEmptyWithoutThinkToken() {
        val out = PromptBuilder.build("短く", emptyList(), "こんばんは", useReasoning = false)
        assertFalse(out.contains("<|think|>"))
        assertTrue(out.endsWith("<|channel>thought\n<channel|>"))
    }

    @Test
    fun history_assistantGhostPlanning_isSanitizedBeforeReuse() {
        val hist = listOf(
            ChatLine("user", "こんにちは"),
            ChatLine("assistant", "ユーザーは挨拶している。<channel|>やあ。"),
        )
        val out = PromptBuilder.build("短く", hist, "こんばんは", useReasoning = false)
        assertTrue(out.contains("<|turn>model\nやあ。<turn|>\n"))
        assertFalse(out.contains("ユーザーは挨拶"))
    }
}
