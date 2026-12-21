package com.localcompanion.mini.chat

/**
 * 会話に出た D2 風の図を、表示用の箱と矢印にする。
 * 保存した本文は変えない。D2 本体は使わない。
 */
object ChatD2 {
    data class Node(val id: String, val label: String, val style: String)
    data class Edge(val from: String, val to: String, val label: String = "")
    data class Graph(
        val nodes: List<Node>,
        val edges: List<Edge>,
        val fills: Map<String, String> = emptyMap(),
    )

    private val arrow = Regex("""-+>""")
    private val styleLine = Regex("""^style\s+(\w+)\b""", RegexOption.IGNORE_CASE)
    private val edgeLine = Regex("""^(.+?)\s*-+>\s*(.+)$""")
    private val nodeToken = Regex("""^([A-Za-z][A-Za-z0-9_]*)(?:\["?([^]"]*)"?\])?(?::::([\w]+))?""")
    // 箱の class はコロン3つです。
    private val standaloneNode = Regex("""^[A-Za-z][A-Za-z0-9_]*(?:\[[^]]*])?(?::::[\w]+)?\s*$""")
    private val fillValue = Regex("""fill:\s*(#[0-9A-Fa-f]{3,8})""")
    private val subgraphBreak = Regex("""(?<!\n)subgraph\s+""", RegexOption.IGNORE_CASE)
    private val endBreak = Regex("""(?<=])end\b""", RegexOption.IGNORE_CASE)
    private val afterClass = Regex("""(:::[\w]+)(?=[A-Z]|#|end\b)""")
    private val afterBracket = Regex("""(\[[^]]*])(?=[A-Za-z#])""")
    private val nodeDeclBreak = Regex("""(?<=[^\s\n])([A-Za-z][\w]*\[)""")
    private val nodeBreak = Regex("""(?<![\nA-Za-z0-9_:])([A-Za-z][\w]*(?:\[[^]]*])?(?:::[\w]+)?)(?=\s*-+>)""")
    private val subgraphNodeBreak = Regex("""(subgraph[^\n]*?[）)])\s*([A-Za-z][\w]*\[)""", RegexOption.IGNORE_CASE)
    private val doubledTarget = Regex("""(-+>\s*)([A-Z]\d?)(?=[A-Z](?:\d)?\s*-+>)""")
    private val commentBreak = Regex("""(?<!\n)#(?=\s|-)""")
    private val arrowJoin = Regex("""(-+>)\s*\n\s*""")
    private val nodeDecl = Regex("""\b[A-Za-z][\w]*\s*\[""")
    private val styleWord = Regex("""\bstyle\s+\w+""", RegexOption.IGNORE_CASE)

    fun isLanguage(language: String?): Boolean =
        language.equals("d2", ignoreCase = true)

    fun looksLike(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val repaired = repair(text)
        val arrows = arrow.findAll(repaired).count()
        if (arrows == 0) return false
        return styleWord.containsMatchIn(repaired) ||
            repaired.contains("subgraph", ignoreCase = true) ||
            nodeDecl.containsMatchIn(repaired) ||
            arrows >= 2
    }

    fun repair(text: String?): String {
        if (text.isNullOrBlank()) return ""
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        t = breakStyleOutsideDelimiters(t)
        t = subgraphBreak.replace(t, "\nsubgraph ")
        t = commentBreak.replace(t, "\n#")
        t = afterBracket.replace(t, "$1\n")
        t = afterClass.replace(t, "$1\n")
        t = endBreak.replace(t, "\nend\n")
        t = nodeDeclBreak.replace(t, "\n$1")
        t = nodeBreak.replace(t, "\n$1")
        t = subgraphNodeBreak.replace(t, "$1\n$2")
        t = doubledTarget.replace(t, "$1$2\n")
        t = arrowJoin.replace(t, "$1 ")
        return t.trim()
    }

