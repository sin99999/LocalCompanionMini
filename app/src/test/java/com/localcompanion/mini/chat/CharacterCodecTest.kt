package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterCodecTest {
    @Test
    fun roundTrip_keepsEmojiNewlinesQuotes() {
        val src = listOf(
            CharacterDef("a1", "アカリ", "明るくて優しい。\n「よろしくね♪」と言う。絵文字も使う。"),
            CharacterDef("b2", "ミナト", "落ち着いた案内役 \"quote\" \\backslash\\"),
        )
        val decoded = CharacterCodec.decode(CharacterCodec.encode(src))
        assertEquals(src, decoded)
    }

    @Test
    fun decode_garbage_returnsEmpty() {
        assertTrue(CharacterCodec.decode("not json at all").isEmpty())
        assertTrue(CharacterCodec.decode("{\"broken\":true}").isEmpty())
        assertTrue(CharacterCodec.decode("").isEmpty())
    }

    @Test
    fun decode_skipsEntriesWithoutIdOrName() {
        val json = """[{"id":"","name":"x","persona":""},{"id":"ok","name":"","persona":""},{"id":"z9","name":"ユウ","persona":"素直"}]"""
        val decoded = CharacterCodec.decode(json)
        assertEquals(1, decoded.size)
        assertEquals("z9", decoded[0].id)
    }
}
