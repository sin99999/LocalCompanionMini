package com.localcompanion.mini.chat

/**
 * 会話に出た LaTeX を、表示用の読みやすい文にする。
 * 保存した本文は変えない。TeX 本体は使わない。
 */
object ChatLatex {
    private val commandBrace = Regex("""\\(documentclass|usepackage|section\*?|subsection\*?|subsubsection\*?|begin|end|item|text|mathrm|label|title|author|date|geometry)\s*\{""")
    private val braceSpace = Regex("""\{\s*([^{}]*?)\s*\}""")
    private val displayMath = Regex("""\$\$([\s\S]+?)\$\$""")
    private val bracketMath = Regex("""\\\[([\s\S]+?)(?:\\]|\\\\(?=[\p{IsHiragana}\p{IsKatakana}\p{IsHan}]|$))""")
    private val inlineMath = Regex("""\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)(?:\\]|\\\\(?=[\p{IsHiragana}\p{IsKatakana}\p{IsHan}]|$))|\\\(([\s\S]+?)\\\)|(?<!\$)\$(?!\$)([^$\n]+?)\$(?!\$)""")
    private val textCommand = Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\{([^{}]*)\}""")
    private val wrapCommand = Regex("""\\(?:mathbb|mathfrak|mathcal|mathrm|mathbf|mathit|dot|hat|tilde|bar|vec)\{([^{}]*)\}""")
    private val superScript = Regex("""\^(\{[^{}]+\}|[A-Za-z0-9])""")
    private val subScript = Regex("""_(\{[^{}]+\}|[A-Za-z0-9])""")
    private val letterOnly = Regex("""^[A-Za-z][A-Za-z0-9]*$""")
    private val documentBody = Regex("""\\begin\{document\}([\s\S]*?)(?:\\end\{document\}|$)""")
    private val preamble = Regex("""\\(?:documentclass|usepackage|geometry|title|author|date)(?:\[[^]]*])?\{[^}]*\}|\\maketitle\b""")
    private val commandBreak = Regex("""(?<!\\)(?=\\(?:documentclass|usepackage|geometry|title|author|date|maketitle|begin|end|section\*?|subsection\*?|subsubsection\*?|item|label|\[))""")
    private val missingSlash = Regex("""(?<!\\)\b(documentclass|usepackage|begin|end|section\*?|subsection\*?|subsubsection\*?)\s*\{""")
    private val env = Regex("""\\(?:begin|end)\{[^}]+\}""")
    private val label = Regex("""\\label\{[^}]*\}""")
    private val lineComment = Regex("""(?m)(?<!\\)%.*$""")
    private val leftoverCommand = Regex("""\\[A-Za-z]+""")
    private val commandToken = Regex("""\\([A-Za-z]+)""")
    private val commandMap = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "lambda" to "λ", "mu" to "μ",
        "xi" to "ξ", "pi" to "π", "rho" to "ρ", "varrho" to "ϱ",
        "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "phi" to "φ",
        "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ",
        "Psi" to "Ψ", "Omega" to "Ω",
        "times" to "×", "cdot" to "·", "pm" to "±", "mp" to "∓",
        "leq" to "≦", "le" to "≦", "geq" to "≧", "ge" to "≧",
        "neq" to "≠", "ne" to "≠", "approx" to "≒", "equiv" to "≡",
        "sim" to "∼", "simeq" to "≃", "propto" to "∝", "infty" to "∞",
        "rightarrow" to "→", "to" to "→", "leftarrow" to "←",
        "leftrightarrow" to "↔", "Rightarrow" to "⇒", "implies" to "⇒",
        "Leftrightarrow" to "⇔", "iff" to "⇔", "mapsto" to "↦",
        "dots" to "…", "ldots" to "…", "cdots" to "⋯",
        "langle" to "⟨", "rangle" to "⟩", "partial" to "∂",
        "hbar" to "ℏ", "nabla" to "∇", "ell" to "ℓ",
        "top" to "⊤", "perp" to "⊥", "parallel" to "∥",
        "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆",
        "cup" to "∪", "cap" to "∩", "forall" to "∀", "exists" to "∃",
        "emptyset" to "∅", "oplus" to "⊕", "otimes" to "⊗",
        "int" to "∫", "iint" to "∬", "iiint" to "∭", "oint" to "∮",
        "sum" to "∑", "prod" to "∏",
        "sin" to "sin", "cos" to "cos", "tan" to "tan",
        "sinh" to "sinh", "cosh" to "cosh", "tanh" to "tanh",
        "sec" to "sec", "csc" to "csc", "cot" to "cot",
        "log" to "log", "ln" to "ln", "exp" to "exp",
        "lim" to "lim", "max" to "max", "min" to "min",
        "sup" to "sup", "inf" to "inf", "det" to "det",
        "arg" to "arg", "ker" to "ker", "dim" to "dim",
        "mod" to "mod", "deg" to "deg", "gcd" to "gcd",
    )
    private val latexArrow = Regex("""\$\\(?:rightarrow|to)\$""")
    private val heading = Regex("""\\(?:section|subsection|subsubsection)\*?\{""")
    private val item = Regex("""\\item\s+([^\n\\]+)""")
    private val equationEnv = Regex("""\\begin\{(?:equation|align)\*?\}([\s\S]*?)\\end\{(?:equation|align)\*?\}""")

    fun isLanguage(language: String?): Boolean {
        if (language == null) return false
        return language.equals("latex", true) || language.equals("tex", true) || language.equals("math", true)
    }

    fun looksLikeBlock(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = repair(text)
        return t.contains("\\documentclass") ||
            t.contains("\\begin{document}") ||
            t.contains("\\usepackage") ||
            t.contains("\\subsection") ||
            displayMath.containsMatchIn(t) ||
            bracketMath.containsMatchIn(t)
    }

    fun repair(text: String?): String {
        if (text.isNullOrBlank()) return ""
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        t = t.replace("\\\\[", "\\[").replace("\\\\]", "\\]")
        t = missingSlash.replace(t) { "\\" + it.groupValues[1] + "{" }
        t = commandBreak.replace(t, "\n")
        t = commandBrace.replace(t) { "\\" + it.groupValues[1] + "{" }
        t = braceSpace.replace(t) { "{" + it.groupValues[1] + "}" }
        t = lineComment.replace(t, "")
        return t.trim()
    }

    fun toPrettyBlock(text: String?): String {
        val repaired = repair(text)
        if (repaired.isEmpty()) return ""
        var body = repaired
        val doc = documentBody.find(body)
        if (doc != null) body = doc.groupValues[1]
        body = preamble.replace(body, "")
        body = label.replace(body, "")
        val out = ArrayList<String>()
        var index = 0
        while (index < body.length) {
            val next = nextPiece(body, index) ?: break
            if (next.start > index) appendProse(out, body.substring(index, next.start))
            when (next.kind) {
                PieceKind.Heading -> out.add(prettyInline(next.text).ifBlank { next.text })
                PieceKind.Item -> out.add("・ " + prettyInline(next.text))
                PieceKind.Math -> out.add(toPrettyMath(next.text))
            }
            index = next.end
        }
        if (index < body.length) appendProse(out, body.substring(index))
        return out.joinToString("\n").trim()
    }

    fun prettyInline(text: String): String =
        splitPrettyInline(text).joinToString("") { it.text }

    fun splitPrettyInline(text: String): List<PrettyPiece> {
        val prepared = latexArrow.replace(text, "→")
        if (prepared.isEmpty() || (!prepared.contains('$') && !prepared.contains('\\'))) {
            return listOf(PrettyPiece(prepared, math = false))
        }
        val out = ArrayList<PrettyPiece>()
        var index = 0
        var used = false
        for (match in inlineMath.findAll(prepared)) {
            val inner = firstGroup(match)
            if (!looksLikeMath(inner) && match.value.startsWith('$')) continue
            if (match.range.first > index) addLeftover(out, prepared.substring(index, match.range.first))
            out.add(PrettyPiece(toPrettyMath(inner), math = true))
            index = match.range.last + 1
            used = true
        }
        if (!used) {
            addLeftover(out, prepared)
            return out.ifEmpty { listOf(PrettyPiece(prepared, math = false)) }
        }
        if (index < prepared.length) addLeftover(out, prepared.substring(index))
        return out
    }

    fun mathLetterRuns(text: String): List<MathLetterRun> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<MathLetterRun>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isEmpty()) return
            out.add(MathLetterRun(plain.toString(), italic = false))
            plain.clear()
        }
        for (i in text.indices) {
            val ch = text[i]
            val isolated = ch in 'A'..'Z' || ch in 'a'..'z'
            val leftOk = i == 0 || text[i - 1] !in 'A'..'Z' && text[i - 1] !in 'a'..'z'
            val rightOk = i == text.lastIndex || text[i + 1] !in 'A'..'Z' && text[i + 1] !in 'a'..'z'
            if (isolated && leftOk && rightOk) {
                flush()
                out.add(MathLetterRun(ch.toString(), italic = true))
            } else {
                plain.append(ch)
            }
        }
        flush()
        return out
    }

    fun toPrettyMath(expr: String?): String {
        if (expr.isNullOrBlank()) return ""
        var t = expr.trim().replace("$$", "").replace("$", "")
        t = t.replace("&=", "=").replace("&", " ")
        t = t.replace("\\\\", " ")
        t = textCommand.replace(t) { it.groupValues[1] }
        t = unwrapCommands(t)
        t = t.replace("\\,", " ").replace("\\;", " ").replace("\\:", " ").replace("\\!", "")
        t = t.replace("\\qquad", " ").replace("\\quad", " ")
        t = greekAndOps(t)
        t = t.replace("\\left", "").replace("\\right", "")
        t = replaceSqrt(t)
        t = replaceFrac(t)
        t = t.replace("\\int", "∫").replace("\\sum", "∑").replace("\\prod", "∏")
        t = t.replace("\\{", "{").replace("\\}", "}")
        t = superScript.replace(t) { m -> superscript(stripBraces(m.groupValues[1])) }
        t = subScript.replace(t) { m -> subscript(stripBraces(m.groupValues[1])) }
        t = leftoverCommand.replace(t, "")
        t = t.replace("{", "").replace("}", "")
        return t.replace(Regex("""\s+"""), " ").trim()
    }

    private fun nextPiece(body: String, from: Int): Piece? {
        var best: Piece? = null
        fun consider(piece: Piece?) {
            if (piece == null) return
            if (best == null || piece.start < best!!.start) best = piece
        }
        heading.find(body, from)?.let { match ->
            val group = readBrace(body, match.range.last)
            if (group != null) consider(Piece(match.range.first, group.second + 1, PieceKind.Heading, group.first.trim()))
        }
        item.find(body, from)?.let { match ->
            consider(Piece(match.range.first, match.range.last + 1, PieceKind.Item, match.groupValues[1].trim()))
        }
        displayMath.find(body, from)?.let { match ->
            consider(Piece(match.range.first, match.range.last + 1, PieceKind.Math, match.groupValues[1]))
        }
        bracketMath.find(body, from)?.let { match ->
            consider(Piece(match.range.first, match.range.last + 1, PieceKind.Math, match.groupValues[1]))
        }
        equationEnv.find(body, from)?.let { match ->
            consider(Piece(match.range.first, match.range.last + 1, PieceKind.Math, match.groupValues[1]))
        }
        return best
    }

    private fun appendProse(out: MutableList<String>, text: String) {
        val trimmed = env.replace(text, "").replace("\\\\", "\n").trim()
        if (trimmed.isEmpty()) return
        for (line in trimmed.split('\n')) {
            val row = line.trim()
            if (row.isEmpty()) continue
            if (row.startsWith("\\") && !row.startsWith("\\[") && !row.startsWith("\\(") && !row.contains('$')) continue
            out.add(prettyInline(row))
        }
    }

    private fun leftoverInline(text: String): String {
        val stripped = if (text.contains("$$")) text.replace("$$", "") else text
        if (!stripped.contains('\\')) return stripped
        return toPrettyMath(stripped).ifBlank { stripped }
    }

    private fun addLeftover(out: MutableList<PrettyPiece>, text: String) {
        val pretty = leftoverInline(text)
        if (pretty.isEmpty()) return
        out.add(PrettyPiece(pretty, math = pretty != text && text.contains('\\')))
    }

    private fun unwrapCommands(text: String): String {
        var t = text
        repeat(6) {
            val next = wrapCommand.replace(t) { it.groupValues[1] }
            if (next == t) return t
            t = next
        }
        return t
    }

    private fun replaceFrac(text: String): String {
        var t = text
        repeat(64) {
            val at = t.indexOf("\\frac")
            if (at < 0) return t
            val first = readBrace(t, at + 4) ?: return t
            val second = readBrace(t, first.second) ?: return t
            t = t.substring(0, at) + toPrettyMath(first.first) + "/" + toPrettyMath(second.first) + t.substring(second.second + 1)
        }
        return t
    }

    private fun replaceSqrt(text: String): String {
        var t = text
        repeat(64) {
            val at = t.indexOf("\\sqrt")
            if (at < 0) return t
            var cursor = at + 5
            while (cursor < t.length && t[cursor].isWhitespace()) cursor++
            var rootIndex: String? = null
            if (cursor < t.length && t[cursor] == '[') {
                val close = t.indexOf(']', cursor + 1)
                if (close > cursor) {
                    rootIndex = t.substring(cursor + 1, close).trim()
                    cursor = close + 1
                }
            }
            val group = readBrace(t, cursor) ?: return t
            val prefix = if (rootIndex.isNullOrEmpty()) "√(" else superscript(rootIndex) + "√("
            t = t.substring(0, at) + prefix + toPrettyMath(group.first) + ")" + t.substring(group.second + 1)
        }
        return t
    }

    private fun readBrace(text: String, from: Int): Pair<String, Int>? {
        var i = from
        while (i < text.length && text[i] != '{') i++
        if (i >= text.length || text[i] != '{') return null
        var depth = 0
        val start = i + 1
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i) to i
                }
            }
            i++
        }
        return null
    }

    private fun looksLikeMath(inner: String): Boolean {
        if (inner.isBlank()) return false
        if (inner.contains('\\') || inner.contains('^') || inner.contains('_') || inner.contains('=')) return true
        if (inner.length <= 24 && letterOnly.matches(inner)) return true
        if (inner.length <= 4 && inner.all { it.isDigit() }) return true
        if (inner.length > 32 || !inner.all { isMathSymbol(it) }) return false
        return inner.any { it.isLetter() } || inner.any { it.isDigit() }
    }

    private fun isMathSymbol(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch in " ,()[].+-/<>"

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

    private fun greekAndOps(text: String): String =
        commandToken.replace(text) { match ->
            commandMap[match.groupValues[1]] ?: match.value
        }

    private enum class PieceKind { Heading, Item, Math }

    private data class Piece(val start: Int, val end: Int, val kind: PieceKind, val text: String)
}

data class PrettyPiece(val text: String, val math: Boolean)

data class MathLetterRun(val text: String, val italic: Boolean)
