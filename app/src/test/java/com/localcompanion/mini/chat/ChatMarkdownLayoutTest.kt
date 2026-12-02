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
    fun letterChoices_eachStartOnTheirOwnLine() {
        val raw = "案内。【今日の選択肢】A. 深掘り B. 創作 C. 短文---教えて。"
        val once = ChatMarkdownLayout.normalize(raw)
        assertEquals(once, ChatMarkdownLayout.normalize(once))
        val blocks = ChatBlocks.parse(raw)
        assertEquals("案内。", (blocks[0] as ChatBlock.Prose).text)
        assertEquals("今日の選択肢", (blocks[1] as ChatBlock.Heading).text)
        val choices = blocks[2] as ChatBlock.ChoiceList
        assertEquals(listOf("A.", "B.", "C."), choices.items.map { it.marker })
        assertEquals(listOf("深掘り", "創作", "短文"), choices.items.map { it.text })
        assertTrue(blocks[3] is ChatBlock.Rule)
        assertEquals("教えて。", (blocks[4] as ChatBlock.Prose).text)
    }

    @Test
    fun numberedGreekAndCircledChoices_keepTheMarker() {
        val raw = "手順。1. 朝 2. 昼 3. 夜。倍率は1.5倍。α. 赤 β. 青 γ. 緑。①先②後（A）左（B）右。Ⅰ. 春 Ⅱ. 夏"
        val items = ChatBlocks.parse(raw).filterIsInstance<ChatBlock.ChoiceList>().single().items
        assertEquals(
            listOf("1.", "2.", "3.", "α.", "β.", "γ.", "①", "②", "（A）", "（B）", "Ⅰ.", "Ⅱ."),
            items.map { it.marker },
        )
        assertEquals(listOf("朝", "昼"), items.take(2).map { it.text })
        assertTrue(items[2].text.contains("1.5倍"))
        assertEquals(listOf("赤", "青", "緑。"), items.slice(3..5).map { it.text })
        assertEquals(listOf("先", "後", "左", "右。"), items.slice(6..9).map { it.text })
        assertEquals(listOf("春", "夏"), items.takeLast(2).map { it.text })
        val paren = ChatBlocks.parse("1) 朝 2) 昼").filterIsInstance<ChatBlock.ChoiceList>().single()
        assertEquals(listOf("1)", "2)"), paren.items.map { it.marker })
        val wide = ChatBlocks.parse("１．朝 ２．昼").filterIsInstance<ChatBlock.ChoiceList>().single()
        assertEquals(listOf("１．", "２．"), wide.items.map { it.marker })
    }

    @Test
    fun photoChoices_splitEvenWithEmojiParenAndColon() {
        val raw = "今日はどの知識を探求したいかな？--\n" +
            "🔍 【今日の選択肢】A. 深層解析🔬:枝豆の成分について掘り下げてみよう！📚（知的好奇心バースト）B. 架空の世界創造🌍:「もし〜だったら？」という設定で遊ぶ？（カオス/クリエイティブモード）C. 短文での論理対決⚔:軽快な心理戦で頭をリフレッシュ？（コンパクトモード）"
        val blocks = ChatBlocks.parse(raw)
        val choices = blocks.filterIsInstance<ChatBlock.ChoiceList>().single().items
        assertEquals(listOf("A.", "B.", "C."), choices.map { it.marker })
        assertTrue(choices[0].text.startsWith("深層解析"))
        assertTrue(choices[1].text.startsWith("架空の世界創造"))
        assertTrue(choices[2].text.startsWith("短文での論理対決"))
        assertTrue(blocks.any { it is ChatBlock.Rule })
        val prose = blocks.filterIsInstance<ChatBlock.Prose>().joinToString("") { it.text }
        assertFalse(prose.contains("--"))
        val ruled = ChatBlocks.parse("前の文──続きの文")
        assertTrue(ruled.any { it is ChatBlock.Rule })
        val ruledProse = ruled.filterIsInstance<ChatBlock.Prose>().joinToString("") { it.text }
        assertFalse(ruledProse.contains("─"))
        assertTrue(ruledProse.contains("前の文"))
        assertTrue(ruledProse.contains("続きの文"))
    }

    @Test
    fun abbreviationAndDecimal_stayInTheSentence() {
        val blocks = ChatBlocks.parse("略称はU.S.A.です。約1.5倍だよ。")
        val prose = blocks.filterIsInstance<ChatBlock.Prose>().single()
        assertEquals("略称はU.S.A.です。約1.5倍だよ。", prose.text)
        assertTrue(blocks.none { it is ChatBlock.ChoiceList })
    }

    @Test
    fun headingAndQuote_dropTheMarks() {
        val blocks = ChatBlocks.parse("## 今日\n> 引用です\n本文です。")
        assertEquals("今日", (blocks[0] as ChatBlock.Heading).text)
        assertEquals(listOf("引用です"), (blocks[1] as ChatBlock.Quote).lines)
        assertEquals("本文です。", (blocks[2] as ChatBlock.Prose).text)
    }
}
