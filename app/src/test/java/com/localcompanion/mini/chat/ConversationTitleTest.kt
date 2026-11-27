package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTitleTest {
    @Test
    fun empty_usesNewLabel() {
        assertEquals(ConversationTitle.NEW, ConversationTitle.fromUserText("  "))
    }

    @Test
    fun newlines_becomeSpaces() {
        assertEquals("こんにちは 世界", ConversationTitle.fromUserText("こんにちは\n世界"))
    }

    @Test
    fun long_isCut() {
        val t = ConversationTitle.fromUserText("あ".repeat(40))
        assertEquals(33, t.length)
        assertTrue(t.endsWith("…"))
    }

    @Test
    fun newAndMigrated_needFill() {
        assertTrue(ConversationTitle.needsFill(ConversationTitle.NEW))
        assertTrue(ConversationTitle.needsFill(ConversationTitle.MIGRATED))
        assertFalse(ConversationTitle.needsFill("昨日の話"))
    }

    @Test
    fun emptyUntitled_canReuseAsNew() {
        assertTrue(ConversationTitle.reuseAsNew(ConversationTitle.NEW, 0))
        assertFalse(ConversationTitle.reuseAsNew(ConversationTitle.NEW, 1))
        assertFalse(ConversationTitle.reuseAsNew("昨日の話", 0))
    }
}
