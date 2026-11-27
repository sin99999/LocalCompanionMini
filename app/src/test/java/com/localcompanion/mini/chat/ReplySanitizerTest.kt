package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplySanitizerTest {
    @Test
    fun japanesePlanning_keepsOnlyFinalGreeting() {
        val raw = """
            ユーザーは「こんにちは」と挨拶を返している。
            会話の相手として、短く返答する。
            「こんにちは」に「こんにちは」と返すのが適切。
            短く簡潔にする。<channel|>こんにちは。
            <channel|><channel|><channel|>
        """.trimIndent()
        assertEquals("こんにちは。", ReplySanitizer.clean(raw))
    }

    @Test
    fun thinkingProcess_keepsOnlyFinalGreeting() {
        val raw = """
            ThinkingProcess:
            1. **Analyze the Request:** The user has sent "こんにちは".
            5. **Final Output Generation:** こんにちは。
            (This is short, friendly, and directly addresses the input)<channel|>こんにちは。
        """.trimIndent()
        val out = ReplySanitizer.clean(raw)
        assertEquals("こんにちは。", out)
        assertFalse(out.contains("ThinkingProcess"))
        assertFalse(out.contains("Analyze"))
    }

    @Test
    fun thoughtChannel_isDropped() {
        val raw = "<|channel>thought\n長い考え\n<channel|>やあ。"
        assertEquals("やあ。", ReplySanitizer.clean(raw))
    }

    @Test
    fun plainReply_passesThrough() {
        assertEquals("元気だよ。", ReplySanitizer.clean("元気だよ。"))
    }

    @Test
    fun orphanTags_areRemoved() {
        val out = ReplySanitizer.clean("こんにちは。<channel|><channel|>")
        assertEquals("こんにちは。", out)
        assertFalse(out.contains("channel"))
    }

    @Test
    fun clean_doesNotLeaveAngleChannelMarkup() {
        val out = ReplySanitizer.clean("<|channel>thought\nx<channel|>はい。")
        assertEquals("はい。", out)
        assertFalse(out.contains("<|"))
        assertFalse(out.contains("<channel"))
    }

    @Test
    fun planningOnly_longEssayRequest_returnsEmpty() {
        val raw = """
            ユーザーは「長い文章を書いて」とリクエストしています。
            アカリ（明るい案内役）として、相手に対して絵文字を交えながら、少し長めの文章を作成する必要があります。
            単なる返事ではなく、会話を広げるような内容が良いでしょう。

            構成案:
            1. リクエストへの反応（わかった、了解）
            2. 明るいトーンで、何について話した
        """.trimIndent()
        assertEquals("", ReplySanitizer.clean(raw))
        assertTrue(ReplySanitizer.seemsLikePlanning(raw))
    }

    @Test
    fun planningThenRealReply_keepsReplyParagraph() {
        val raw = """
            ユーザーは「長い文章を書いて」とリクエストしています。
            構成案:
            1. 反応
            2. 本題

            うわ～♪ せっかくなので、ちょっと長めに書くね！
            今日あったこととか、好きな話とか、いっぱい詰め込んだよ～♪
        """.trimIndent()
        val out = ReplySanitizer.clean(raw)
        assertTrue(out.contains("うわ～"))
        assertTrue(out.contains("詰め込んだ"))
        assertFalse(out.contains("ユーザーは"))
        assertFalse(out.contains("構成案"))
    }

    @Test
    fun draftLabelWithSlashAlternatives_keepsFirstReply() {
        val raw = "案：ええで、やるわ。 / そらそうやな。 / せやな。"
        assertEquals("ええで、やるわ。", ReplySanitizer.clean(raw))
        assertTrue(ReplySanitizer.seemsLikePlanning(raw))
    }

    @Test
    fun draftLabelOnly_stripsLabel() {
        assertEquals("すぐ作るわ！", ReplySanitizer.clean("案：すぐ作るわ！"))
    }

    @Test
    fun slashWithoutDraftLabel_passesThrough() {
        assertEquals("味噌 / 醤油どっち？", ReplySanitizer.clean("味噌 / 醤油どっち？"))
    }
}
