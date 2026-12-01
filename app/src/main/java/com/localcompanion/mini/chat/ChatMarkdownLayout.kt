package com.localcompanion.mini.chat

/**
 * 改行なしで返った箇条書きと表を、表示のときだけ行に分ける。
 * 保存した本文と読み上げの原文は変えない。
 */
object ChatMarkdownLayout {
    private val mergedTableRows = Regex("\\|\\s*\\|")
    private val brTag = Regex("""[<\uFF1C]br\s*/?[>\uFF1E]""", RegexOption.IGNORE_CASE)
    private val closeTag = Regex("""[<\uFF1C]/[^>\n\uFF1E\u3009]+[>\uFF1E\u3009]""")
    private val openLabel = Regex("""[<\uFF1C\u3008]([^\s>/!\uFF1E\u3009][^>\n\uFF1E\u3009]{0,16})[>\uFF1E\u3009]""")
    private val beforeBracket = Regex("""(?<=\S)【""")
    private val inlineDotItem = Regex("""(?<=\S)[・･·•](?=[A-ZＡ-Ｚ0-9])""")
    private val markOnlyLine = Regex("""[*#]+""")
    private val trailingMarksAfterBracket = Regex("""】\s*[*#]+\s*$""")
    private val inlineBullet = Regex("(?<!\\*)\\*(?!\\*)(?=[^\\s*\\n【])")
    private val inlineHeading = Regex("(?<!\\n)(#{1,6})(?=\\s*\\S)")
    private val inlineDash = Regex("(?<!\\n)(?<![0-9])-\\s+(?=\\S)")
    private val extraBlankLines = Regex("\n{3,}")

    fun normalize(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        t = t.replace('＃', '#').replace('＊', '*')
        t = brTag.replace(t, "\n")
        t = closeTag.replace(t, "")
        t = openLabel.replace(t, "\n$1\n")
        t = beforeBracket.replace(t, "\n【")
        t = inlineDotItem.replace(t, "\n・")
        if (t.count { it == '|' } >= 4) {
            t = mergedTableRows.replace(t, "|\n|")
        }
        t = breakBeforeInlineTable(t)
        t = inlineHeading.replace(t, "\n$1")
        t = inlineBullet.replace(t, "\n* ")
        t = breakDashBullets(t)
        t = t.split('\n').joinToString("\n") { tidyLine(it) }
        t = extraBlankLines.replace(t, "\n\n")
        return t.trim()
    }

    private fun tidyLine(line: String): String {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || markOnlyLine.matches(trimmed)) return ""
        return trailingMarksAfterBracket.replace(line, "】")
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
