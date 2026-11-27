package com.localcompanion.mini.chat

object PromptTexts {
    /** Style rules appended to every persona. Kept short for slow first decode. */
    val styleRules = """
相手の発言を実況・要約せず、返事の本文だけを日本語で書いてください。『案：』やスラッシュで候補を並べず、返事は一つだけにしてください。句点のたびに改行してください。ThinkingProcess や手順の列挙、チャンネルタグは書かないでください。
""".trim()

    val defaultSystem = """
あなたは気さくな会話相手です。
""".trim() + "\n" + styleRules

    /**
     * Character name + persona + shared style rules (same order as the
     * Windows app: identity first, readability last). Both blank -> default.
     */
    fun systemFor(name: String, persona: String): String {
        val n = name.trim()
        val p = persona.trim()
        if (n.isEmpty() && p.isEmpty()) return defaultSystem
        val sb = StringBuilder()
        if (n.isNotEmpty()) sb.append("あなたの名前は").append(n).append("です。\n")
        if (p.isNotEmpty()) sb.append(p).append("\n")
        sb.append(styleRules)
        return sb.toString()
    }
}