    fun parse(text: String?): Graph {
        val nodes = LinkedHashMap<String, Node>()
        val edges = ArrayList<Edge>()
        val fills = LinkedHashMap<String, String>()
        val repaired = repair(text)
        if (repaired.isEmpty()) return Graph(emptyList(), emptyList())

        val lines = repaired.split('\n')
        var i = 0
        while (i < lines.size) {
            var line = lines[i].trim()
            if (line.endsWith("->") && i + 1 < lines.size) {
                i++
                line = line + " " + lines[i].trim()
            }
            i++
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("direction", ignoreCase = true)) continue
            if (line.startsWith("subgraph", ignoreCase = true) || line.equals("end", ignoreCase = true)) continue
            val style = styleLine.find(line)
            if (style != null) {
                val fill = fillValue.find(line)?.groupValues?.get(1).orEmpty()
                if (fill.isNotEmpty()) fills[style.groupValues[1]] = fill
                continue
            }

            val edge = edgeLine.matchEntire(line)
            if (edge != null) {
                val (rightTarget, edgeLabel) = splitEdgeLabel(edge.groupValues[2])
                val from = readNode(edge.groupValues[1], nodes)
                val to = readNode(rightTarget, nodes)
                if (from.isNotEmpty() && to.isNotEmpty()) edges.add(Edge(from, to, edgeLabel))
                continue
            }
            if (standaloneNode.matches(line)) readNode(line, nodes)
        }
        return Graph(nodes.values.toList(), edges, fills)
    }

    fun wrapLabel(label: String, charsPerLine: Int = 11): List<String> {
        val text = label.trim()
        if (text.isEmpty() || charsPerLine < 1) return listOf(text)
        val lines = ArrayList<String>()
        var index = 0
        while (index < text.length) {
            val end = (index + charsPerLine).coerceAtMost(text.length)
            lines.add(text.substring(index, end))
            index = end
        }
        return lines
    }

    fun fillIsDark(hex: String): Boolean {
        val raw = hex.removePrefix("#")
        val r: Int
        val g: Int
        val b: Int
        when (raw.length) {
            3 -> {
                r = raw[0].digitToInt(16) * 17
                g = raw[1].digitToInt(16) * 17
                b = raw[2].digitToInt(16) * 17
            }
            6, 8 -> {
                val rgb = if (raw.length == 8) raw.substring(2) else raw
                r = rgb.substring(0, 2).toInt(16)
                g = rgb.substring(2, 4).toInt(16)
                b = rgb.substring(4, 6).toInt(16)
            }
            else -> return false
        }
        return 0.299 * r + 0.587 * g + 0.114 * b < 128
    }

    fun ranks(graph: Graph): Map<String, Int> {
        val ranks = graph.nodes.associate { it.id to 0 }.toMutableMap()
        var changed = true
        var guard = 0
        while (changed && guard++ < graph.nodes.size + 2) {
            changed = false
            for (edge in graph.edges) {
                val next = (ranks[edge.from] ?: 0) + 1
                if (next > (ranks[edge.to] ?: 0)) {
                    ranks[edge.to] = next
                    changed = true
                }
            }
        }
        return ranks
    }

    private fun readNode(token: String, nodes: LinkedHashMap<String, Node>): String {
        val match = nodeToken.find(token.trim()) ?: return ""
        val id = match.groupValues[1]
        val label = match.groupValues[2].ifBlank { id }
        val style = match.groupValues[3]
        val current = nodes[id]
        if (current == null) {
            nodes[id] = Node(id, label, style)
        } else {
            nodes[id] = current.copy(
                label = if (label.isNotBlank() && label != id) label else current.label,
                style = style.ifBlank { current.style },
            )
        }
        return id
    }

    private fun splitEdgeLabel(rawRight: String): Pair<String, String> {
        var inQuote = false
        var bracketDepth = 0
        var braceDepth = 0
        var parenDepth = 0
        for (i in rawRight.indices) {
            val ch = rawRight[i]
            if (ch == '"' && (i == 0 || rawRight[i - 1] != '\\')) {
                inQuote = !inQuote
            } else if (!inQuote) {
                when (ch) {
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '{' -> braceDepth++
                    '}' -> if (braceDepth > 0) braceDepth--
                    '(' -> parenDepth++
                    ')' -> if (parenDepth > 0) parenDepth--
                    ':' -> if (bracketDepth == 0 && braceDepth == 0 && parenDepth == 0) {
                        val prevColon = i > 0 && rawRight[i - 1] == ':'
                        val nextColon = i + 1 < rawRight.length && rawRight[i + 1] == ':'
                        if (!prevColon && !nextColon) {
                            return rawRight.substring(0, i).trim() to rawRight.substring(i + 1).trim()
                        }
                    }
                }
            }
        }
        return rawRight to ""
    }

    private fun breakStyleOutsideDelimiters(text: String): String {
        val out = StringBuilder(text.length + 16)
        var inQuote = false
        var bracketDepth = 0
        var braceDepth = 0
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '"' && (i == 0 || text[i - 1] != '\\')) {
                inQuote = !inQuote
            } else if (!inQuote) {
                when (ch) {
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '{' -> braceDepth++
                    '}' -> if (braceDepth > 0) braceDepth--
                }
            }
            if (!inQuote && bracketDepth == 0 && braceDepth == 0 &&
                i > 0 && text[i - 1] != '\n' &&
                isStyleKeywordAt(text, i) &&
                shouldBreakBeforeStyle(text, i)
            ) {
                out.append('\n')
            }
            out.append(ch)
        }
        return out.toString()
    }

    private fun isStyleKeywordAt(text: String, index: Int): Boolean {
        if (index + 5 >= text.length) return false
        if (!text.regionMatches(index, "style", 0, 5, ignoreCase = true)) return false
        return text[index + 5].isWhitespace()
    }

    private fun shouldBreakBeforeStyle(text: String, index: Int): Boolean {
        val prev = text[index - 1]
        if (prev == ' ' || prev == '\t' || prev == ',' || prev == ';' ||
            prev == ']' || prev == '}' || prev == ')' || !isAsciiWord(prev)
        ) {
            return true
        }
        if (index >= 2 && text.regionMatches(index - 2, "px", 0, 2, ignoreCase = true)) return true
        if (index >= 2 && text.regionMatches(index - 2, "em", 0, 2, ignoreCase = true)) return true
        val hashAt = text.lastIndexOf('#', index - 1)
        if (hashAt >= 0 && index - hashAt in 4..9) {
            val hex = text.substring(hashAt + 1, index)
            if (hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return true
        }
        return false
    }

    private fun isAsciiWord(ch: Char): Boolean =
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '_'
}
