package com.localcompanion.mini.chat

/**
 * 改行なしで返った箇条書きと表を、表示のときだけ行に分ける。
 * 保存した本文と読み上げの原文は変えない。
 */
private const val CHOICE_MARK =
    """[A-Z\uFF21-\uFF3A][.．)）:：](?=\s*(?![A-Za-z0-9])\S)""" +
        """|[\u0391-\u03A9\u03B1-\u03C9][.．)）:：](?=\s*\S)""" +
        """|[0-9\uFF10-\uFF19]{1,2}[.．](?!\s*[0-9\uFF10-\uFF19])(?=\s*\S)""" +
        """|[0-9\uFF10-\uFF19]{1,2}[)）:：](?=\s*\S)""" +
        """|[\u2460-\u2473\u2776-\u277F](?=\s*\S)""" +
        """|[（(](?:[A-Z\uFF21-\uFF3A]|[0-9\uFF10-\uFF19]{1,2}|[\u0391-\u03A9\u03B1-\u03C9])[）)](?=\s*\S)""" +
        """|[\u2160-\u216B\u2170-\u217B][.．)）:：](?=\s*\S)"""

object ChatMarkdownLayout {
    private val mergedTableRows = Regex("\\|\\s*\\|")
    private val brTag = Regex("""[<\uFF1C]br\s*/?[>\uFF1E]""", RegexOption.IGNORE_CASE)
    private val closeTag = Regex("""[<\uFF1C]/[^>\n\uFF1E\u3009]+[>\uFF1E\u3009]""")
    private val openLabel = Regex("""[<\uFF1C\u3008]([^\s>/!\uFF1E\u3009][^>\n\uFF1E\u3009]{0,16})[>\uFF1E\u3009]""")
    private val beforeBracket = Regex("""(?<=\S)【""")
    private val afterBracket = Regex("""】(?=\S)""")
    private val inlineDotItem = Regex("""(?<=\S)[・･·•](?=[A-ZＡ-Ｚ0-9])""")
    private val ruleRun = """(?:-{2,}|_{3,}|[─―—–‒]{1,})"""
    private val pureRule = Regex("""^$ruleRun$""")
    private val leadingRule = Regex("""^$ruleRun(?=\S)""")
    private val inlineRule = Regex("""(?<=[^\s|#])[ \t\u3000]*$ruleRun(?=\s*(?:\S|\z))""")
    private val inlineChoice = Regex(
        """(?<=\S)(?<![#・･·•*.．A-Za-z\uFF21-\uFF3A])[ \t\u3000]*($CHOICE_MARK)""",
    )
    private val choiceLine = Regex("""^\s*($CHOICE_MARK)\s*(\S.*)$""")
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
        t = afterBracket.replace(t, "】\n")
        t = inlineDotItem.replace(t, "\n・")
        if (t.count { it == '|' } >= 4) {
            t = mergedTableRows.replace(t, "|\n|")
        }
        t = breakBeforeInlineTable(t)
        t = inlineHeading.replace(t, "\n$1")
        t = inlineBullet.replace(t, "\n* ")
        t = breakDashBullets(t)
        t = breakInlineRules(t)
        t = breakInlineChoices(t)
        t = t.split('\n').joinToString("\n") { tidyLine(it) }
        t = extraBlankLines.replace(t, "\n\n")
        return t.trim()
    }

    fun choiceParts(line: String): Pair<String, String>? {
        val match = choiceLine.matchEntire(line) ?: return null
        return match.groupValues[1] to match.groupValues[2].trim()
    }

    private fun breakInlineRules(text: String): String {
        return mapPlainLines(text) { line ->
            if (pureRule.matches(line.trim())) return@mapPlainLines "---"
            val lead = leadingRule.replace(line) { "---\n" }
            inlineRule.replace(lead) { "\n---\n" }
        }
    }

    private fun breakInlineChoices(text: String): String {
        return mapPlainLines(text) { line ->
            if (line.trimStart().startsWith('#')) line
            else inlineChoice.replace(line) { "\n" + it.groupValues[1] }
        }
    }

    private fun mapPlainLines(text: String, map: (String) -> String): String {
        return text.split('\n').joinToString("\n") { line ->
            if (line.contains('|')) line else map(line)
        }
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
