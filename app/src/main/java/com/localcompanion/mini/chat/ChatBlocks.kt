package com.localcompanion.mini.chat

/**
 * 表示用に、見出し・箇条書き・表・コードへ分ける。
 * 保存した本文と読み上げの原文は変えない。
 */
object ChatBlocks {
    private val bulletLine = Regex("""^\s*[-*+]\s+(\S.*)$""")
    private val dotBulletLine = Regex("""^\s*[・･·•]\s*(.+)$""")
    private val numberLine = Regex("""^\s*[0-9０-９]+[.)．]\s*(\S.*)$""")
    private val headingLine = Regex("""^\s*#{1,6}\s*(\S.*)$""")
    private val bracketHeading = Regex("""^\s*【([^】]+)】\s*$""")
    private val kanjiLabel = Regex("""^\s*\p{IsHan}{1,6}\s*$""")
    private val quoteLine = Regex("""^\s*>\s?(.*)$""")
    private val ruleLine = Regex("""^\s*([-*_])\1{2,}\s*$""")
    private val separatorCell = Regex("""^:?-{2,}:?$""")
    private val imageLink = Regex("""!\[([^]]*)]\([^)]*\)""")
    private val textLink = Regex("""\[([^]]+)]\([^)]*\)""")

    fun parse(text: String?): List<ChatBlock> {
        if (text.isNullOrEmpty()) return emptyList()
        val source = text.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = ArrayList<ChatBlock>()
        for (segment in splitFences(source)) {
            if (segment.isCode) {
                blocks.add(specialOrCode(segment.language, segment.text))
                continue
            }
            for (piece in ChatDiagramMath.split(segment.text)) {
                when (piece.kind) {
                    ChatDiagramMath.Kind.Diagram -> blocks.add(ChatBlock.Diagram(piece.text))
                    ChatDiagramMath.Kind.Math -> blocks.add(ChatBlock.Math(piece.text))
                    ChatDiagramMath.Kind.Prose -> blocks.addAll(parseProse(piece.text))
                }
            }
        }
        return blocks
    }

