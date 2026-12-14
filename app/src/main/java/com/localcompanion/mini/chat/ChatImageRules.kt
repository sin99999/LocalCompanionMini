package com.localcompanion.mini.chat

object ChatImageRules {
    const val MAX_SIDE = 1280
    const val MAX_JPEG_BYTES = 900 * 1024

    fun isJpeg(bytes: ByteArray): Boolean =
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

    fun jpegTooLarge(bytes: ByteArray): Boolean = bytes.size > MAX_JPEG_BYTES

    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= maxSide || h / 2 >= maxSide) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }
}
