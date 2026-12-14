package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatImageRulesTest {
    @Test
    fun jpegMagicAndSampleSize() {
        assertTrue(ChatImageRules.isJpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x01)))
        assertFalse(ChatImageRules.isJpeg(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertFalse(ChatImageRules.jpegTooLarge(ByteArray(ChatImageRules.MAX_JPEG_BYTES)))
        assertTrue(ChatImageRules.jpegTooLarge(ByteArray(ChatImageRules.MAX_JPEG_BYTES + 1)))
        assertEquals(1, ChatImageRules.sampleSize(1280, 720, 1280))
        assertEquals(2, ChatImageRules.sampleSize(2560, 1440, 1280))
        assertEquals(4, ChatImageRules.sampleSize(5120, 2880, 1280))
    }
}
