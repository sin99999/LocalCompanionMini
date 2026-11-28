package com.localcompanion.mini.speech

/**
 * 返事の本文が伸びるたびに、読み上げてよい文だけを取り出す。
 * まだ句点のない末尾は、次の追記か終了まで持っておく。
 */
class SpeechCursor(
    maxChunkChars: Int,
    maxTotalChars: Int,
) {
    val maxChunkChars: Int = maxChunkChars.coerceAtLeast(1)
    val maxTotalChars: Int = maxTotalChars.coerceAtLeast(1)

    private var clean: String = ""
    private var emitted: Int = 0
    private var spokenChars: Int = 0
    private var closed: Boolean = false

    fun push(replySoFar: String?, flush: Boolean): List<String> {
        if (closed) return emptyList()
        align(cleanForSpeech(replySoFar ?: ""))
        return take(flush)
    }

    private fun align(cleaned: String) {
        val spoken = if (emitted <= clean.length) clean.substring(0, emitted) else clean
        if (cleaned.startsWith(spoken)) {
            clean = cleaned
            return
        }
        if (spoken.isNotEmpty()) {
            val at = cleaned.indexOf(spoken)
            if (at >= 0) {
                clean = cleaned
                emitted = at + spoken.length
                return
            }
        }
        clean = cleaned
        emitted = cleaned.length
    }

    private fun take(flush: Boolean): List<String> {
        val list = ArrayList<String>()
        while (!closed && emitted < clean.length && spokenChars < maxTotalChars) {
            val pending = clean.substring(emitted)
            val budget = maxTotalChars - spokenChars
            val windowLen = minOf(pending.length, minOf(maxChunkChars, budget))
            if (windowLen <= 0) break

            val window = pending.substring(0, windowLen)
            val atEnd = windowLen == pending.length
            val sentence = firstSentenceEnd(window, flush && atEnd)
            val take = when {
                sentence >= 0 -> sentence + 1
                flush && atEnd -> windowLen
                pending.length >= maxChunkChars && windowLen >= maxChunkChars -> maxChunkChars
                windowLen == budget && pending.length >= budget -> windowLen
                else -> 0
            }
            if (take <= 0) break

            var piece = pending.substring(0, take).trim()
            emitted += take
            while (emitted < clean.length && clean[emitted].isWhitespace()) {
                emitted++
            }
            if (!hasSpeech(piece)) continue

            if (piece.length > budget) {
                piece = piece.substring(0, budget)
                closed = true
            }
            spokenChars += piece.length
            list.add(piece)
            if (spokenChars >= maxTotalChars) closed = true
        }
        return list
    }

    private fun cleanForSpeech(text: String): String {
        val cut = dropUnclosedFence(text)
        return cleanSpeakText(cut)
    }

    companion object {
        private val closedFence = Regex("```[\\s\\S]*?```")
        private val inlineCode = Regex("`[^`]+`")
        private val marks = Regex("\\*\\*|__|\\*|_|#+\\s*")
        private val image = Regex("!\\[[^\\]]*\\]\\([^)]*\\)")
        private val link = Regex("\\[[^\\]]*\\]\\([^)]*\\)")
        private val tag = Regex("<[^>]+>")
        private val symbols = Regex("[\\p{So}\\p{Sk}]")
        private val spaces = Regex("\\s+")

        fun cleanSpeakText(text: String): String {
            if (text.isBlank()) return ""
            var t = text.replace("\r\n", "\n")
            t = closedFence.replace(t, " ")
            t = inlineCode.replace(t, " ")
            t = marks.replace(t, "")
            t = image.replace(t, " ")
            t = link.replace(t, " ")
            t = tag.replace(t, " ")
            t = symbols.replace(t, " ")
            return spaces.replace(t, " ").trim()
        }

        private fun dropUnclosedFence(text: String): String {
            var opens = 0
            var lastOpen = -1
            var i = 0
            while (i + 2 < text.length) {
                if (text[i] == '`' && text[i + 1] == '`' && text[i + 2] == '`') {
                    if (opens % 2 == 0) lastOpen = i
                    opens++
                    i += 2
                }
                i++
            }
            if (opens % 2 == 1 && lastOpen >= 0) return text.substring(0, lastOpen)
            return text
        }

        private fun firstSentenceEnd(window: String, allowTrailingDigitDot: Boolean): Int {
            for (i in window.indices) {
                val ch = window[i]
                if (ch == '。' || ch == '！' || ch == '？' || ch == '!' || ch == '?') return i
                if (ch != '.') continue
                val digitBefore = i > 0 && window[i - 1].isDigit()
                val digitAfter = i + 1 < window.length && window[i + 1].isDigit()
                if (digitBefore && digitAfter) continue
                if (digitBefore && i + 1 >= window.length && !allowTrailingDigitDot) continue
                return i
            }
            return -1
        }

        private fun hasSpeech(text: String): Boolean {
            return text.any { it.isLetterOrDigit() }
        }
    }
}