    private fun parseProse(text: String): List<ChatBlock> {
        val normalized = ChatMarkdownLayout.normalize(text)
        if (normalized.isEmpty()) return emptyList()
        val lines = normalized.split('\n')
        val blocks = ArrayList<ChatBlock>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                index++
                continue
            }
            if (line.trimStart().startsWith("```")) {
                val collected = collectFence(lines, index)
                blocks.add(specialOrCode(collected.language, collected.text))
                index = collected.next
                continue
            }
            if (isTableLine(line)) {
                val collected = collectWhile(lines, index) { isTableLine(it) }
                blocks.add(tableBlock(collected.lines))
                index = collected.next
                continue
            }
            if (bulletLine.matches(line) || dotBulletLine.matches(line)) {
                val collected = collectWhile(lines, index) { bulletLine.matches(it) || dotBulletLine.matches(it) }
                blocks.add(ChatBlock.BulletList(collected.lines.map { bulletItem(it) }))
                index = collected.next
                continue
            }
            if (ChatMarkdownLayout.choiceParts(line) != null) {
                val collected = collectWhile(lines, index) { ChatMarkdownLayout.choiceParts(it) != null }
                blocks.add(ChatBlock.ChoiceList(collected.lines.map { choiceItem(it) }))
                index = collected.next
                continue
            }
            if (numberLine.matches(line)) {
                val collected = collectWhile(lines, index) { numberLine.matches(it) }
                blocks.add(ChatBlock.NumberList(collected.lines.map { itemText(numberLine, it) }))
                index = collected.next
                continue
            }
            if (headingLine.matches(line)) {
                blocks.add(ChatBlock.Heading(itemText(headingLine, line)))
                index++
                continue
            }
            if (bracketHeading.matches(line)) {
                blocks.add(ChatBlock.Heading(itemText(bracketHeading, line)))
                index++
                continue
            }
            if (kanjiLabel.matches(line)) {
                blocks.add(ChatBlock.Heading(line.trim()))
                index++
                continue
            }
            if (quoteLine.matches(line)) {
                val collected = collectWhile(lines, index) { quoteLine.matches(it) }
                blocks.add(ChatBlock.Quote(collected.lines.map { itemText(quoteLine, it) }))
                index = collected.next
                continue
            }
            if (ruleLine.matches(line)) {
                blocks.add(ChatBlock.Rule)
                index++
                continue
            }
            val collected = collectWhile(lines, index) { isProseLine(it) }
            val prose = collected.lines.joinToString("\n").trim()
            if (prose.isNotEmpty()) blocks.add(ChatBlock.Prose(prose))
            index = collected.next
        }
        return blocks
    }

    private fun specialOrCode(language: String, text: String): ChatBlock {
        val lang = language.takeWhile { it.isLetterOrDigit() || it == '-' }
        val unlabeled = lang.isBlank()
        if (ChatD2.isLanguage(lang) || (unlabeled && ChatD2.looksLike(text))) return ChatBlock.Diagram(text)
        if (ChatLatex.isLanguage(lang) ||
            (ChatLatex.looksLikeBlock(text) && (unlabeled || text.contains("\\documentclass") || text.contains("\\begin{document}")))
        ) return ChatBlock.Math(text)
        return ChatBlock.Code(text)
    }

    private fun splitFences(source: String): List<FenceSegment> {
        val segments = ArrayList<FenceSegment>()
        val fence = Regex("""```([^\n`]*)\n?([\s\S]*?)(?:```|$)""")
        var index = 0
        for (match in fence.findAll(source)) {
            if (match.range.first > index) {
                val prose = source.substring(index, match.range.first)
                if (prose.isNotEmpty()) segments.add(FenceSegment(prose, isCode = false, language = ""))
            }
            val info = match.groupValues[1].trim()
            val lang = info.takeWhile { it.isLetterOrDigit() || it == '-' }
            val lead = info.removePrefix(lang).trim()
            val body = listOf(lead, match.groupValues[2].trim('\n')).filter { it.isNotEmpty() }.joinToString("\n")
            segments.add(FenceSegment(body, isCode = true, language = lang))
            index = match.range.last + 1
        }
        if (index < source.length) {
            val prose = source.substring(index)
            if (prose.isNotEmpty()) segments.add(FenceSegment(prose, isCode = false, language = ""))
        }
        return segments.ifEmpty { listOf(FenceSegment(source, isCode = false, language = "")) }
    }

    fun inlineRuns(raw: String): List<TextRun> {
        val runs = ArrayList<TextRun>()
        for (piece in ChatLatex.splitPrettyInline(raw)) {
            if (piece.math) {
                if (piece.text.isNotEmpty()) {
                    runs.add(TextRun(piece.text, bold = false, code = false, math = true))
                }
                continue
            }
            runs.addAll(markdownRuns(piece.text))
        }
        return runs.ifEmpty { listOf(TextRun("", bold = false, code = false)) }
    }

    private fun markdownRuns(raw: String): List<TextRun> {
        val text = textLink.replace(imageLink.replace(raw, "$1"), "$1")
        val runs = ArrayList<TextRun>()
        val plain = StringBuilder()
        var index = 0
        fun flush() {
            if (plain.isEmpty()) return
            runs.add(TextRun(plain.toString(), bold = false, code = false))
            plain.clear()
        }
        while (index < text.length) {
            if (text.startsWith("**", index)) {
                val end = text.indexOf("**", index + 2)
                if (end > index + 2) {
                    flush()
                    runs.add(TextRun(text.substring(index + 2, end), bold = true, code = false))
                    index = end + 2
                    continue
                }
            }
            if (text[index] == '*' || text[index] == '#') {
                index++
                continue
            }
            if (text[index] == '`') {
                val end = text.indexOf('`', index + 1)
                if (end > index + 1 && !text.startsWith("```", index)) {
                    flush()
                    runs.add(TextRun(text.substring(index + 1, end), bold = false, code = true))
                    index = end + 1
                    continue
                }
            }
            plain.append(text[index])
            index++
        }
        flush()
        return runs
    }

    private fun isProseLine(line: String): Boolean {
        if (line.isBlank()) return false
        if (line.trimStart().startsWith("```")) return false
        if (isTableLine(line)) return false
        if (bulletLine.matches(line) || dotBulletLine.matches(line)) return false
        if (ChatMarkdownLayout.choiceParts(line) != null) return false
        if (bracketHeading.matches(line) || kanjiLabel.matches(line)) return false
        if (numberLine.matches(line)) return false
        if (headingLine.matches(line)) return false
        if (quoteLine.matches(line)) return false
        if (ruleLine.matches(line)) return false
        return true
    }

    private fun isTableLine(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("|") && trimmed.count { it == '|' } >= 2
    }

    private fun tableBlock(lines: List<String>): ChatBlock.Table {
        val parsed = lines.map { cells(it) }.filter { it.isNotEmpty() }
        val separatorAt = parsed.indexOfFirst { row -> row.all { separatorCell.matches(it) } }
        if (separatorAt == 1 && parsed.size >= 2) {
            return ChatBlock.Table(
                headers = parsed[0],
                rows = parsed.drop(2),
            )
        }
        val rows = if (separatorAt >= 0) parsed.filterIndexed { index, _ -> index != separatorAt } else parsed
        return ChatBlock.Table(headers = emptyList(), rows = rows)
    }

    private fun cells(line: String): List<String> {
        val raw = line.trim().trim('|').split('|').map { it.trim() }
        if (raw.all { it.isEmpty() }) return emptyList()
        return raw
    }

    private fun choiceItem(line: String): ChoiceItem {
        val parts = ChatMarkdownLayout.choiceParts(line) ?: return ChoiceItem("", line.trim())
        return ChoiceItem(parts.first, parts.second)
    }

    private fun bulletItem(line: String): String {
        dotBulletLine.matchEntire(line)?.let { return it.groupValues[1].trim() }
        return itemText(bulletLine, line)
    }

    private fun itemText(pattern: Regex, line: String): String {
        return pattern.matchEntire(line)?.groupValues?.get(1)?.trim().orEmpty()
    }

    private fun collectFence(lines: List<String>, start: Int): Collected {
        val language = lines[start].trimStart().removePrefix("```").trim().takeWhile { !it.isWhitespace() }
        val body = ArrayList<String>()
        var index = start + 1
        while (index < lines.size && !lines[index].trimStart().startsWith("```")) {
            body.add(lines[index])
            index++
        }
        val next = if (index < lines.size) index + 1 else index
        return Collected(body.joinToString("\n").trimEnd(), emptyList(), next, language)
    }

    private fun collectWhile(lines: List<String>, start: Int, take: (String) -> Boolean): Collected {
        val taken = ArrayList<String>()
        var index = start
        while (index < lines.size && take(lines[index])) {
            taken.add(lines[index])
            index++
        }
        return Collected("", taken, index)
    }

    private data class Collected(
        val text: String,
        val lines: List<String>,
        val next: Int,
        val language: String = "",
    )

    private data class FenceSegment(val text: String, val isCode: Boolean, val language: String)
}

sealed class ChatBlock {
    data class Prose(val text: String) : ChatBlock()
    data class Heading(val text: String) : ChatBlock()
    data class BulletList(val items: List<String>) : ChatBlock()
    data class ChoiceList(val items: List<ChoiceItem>) : ChatBlock()
    data class NumberList(val items: List<String>) : ChatBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : ChatBlock()
    data class Code(val text: String) : ChatBlock()
    data class Diagram(val text: String) : ChatBlock()
    data class Math(val text: String) : ChatBlock()
    data class Quote(val lines: List<String>) : ChatBlock()
    data object Rule : ChatBlock()
}

data class ChoiceItem(val marker: String, val text: String)

data class TextRun(val text: String, val bold: Boolean, val code: Boolean, val math: Boolean = false)
