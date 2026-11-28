package com.localcompanion.mini.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechCursorTest {
    @Test
    fun push_holdsTextUntilASentenceEnds() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        assertTrue(cursor.push("こんにちは", flush = false).isEmpty())
    }

    @Test
    fun push_emitsTheFinishedSentenceAndHoldsTheRest() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        assertEquals(listOf("こんにちは。"), cursor.push("こんにちは。今日は", flush = false))
    }

    @Test
    fun push_continuesFromTheHeldTail() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        cursor.push("こんにちは。今日は", flush = false)
        assertEquals(listOf("今日は晴れです。"), cursor.push("こんにちは。今日は晴れです。", flush = false))
    }

    @Test
    fun push_sameTextTwiceEmitsNothingTheSecondTime() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        cursor.push("こんにちは。", flush = false)
        assertTrue(cursor.push("こんにちは。", flush = false).isEmpty())
    }

    @Test
    fun push_flushEmitsTheUnfinishedTail() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        assertEquals(listOf("まだ途中"), cursor.push("まだ途中", flush = true))
    }

    @Test
    fun push_hardCutsALongRunWithoutPunctuation() {
        val cursor = SpeechCursor(maxChunkChars = 10, maxTotalChars = 500)
        val text = "あ".repeat(25)
        assertEquals(listOf("あ".repeat(10), "あ".repeat(10)), cursor.push(text, flush = false))
        assertTrue(cursor.push(text, flush = false).isEmpty())
        assertEquals(listOf("あ".repeat(5)), cursor.push(text, flush = true))
    }

    @Test
    fun push_skipsAClosedCodeFence() {
        val cursor = SpeechCursor(maxChunkChars = 200, maxTotalChars = 500)
        val ready = cursor.push("前文です。```python\nprint(1)\n```次です。", flush = false)
        assertEquals(listOf("前文です。", "次です。"), ready)
        assertTrue(ready.none { it.contains("print") })
    }

    @Test
    fun push_holdsAnUnclosedFenceAndReadsTheSentenceBeforeIt() {
        val cursor = SpeechCursor(maxChunkChars = 200, maxTotalChars = 500)
        assertEquals(listOf("前文です。"), cursor.push("前文です。```python\nprint(1)", flush = false))
        assertEquals(
            listOf("次です。"),
            cursor.push("前文です。```python\nprint(1)\n```次です。", flush = false),
        )
    }

    @Test
    fun push_stripsEmojiAndBoldMarks() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        assertEquals(listOf("こんにちは。", "次です。"), cursor.push("**こんにちは。**✨次です。", flush = false))
    }

    @Test
    fun push_stopsAtTheTotalCap() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 8)
        assertEquals(listOf("あいうえおかきく"), cursor.push("あいうえおかきくけこ。", flush = true))
        assertTrue(cursor.push("あいうえおかきくけこ。さしすせそ。", flush = true).isEmpty())
    }

    @Test
    fun push_growingFinalTextDoesNotRepeatTheFirstSentence() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        cursor.push("こんにちは。", flush = false)
        assertEquals(listOf("今日は晴れです。"), cursor.push("こんにちは。今日は晴れです。", flush = true))
    }

    @Test
    fun push_keepsADecimalTogether() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        assertTrue(cursor.push("値は1.", flush = false).isEmpty())
        assertEquals(listOf("値は1.5です。"), cursor.push("値は1.5です。", flush = false))
    }

    @Test
    fun push_doesNotRereadWhenTheOpeningIsRewritten() {
        val cursor = SpeechCursor(maxChunkChars = 80, maxTotalChars = 500)
        cursor.push("こんにちは。今日は", flush = false)
        assertTrue(cursor.push("別の文章です。", flush = true).isEmpty())
    }
}
