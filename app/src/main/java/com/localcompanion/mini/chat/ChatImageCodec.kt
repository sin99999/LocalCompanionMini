package com.localcompanion.mini.chat

import java.util.Base64

object ChatImageCodec {
    fun jpegFromBase64(raw: String?): ByteArray? {
        val encoded = raw?.trim().orEmpty()
        if (encoded.isEmpty()) return null
        val bytes = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!ChatImageRules.isJpeg(bytes) || ChatImageRules.jpegTooLarge(bytes)) return null
        return bytes
    }

    fun base64FromJpeg(bytes: ByteArray?): String? {
        if (bytes == null || !ChatImageRules.isJpeg(bytes) || ChatImageRules.jpegTooLarge(bytes)) return null
        return Base64.getEncoder().encodeToString(bytes)
    }
}
