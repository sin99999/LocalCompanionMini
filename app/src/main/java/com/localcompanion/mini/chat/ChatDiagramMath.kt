package com.localcompanion.mini.chat

/**
 * フェンスの無い D2 と LaTeX を、本文から分ける。
 */
object ChatDiagramMath {
    enum class Kind { Prose, Diagram, Math }
    data class Piece(val kind: Kind, val text: String)

    private val latexDocument = Regex(
        """\\(?:documentclass\s*\{|begin\s*\{\s*document\s*\})[\s\S]*?(?:\\end\s*\{\s*document\s*\}|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val nodeLine = Regex("""^[A-Za-z][\w]*\s*\[""")

    fun split(text: String?): List<Piece> {
        if (text.isNullOrBlank()) return emptyList()
        val source = text.replace("\r\n", "\n").replace('\r', '\n')
        val pieces = ArrayList<Piece>()
        var index = 0
        for (match in latexDocument.findAll(source)) {
            if (match.range.first > index) pieces.addAll(splitDiagramAndProse(source.substring(index, match.range.first)))
            pieces.add(Piece(Kind.Math, match.value))
            index = match.range.last + 1
        }
        if (index < source.length) pieces.addAll(splitDiagramAndProse(source.substring(index)))
        return pieces.ifEmpty { listOf(Piece(Kind.Prose, source)) }
    }

    private fun splitDiagramAndProse(text: String): List<Piece> {
        if (text.isBlank()) return emptyList()
        if (!ChatD2.looksLike(text)) return listOf(Piece(Kind.Prose, text))

        val lines = ChatD2.repair(text).split('\n')
        val pieces = ArrayList<Piece>()
        val prose = ArrayList<String>()
        val diagram = ArrayList<String>()

        fun flushProse() {
            val joined = prose.joinToString("\n").trim()
            if (joined.isNotEmpty()) pieces.add(Piece(Kind.Prose, joined))
            prose.clear()
        }

        fun flushDiagram() {
            val joined = diagram.joinToString("\n").trim()
            diagram.clear()
            if (joined.isEmpty()) return
            if (ChatD2.parse(joined).nodes.isNotEmpty()) {
                flushProse()
                pieces.add(Piece(Kind.Diagram, joined))
            } else {
                prose.add(joined)
            }
        }

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) {
                if (diagram.isNotEmpty()) flushDiagram() else prose.add(raw)
                continue
            }
            if (isDiagramLine(line)) {
                diagram.add(line)
                continue
            }
            if (diagram.isNotEmpty()) flushDiagram()
            prose.add(raw)
        }
        if (diagram.isNotEmpty()) flushDiagram()
        flushProse()
        return pieces.ifEmpty { listOf(Piece(Kind.Prose, text)) }
    }

    private fun isDiagramLine(line: String): Boolean {
        if (line.startsWith("#") || line.startsWith("style ", ignoreCase = true)) return true
        if (line.startsWith("subgraph", ignoreCase = true) ||
            line.equals("end", ignoreCase = true) ||
            line.startsWith("direction", ignoreCase = true)
        ) return true
        if (line.contains("->")) return true
        return nodeLine.containsMatchIn(line)
    }
}
