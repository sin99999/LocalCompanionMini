package com.localcompanion.mini.chat

/**
 * 会話に出た D2 風の図を、表示用の箱と矢印にする。
 * 保存した本文は変えない。D2 本体は使わない。
 */
object ChatD2 {
    data class Node(val id: String, val label: String, val style: String)
    data class Edge(val from: String, val to: String)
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
    private val styleBreak = Regex("""(?<!\n)style\s+""", RegexOption.IGNORE_CASE)
    private val subgraphBreak = Regex("""(?<!\n)subgraph\s+""", RegexOption.IGNORE_CASE)
    private val endBreak = Regex("""(?<=])end\b""", RegexOption.IGNORE_CASE)
    private val afterClass = Regex("""(:::[\w]+)(?=[A-Z]|#|end\b)""")
    private val afterBracket = Regex("""(\[[^]]*])(?=[A-Za-z#])""")
    private val nodeDeclBreak = Regex("""(?<=[^\s\n])([A-Za-z][\w]*\[)""")
    private val nodeBreak = Regex("""(?<![\n\w])([A-Za-z][\w]*(?:\[[^]]*])?(?:::[\w]+)?)(?=\s*-+>)""")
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
        t = styleBreak.replace(t, "\nstyle ")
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
                val from = readNode(edge.groupValues[1], nodes)
                val to = readNode(edge.groupValues[2], nodes)
                if (from.isNotEmpty() && to.isNotEmpty()) edges.add(Edge(from, to))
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
}
