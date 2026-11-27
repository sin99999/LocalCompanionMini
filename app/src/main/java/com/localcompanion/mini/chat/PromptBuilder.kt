package com.localcompanion.mini.chat

/** Gemma 4 turn/channel markers. Not Gemma 3 `<start_of_turn>`. */
object PromptBuilder {
    /**
     * @param useReasoning true = leave the thought channel open so Gemma 4 thinks first.
     * false = close it empty (skip thinking). Default off: Pixel decode is slow.
     */
    fun build(
        system: String,
        history: List<ChatLine>,
        user: String,
        useReasoning: Boolean = false,
    ): String {
        val sb = StringBuilder()
        val sys = system.trim()
        // Gemma 4: <|think|> in the system turn arms thinking. Omit it to disarm.
        if (sys.isNotEmpty() || useReasoning) {
            sb.append("<|turn>system\n")
            if (useReasoning) {
                sb.append("<|think|>\n")
            }
            if (sys.isNotEmpty()) {
                sb.append(sys)
            }
            sb.append("<turn|>\n")
        }
        val keep = collapseTurns(history, user)
        for (line in keep) {
            if (line.role == "user") {
                userTurn(sb, line.content)
            } else {
                // History must not carry prior thoughts / ghost planning.
                modelTurn(sb, ReplySanitizer.clean(line.content))
            }
        }
        sb.append("<|turn>model\n")
        if (useReasoning) {
            // Open thought; model fills it, then writes the reply after <channel|>.
            sb.append("<|channel>thought\n")
        } else {
            // Empty thought block: official "thinking off" form for Gemma 4 IT.
            sb.append("<|channel>thought\n<channel|>")
        }
        return sb.toString()
    }

    // Same role in a row (timeout after user, then retry) -> one turn.
    // Gemma 4 still tokenizes two <|turn>user blocks, but E2B often answers
    // only the last one ("何がもう一回か").
    internal fun collapseTurns(history: List<ChatLine>, user: String): List<ChatLine> {
        val raw = ArrayList<ChatLine>()
        for (line in history.takeLast(12)) {
            val text = line.content.trim()
            if (text.isEmpty()) continue
            val role = if (line.role == "user") "user" else "assistant"
            appendMerged(raw, role, text)
        }
        val current = user.trim()
        if (current.isNotEmpty()) {
            appendMerged(raw, "user", current)
        }
        return raw
    }

    private fun appendMerged(out: ArrayList<ChatLine>, role: String, text: String) {
        if (out.isNotEmpty() && out.last().role == role) {
            val prev = out.removeAt(out.lastIndex)
            out.add(ChatLine(role, prev.content + "\n" + text))
            return
        }
        out.add(ChatLine(role, text))
    }

    private fun userTurn(sb: StringBuilder, text: String) {
        sb.append("<|turn>user\n")
        sb.append(text)
        sb.append("<turn|>\n")
    }

    private fun modelTurn(sb: StringBuilder, text: String) {
        sb.append("<|turn>model\n")
        sb.append(text)
        sb.append("<turn|>\n")
    }
}
