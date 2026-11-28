package com.localcompanion.mini.chat

/**
 * 改行なしで返った箇条書きと表を、表示のときだけ行に分ける。
 * 保存した本文と読み上げの原文は変えない。
 */
object ChatMarkdownLayout {
    private val mergedTableRows = Regex("\\|\\s*\\|")
    private val inlineBullet = Regex("(?<!\\*)\\*(?!\\*)(?=[^\\s*\\n【])")
    private val inlineHeading = Regex("(?<!\\n)(#{1,6})(?=\\s+\\S)")
    private val inlineDash = Regex("(?<!\\n)(?<![0-9])-\\s+(?=\\S)")
    private val extraBlankLines = Regex("\n{3,}")

    fun normalize(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        if (t.count { it == '|' } >= 4) {
            t = mergedTableRows.replace(t, "|\n|")
        }
        t = breakBeforeInlineTable(t)
        t = inlineHeading.replace(t, "\n$1")
        t = inlineBullet.replace(t, "\n* ")
        t = breakDashBullets(t)
        t = extraBlankLines.replace(t, "\n\n")
        return t.trim()
    }

    private fun breakBeforeInlineTable(text: String): String {
        return text.split('\n').joinToString("\n") { line ->
            val pipe = line.indexOf('|')
            if (pipe <= 0) return@joinToString line
            val rest = line.substring(pipe)
            if (rest.count { it == '|' } < 2) line
            else line.substring(0, pipe).trimEnd() + "\n" + rest
        }
    }

    private fun breakDashBullets(text: String): String {
        return text.split('\n').joinToString("\n") { line ->
            if (line.contains('|')) line else inlineDash.replace(line, "\n- ")
        }
    }
}
