package com.localcompanion.mini.chat

/**
 * Drops Gemma 4 thought channels, channel tags, and "ghost" planning text
 * so only the user-facing reply is shown and stored.
 */
object ReplySanitizer {
    private val thoughtBlock =
        Regex("""<\|channel>thought\s*.*?<channel\|>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val channelOpen = Regex("""<\|channel>[^\n<]*""")
    private val channelClose = Regex("""<channel\|>""")
    private val channelBare = Regex("""</?channel\|?>""")
    private val draftLabel = Regex("""(^|\n)\s*案[：:]""")
    private val slashAlt = Regex("""\s*[／/]\s*""")

    fun clean(raw: String): String {
        if (raw.isBlank()) return ""
        var s = thoughtBlock.replace(raw, "")

        // Ghost planning often ends with <channel|>reply. Prefer the reply side.
        val close = s.indexOf("<channel|>")
        if (close >= 0) {
            val after = stripTags(s.substring(close + "<channel|>".length)).trim()
            s = if (after.isNotEmpty()) after else stripTags(s.substring(0, close))
        } else {
            s = stripTags(s)
        }

        s = s.trim()
        if (seemsLikePlanning(s)) {
            s = extractFinalReply(s)
        }
        s = pickLabeledDraft(s).trim()
        // Still planning-only (no real reply yet) -> empty, do not show/save.
        if (s.isEmpty() || seemsLikePlanning(s) || isMetaLine(s)) {
            return ""
        }
        return s
    }

    /** True when the model is drafting a plan instead of speaking to the user. */
    fun seemsLikePlanning(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return lower.contains("thinkingprocess") ||
            text.contains("ユーザーは") ||
            text.contains("会話の相手として") ||
            text.contains("構成案") ||
            hasDraftLabel(text) ||
            text.contains("リクエストして") ||
            text.contains("必要があります") ||
            text.contains("作成する必要") ||
            text.contains("単なる返事") ||
            lower.contains("analyze the") ||
            lower.contains("final output") ||
            text.contains("短く簡潔") ||
            text.contains("短く返答")
    }

    private fun stripTags(s: String): String =
        channelBare.replace(channelClose.replace(channelOpen.replace(s, ""), ""), "")

    private fun extractFinalReply(s: String): String {
        val fromFinal = Regex(
            """Final Output[^:：]*[:：]\s*(.+)""",
            RegexOption.IGNORE_CASE,
        ).find(s)?.groupValues?.getOrNull(1)?.let { stripTags(it).trim() }
        if (!fromFinal.isNullOrBlank() && !isMetaLine(fromFinal) && !seemsLikePlanning(fromFinal)) {
            return fromFinal.lineSequence().first().trim()
        }

        // Planning paragraphs, then the real reply after a blank line.
        val paras = s.split(Regex("""\n\s*\n"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (paras.size >= 2) {
            for (p in paras.asReversed()) {
                if (!seemsLikePlanning(p) && !p.lineSequence().all { line ->
                        val t = line.trim()
                        t.isEmpty() || isMetaLine(t)
                    }
                ) {
                    return p
                }
            }
        }

        val lines = s.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        for (line in lines.asReversed()) {
            val candidate = pickLabeledDraft(line)
            if (candidate.isNotEmpty() && !isMetaLine(candidate) && !seemsLikePlanning(candidate)) {
                return candidate
            }
        }

        val sentences = s.split('。')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        for (sentence in sentences.asReversed()) {
            if (!isMetaLine(sentence) && !seemsLikePlanning(sentence)) {
                return "$sentence。"
            }
        }
        return ""
    }

    private fun isMetaLine(line: String): Boolean {
        val lower = line.lowercase()
        return lower.startsWith("thinkingprocess") ||
            line.contains("ユーザーは") ||
            line.contains("会話の相手として") ||
            line.contains("構成案") ||
            hasDraftLabel(line) ||
            line.contains("リクエストして") ||
            line.contains("必要があります") ||
            lower.contains("analyze") ||
            lower.contains("formulate") ||
            lower.contains("determine") ||
            lower.contains("persona") ||
            lower.contains("constraint") ||
            lower.contains("final output") ||
            line.contains("適切") ||
            line.contains("短く簡潔") ||
            line.contains("短く返答") ||
            line.startsWith("**") ||
            Regex("""^\d+\.\s*""").containsMatchIn(line) ||
            (line.startsWith("(") && lower.contains("short"))
    }

    private fun hasDraftLabel(text: String): Boolean =
        draftLabel.containsMatchIn(text)

    /** "案：A / B / C" -> first spoken line. Leaves "味噌 / 醤油" alone. */
    private fun pickLabeledDraft(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || !hasDraftLabel(trimmed)) return trimmed
        val line = trimmed.lineSequence().map { it.trim() }.firstOrNull { hasDraftLabel(it) }
            ?: return trimmed
        val body = when {
            line.startsWith("案：") -> line.removePrefix("案：").trim()
            line.startsWith("案:") -> line.removePrefix("案:").trim()
            else -> line.substringAfter('：').substringAfter(':').trim().ifEmpty { line }
        }
        val parts = body.split(slashAlt).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 2) return parts.first()
        return body
    }
}
