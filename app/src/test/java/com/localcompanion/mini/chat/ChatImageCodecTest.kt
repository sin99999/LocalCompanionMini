package com.localcompanion.mini.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class ChatImageCodecTest {
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x01, 0x02)

    @Test
    fun readsJpegBytesFromBase64() {
        val encoded = Base64.getEncoder().encodeToString(jpeg)
        assertArrayEquals(jpeg, ChatImageCodec.jpegFromBase64(encoded))
    }

    @Test
    fun rejectsBlankBrokenAndNonJpeg() {
        assertNull(ChatImageCodec.jpegFromBase64(null))
        assertNull(ChatImageCodec.jpegFromBase64("   "))
        assertNull(ChatImageCodec.jpegFromBase64("%%%"))
        val png = Base64.getEncoder().encodeToString(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        assertNull(ChatImageCodec.jpegFromBase64(png))
    }

    @Test
    fun rejectsJpegOverTheByteCap() {
        val huge = ByteArray(ChatImageRules.MAX_JPEG_BYTES + 1)
        huge[0] = 0xFF.toByte()
        huge[1] = 0xD8.toByte()
        huge[2] = 0xFF.toByte()
        val encoded = Base64.getEncoder().encodeToString(huge)
        assertNull(ChatImageCodec.jpegFromBase64(encoded))
    }
}
