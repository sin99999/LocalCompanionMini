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

    @Test
    fun blocks_hideMarkersAndStackTheTable() {
        val blocks = ChatBlocks.parse("まとめました。*お話し相手*情報の整理")
        val list = blocks.filterIsInstance<ChatBlock.BulletList>().single()
        assertEquals(listOf("お話し相手", "情報の整理"), list.items)

        val table = ChatBlocks.parse("表です！|機能名|レベル|場面||---|---|---||雑談|★|暇|")
            .filterIsInstance<ChatBlock.Table>()
            .single()
        assertEquals(listOf("機能名", "レベル", "場面"), table.headers)
        assertEquals(listOf(listOf("雑談", "★", "暇")), table.rows)

        val runs = ChatBlocks.inlineRuns("これは**太字**と`コード`です。")
        assertEquals("これは", runs[0].text)
        assertTrue(runs[1].bold)
        assertEquals("太字", runs[1].text)
        assertTrue(runs[3].code)
        assertEquals("コード", runs[3].text)
        assertFalse(runs.joinToString("") { it.text }.contains("*"))
    }

    @Test
    fun htmlBreaksAndMarks_becomeSections() {
        val raw = "できるのだ。#### 2．予測不能カオス型<br>【テーマ：連想】<br>提示する。<魅力><br>**もう一つの世界**へ入る。<br>・A：じっくり考えたいとき<br>・B：爆発と発見"
        val blocks = ChatBlocks.parse(raw)
        val visible = blocks.joinToString("\n") { block ->
            when (block) {
                is ChatBlock.Prose -> block.text
                is ChatBlock.Heading -> block.text
                is ChatBlock.BulletList -> block.items.joinToString("\n")
                else -> ""
            }
        }
        assertFalse(visible.contains("####"))
        assertFalse(visible.contains("<"))
        assertFalse(visible.contains("br>"))
        assertEquals("2．予測不能カオス型", (blocks[1] as ChatBlock.Heading).text)
        assertEquals("テーマ：連想", blocks.filterIsInstance<ChatBlock.Heading>()[1].text)
        assertTrue(blocks.filterIsInstance<ChatBlock.Heading>().any { it.text == "魅力" })
        val items = blocks.filterIsInstance<ChatBlock.BulletList>().single().items
        assertEquals(listOf("A：じっくり考えたいとき", "B：爆発と発見"), items)
        val runs = ChatBlocks.inlineRuns(blocks.filterIsInstance<ChatBlock.Prose>().last().text)
        assertTrue(runs.any { it.bold && it.text == "もう一つの世界" })
    }

    @Test
    fun fullwidthMarksAndLooseStars_leaveTheWords() {
        val raw = "前。＜魅力＞続く。＃＃＃ 3．体験型\n**\n【テーマ：対話】**\n本文。\n**究極の選択 ***どれ？\n・A：考える・B：進む"
        val blocks = ChatBlocks.parse(raw)
        val visible = blocks.joinToString("\n") { block ->
            when (block) {
                is ChatBlock.Prose -> ChatBlocks.inlineRuns(block.text).joinToString("") { it.text }
                is ChatBlock.Heading -> ChatBlocks.inlineRuns(block.text).joinToString("") { it.text }
                is ChatBlock.BulletList -> block.items.joinToString("\n")
                else -> ""
            }
        }
        assertFalse(visible.contains("#"))
        assertFalse(visible.contains("*"))
        assertFalse(visible.contains("<"))
        assertFalse(visible.contains("＜"))
        assertFalse(visible.contains("＃"))
        assertFalse(visible.contains("＊"))
        val headings = blocks.filterIsInstance<ChatBlock.Heading>().map { it.text }
        assertEquals(listOf("魅力", "3．体験型", "テーマ：対話"), headings)
        val items = blocks.filterIsInstance<ChatBlock.BulletList>().single().items
        assertEquals(listOf("A：考える", "B：進む"), items)
        assertTrue(visible.contains("究極の選択"))
        assertTrue(visible.contains("どれ？"))
    }

    @Test
    fun headingAndQuote_dropTheMarks() {
        val blocks = ChatBlocks.parse("## 今日\n> 引用です\n本文です。")
        assertEquals("今日", (blocks[0] as ChatBlock.Heading).text)
        assertEquals(listOf("引用です"), (blocks[1] as ChatBlock.Quote).lines)
        assertEquals("本文です。", (blocks[2] as ChatBlock.Prose).text)
    }
}
