package com.localcompanion.mini.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

object ChatImagePrep {
    fun jpegBase64(context: Context, uri: Uri): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sample = ChatImageRules.sampleSize(bounds.outWidth, bounds.outHeight, ChatImageRules.MAX_SIDE)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val fitted = fit(decoded, ChatImageRules.MAX_SIDE)
        if (fitted !== decoded) decoded.recycle()

        val jpeg = compress(fitted) ?: return null
        fitted.recycle()
        if (!ChatImageRules.isJpeg(jpeg) || ChatImageRules.jpegTooLarge(jpeg)) return null
        return Base64.encodeToString(jpeg, Base64.NO_WRAP)
    }

    private fun fit(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val scale = maxSide.toFloat() / longest.toFloat()
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun compress(bitmap: Bitmap): ByteArray? {
        var quality = 80
        while (quality >= 40) {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) return null
            val bytes = out.toByteArray()
            if (bytes.size <= ChatImageRules.MAX_JPEG_BYTES) return bytes
            quality -= 10
        }
        return null
    }
}
