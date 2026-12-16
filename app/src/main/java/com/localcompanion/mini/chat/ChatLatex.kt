package com.localcompanion.mini.chat

/**
 * 会話に出た LaTeX を、表示用の読みやすい文にする。
 * 保存した本文は変えない。TeX 本体は使わない。
 */
object ChatLatex {
    private val commandBrace = Regex("""\\(documentclass|usepackage|section\*?|begin|end|item|text|mathrm)\s*\{""")
    private val braceSpace = Regex("""\{\s*([^{}]*?)\s*\}""")
    private val displayMath = Regex("""\$\$([\s\S]+?)\$\$""")
    private val bracketMath = Regex("""\\\[([\s\S]+?)\\]""")
    private val inlineMath = Regex("""\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\]|\\\(([\s\S]+?)\\\)|(?<!\$)\$(?!\$)([^$\n]+?)\$(?!\$)""")
    private val textCommand = Regex("""\\(?:text|mathrm)\{([^}]*)\}""")
    private val frac = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val superScript = Regex("""\^(\{[^{}]+\}|[A-Za-z0-9])""")
    private val subScript = Regex("""_(\{[^{}]+\}|[A-Za-z0-9])""")
    private val letterOnly = Regex("""^[A-Za-z][A-Za-z0-9]*$""")
    private val documentBody = Regex("""\\begin\{document\}([\s\S]*?)\\end\{document\}""")
    private val preamble = Regex("""\\(?:documentclass|usepackage)\{[^}]*\}""")
    private val section = Regex("""\\section\*?\{([^}]*)\}""")
    private val item = Regex("""\\item\s+([^\n\\]+)""")
    private val env = Regex("""\\(?:begin|end)\{[^}]+\}""")

    fun isLanguage(language: String?): Boolean {
        if (language == null) return false
        return language.equals("latex", true) || language.equals("tex", true) || language.equals("math", true)
    }

    fun looksLikeBlock(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = repair(text)
        return t.contains("\\documentclass") ||
            t.contains("\\begin{document}") ||
            displayMath.containsMatchIn(t) ||
            bracketMath.containsMatchIn(t)
    }

    fun repair(text: String?): String {
        if (text.isNullOrBlank()) return ""
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        t = commandBrace.replace(t) { "\\" + it.groupValues[1] + "{" }
        t = braceSpace.replace(t) { "{" + it.groupValues[1] + "}" }
        return t.trim()
    }

    fun toPrettyBlock(text: String?): String {
        val repaired = repair(text)
        if (repaired.isEmpty()) return ""
        var body = repaired
        val doc = documentBody.find(body)
        if (doc != null) body = doc.groupValues[1]
        body = preamble.replace(body, "")
        val out = ArrayList<String>()
        var index = 0
        val pieces = Regex("""\\section\*?\{([^}]*)\}|\\item\s+([^\n\\]+)|\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\]""")
        for (match in pieces.findAll(body)) {
            if (match.range.first > index) appendProse(out, body.substring(index, match.range.first))
            when {
                match.groupValues[1].isNotEmpty() -> out.add(match.groupValues[1].trim())
                match.groupValues[2].isNotEmpty() -> out.add("・ " + prettyInline(match.groupValues[2].trim()))
                match.groupValues[3].isNotEmpty() -> out.add(toPrettyMath(match.groupValues[3]))
                match.groupValues[4].isNotEmpty() -> out.add(toPrettyMath(match.groupValues[4]))
            }
            index = match.range.last + 1
        }
        if (index < body.length) appendProse(out, body.substring(index))
        return out.joinToString("\n").trim()
    }

    fun prettyInline(text: String): String {
        if (text.isEmpty() || (!text.contains('$') && !text.contains('\\'))) return text
        val sb = StringBuilder()
        var index = 0
        var used = false
        for (match in inlineMath.findAll(text)) {
            val inner = firstGroup(match)
            if (!looksLikeMath(inner) && match.value.startsWith('$')) continue
            if (match.range.first > index) sb.append(text, index, match.range.first)
            sb.append(toPrettyMath(inner))
            index = match.range.last + 1
            used = true
        }
        if (!used) return text
        if (index < text.length) sb.append(text, index, text.length)
        return sb.toString()
    }

    fun toPrettyMath(expr: String?): String {
        if (expr.isNullOrBlank()) return ""
        var t = expr.trim()
        t = textCommand.replace(t) { it.groupValues[1] }
        t = t.replace("\\,", " ").replace("\\;", " ").replace("\\!", "")
        t = t.replace("\\left", "").replace("\\right", "")
        t = greekAndOps(t)
        t = frac.replace(t) { m -> toPrettyMath(m.groupValues[1]) + "/" + toPrettyMath(m.groupValues[2]) }
        t = superScript.replace(t) { m -> superscript(stripBraces(m.groupValues[1])) }
        t = subScript.replace(t) { m -> subscript(stripBraces(m.groupValues[1])) }
        return t
    }

    private fun appendProse(out: MutableList<String>, text: String) {
        val trimmed = env.replace(text, "").trim()
        if (trimmed.isEmpty()) return
        for (line in trimmed.split('\n')) {
            val row = line.trim()
            if (row.isEmpty() || row.startsWith("\\")) continue
            out.add(prettyInline(row))
        }
    }

    private fun looksLikeMath(inner: String): Boolean {
        if (inner.isBlank()) return false
        if (inner.contains('\\') || inner.contains('^') || inner.contains('_') || inner.contains('=')) return true
        return inner.length <= 24 && letterOnly.matches(inner)
    }

    private fun firstGroup(match: MatchResult): String {
        for (i in 1 until match.groupValues.size) {
            if (match.groups[i] != null) return match.groupValues[i]
        }
        return ""
    }

    private fun stripBraces(text: String): String =
        if (text.startsWith("{") && text.endsWith("}")) text.substring(1, text.length - 1) else text

    private fun superscript(text: String): String = text.map { superChar(it) }.joinToString("")

    private fun subscript(text: String): String = text.map { subChar(it) }.joinToString("")

    private fun superChar(ch: Char): Char = when (ch) {
        '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
        '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
        '+' -> '⁺'; '-' -> '⁻'; 'n' -> 'ⁿ'; 'i' -> 'ⁱ'
        else -> ch
    }

    private fun subChar(ch: Char): Char = when (ch) {
        '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
        '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
        '+' -> '₊'; '-' -> '₋'
        else -> ch
    }

    private fun greekAndOps(text: String): String {
        var t = text
        val map = listOf(
            "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
            "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ", "\\pi" to "π",
            "\\sigma" to "σ", "\\phi" to "φ", "\\omega" to "ω",
            "\\times" to "×", "\\cdot" to "·", "\\pm" to "±", "\\leq" to "≦",
            "\\geq" to "≧", "\\neq" to "≠", "\\approx" to "≒", "\\infty" to "∞",
            "\\rightarrow" to "→", "\\to" to "→",
        )
        for ((key, value) in map) t = t.replace(key, value)
        return t
    }
}
