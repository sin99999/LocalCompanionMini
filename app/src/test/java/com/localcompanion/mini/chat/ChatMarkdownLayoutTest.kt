package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownLayoutTest {
    @Test
    fun bullets_eachStartOnANewLine() {
        val raw = "まとめました。*お話し相手*情報の整理*プログラミング"
        val out = ChatMarkdownLayout.normalize(raw)
        assertTrue(out.contains("まとめました。\n* お話し相手\n* 情報の整理\n* プログラミング"))
    }

    @Test
    fun bold_staysOnTheSameLine() {
        assertEquals("これは**太字**です。", ChatMarkdownLayout.normalize("これは**太字**です。"))
    }

    @Test
    fun tableRows_splitAndLeaveTheIntroAbove() {
        val raw = "表です！|機能名|レベル|場面||---|---|---||雑談|★|暇|"
        val out = ChatMarkdownLayout.normalize(raw)
        assertTrue(out.contains("表です！\n|機能名|レベル|場面|\n|---|---|---|\n|雑談|★|暇|"))
        assertFalse(out.contains("||"))
    }

    @Test
    fun proseNewlines_stay() {
        assertEquals("こんにちは。\n今日は晴れです。", ChatMarkdownLayout.normalize("こんにちは。\n今日は晴れです。"))
    }

    @Test
    fun dashItems_eachStartOnANewLine() {
        val out = ChatMarkdownLayout.normalize("候補です。- 朝- 夜")
        assertTrue(out.contains("候補です。\n- 朝\n- 夜"))
    }

    @Test
    fun secondPass_doesNotSplitAgain() {
        val once = ChatMarkdownLayout.normalize("まとめました。*お話し相手*情報の整理")
        assertEquals(once, ChatMarkdownLayout.normalize(once))
    }
}
