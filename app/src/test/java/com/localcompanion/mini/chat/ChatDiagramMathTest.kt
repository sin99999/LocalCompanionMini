package com.localcompanion.mini.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDiagramMathTest {
    private val jammedD2 =
        "# なぜなぜ分析の因果推移と解決への道# スタイル定義style symptom fill:#fcc, stroke:#333, stroke-width:2pxstyle cause_minor fill:#ffeb99, stroke:#888, shape=ellipsestyle root_cause fill:#ff6347, stroke:#b00, shape=rectangle, padding:10pxstyle solution fill:#aaffaa, stroke:#008000, shape=rounded, padding:10px# --- STEP1: 現象の定義 (Symptoms) ---subgraph 現状の課題（Symptom / 現象）A[\"頻繁な金型トラブル発生\"]:::symptomB[\"手動でのサビ取り・清掃に多大な時間が必要\"]:::symptomend# --- STEP2: なぜ？を繰り返す (Why Analysis) ---A -> C[\"使用後の洗浄/乾燥が不十分である\"]:::cause_minorC -> D[\"手順や管理方法にバラつきがある\"]:::cause_minorD -> E[\"作業者が判断で対応しており、仕組みがない\"]:::cause_minorE -> F[\"予防保全の考え方が浸透していない\"]:::root_cause# Bについても同様の原因が流れるB -> CC -> DD -> G[\"マニュアル/チェックリストが存在しない\"]:::cause_minorG -> H[\"業務プロセスが属人化している\"]:::root_cause# --- STEP3: 真因の特定と対策へ繋げる (Root Cause & Solutions) ---F --> I[\"真因：対症療法型の保守体制であり、リスク予測ができていないこと\"]:::root_causeH --> J[\"真因：標準化された「予知保全」プロトコルが存在しないこと\"]:::root_causeI --> K1[\"アクション1: 防錆・乾燥SOP（標準作業手順）の義務化\"]:::solutionI --> K2[\"アクション2: 環境監視アラートシステムの導入（湿度など）\"]:::solutionJ --> L1[\"アクション3: トラブルログの自動収集・データ分析基盤構築\"]:::solution"

    @Test
    fun jammedD2_becomesDiagramWithLabels() {
        val blocks = ChatBlocks.parse("図です。\n$jammedD2\n読み方です。")
        val diagrams = blocks.filterIsInstance<ChatBlock.Diagram>()
        assertTrue(diagrams.isNotEmpty())
        val labels = diagrams.flatMap { ChatD2.parse(it.text).nodes.map { node -> node.label } }
        val fills = diagrams.flatMap { ChatD2.parse(it.text).fills.values }
        assertTrue(labels.contains("頻繁な金型トラブル発生"))
        assertTrue(labels.contains("手動でのサビ取り・清掃に多大な時間が必要"))
        assertTrue(labels.contains("予防保全の考え方が浸透していない"))
        assertTrue(labels.contains("アクション3: トラブルログの自動収集・データ分析基盤構築"))
        assertFalse(labels.any { it.contains("同様の原因") })
        assertTrue(fills.any { it.equals("#fcc", ignoreCase = true) })
        assertTrue(blocks.any { it is ChatBlock.Prose && it.text.contains("読み方です") })
    }

    @Test
    fun commentLeftover_isNotANode() {
        val graph = ChatD2.parse("A[\"開始\"]\nBについても同様の原因が流れるB\nA -> C[\"終わり\"]")
        assertFalse(graph.nodes.any { it.label.contains("同様の原因") })
        assertTrue(graph.nodes.any { it.label == "開始" })
        assertTrue(graph.edges.any { it.from == "A" && it.to == "C" })
    }

    @Test
    fun wrapLabel_keepsFullTextWithoutEllipsis() {
        val label = "真因：対症療法型の保守体制であり、リスク予測ができていないこと"
        val lines = ChatD2.wrapLabel(label, 11)
        assertTrue(lines.size > 1)
        assertEquals(label, lines.joinToString(""))
        assertFalse(lines.any { it.contains("…") || it.contains("...") })
        assertTrue(lines.all { it.length <= 11 })
    }

    @Test
    fun fencedD2_isDiagramNotCode() {
        val blocks = ChatBlocks.parse("```d2\nA[\"開始\"]\nA -> B[\"終わり\"]\n```")
        assertTrue(blocks.single() is ChatBlock.Diagram)
    }

    @Test
    fun brokenLatexDocument_becomesPrettyFormula() {
        val raw = """
            公式です。
            \documentclass { article }
            \begin { document }
            \[E = mc^2\]
            \end { document }
        """.trimIndent()
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>().single()
        val pretty = ChatLatex.toPrettyBlock(math.text)
        assertTrue(pretty.contains("E = mc²"))
        assertFalse(pretty.contains("documentclass"))
    }

    @Test
    fun jammedLatexFenceAfterProse_becomesPrettyFormula() {
        val raw = """
            修正版です。```latex\documentclass{article}
            \usepackage[utf8]{inputenc}
            \begin{document}
            \subsection{曲線の全長}
            \[ L(\gamma) = \int_a^b \sqrt{g_{ij}} \, dt \]
            \end{document}
            ```
            以上です。
        """.trimIndent()
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = ChatLatex.toPrettyBlock(math.first().text)
        assertTrue(pretty.contains("曲線の全長"))
        assertTrue(pretty.contains("∫") || pretty.contains("L(γ)"))
        assertFalse(pretty.contains("documentclass"))
        assertTrue(blocks.any { it is ChatBlock.Prose && it.text.contains("以上です") })
    }

    @Test
    fun jammedOneLineLatexFence_becomesPrettyFormula() {
        val raw =
            "修正版です。```latex\\documentclass{article} % 基本ドキュメントクラス\\usepackage[utf8]{inputenc}\\begin{document}\\subsection*{曲線の全長}\\[ ds^2 = g_{ij} \\, dx^i \\, dx^j \\]\\\\[ L(\\gamma) = \\int_a^b \\sqrt{g_{ij} \\left( \\frac{dx^i}{dt} \\right)} \\, dt \\\\この数式です。```"
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = ChatLatex.toPrettyBlock(math.first().text)
        assertTrue(pretty.contains("曲線の全長"))
        assertTrue(pretty.contains("∫"))
        assertTrue(pretty.contains("√") || pretty.contains("L(γ)"))
        assertFalse(pretty.contains("documentclass"))
        assertFalse(pretty.contains("\\frac"))
        assertFalse(pretty.contains("\\["))
        assertTrue(
            blocks.any { it is ChatBlock.Prose && it.text.contains("この数式です") } ||
                pretty.contains("この数式です"),
        )
    }

    @Test
    fun jammedSchrodingerDocument_keepsHbarAndLaplacian() {
        val raw =
            "難しい数式です。```latex\\documentclass{article}\\begin{document}\\section*{時間依存シュレーディンガー方程式 (Time-Dependent Schrödinger Equation: TDSE)}\\\\[ i\\hbar \\frac{\\partial}{\\partial t} \\Psi(\\mathbf{r}, t) = \\hat{H} \\Psi(\\mathbf{r},t) \\\\この式の各要素は以下のように意味を持ちます。\\subsubsection*{項の定義}・\$\\Psi(\\mathbf{r}, t)\$: 波関数です。\\\\・\$i\$:虚数単位 (\$\\sqrt{-1}\$)です。\\\\・\$\\hbar\$: ディラック定数です。\$\$\\hat{H} = \\hat{T} + V\$\$\\\\[ \\hat{T} = -\\frac{\\hbar^2}{2m} \\nabla^2 \\\\ここで \$m\$ は粒子の質量、\$ \\nabla^2\$ はラプラシアン演算子です。```"
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = ChatLatex.toPrettyBlock(math.first().text)
        assertSchrodingerPretty(pretty)
    }

    @Test
    fun storedEmc2Reply_marksMathForLcLook() {
        val raw = javaClass.classLoader!!.getResource("emc2-540.txt")!!.readText()
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = ChatLatex.toPrettyBlock(math.first().text).ifBlank { ChatLatex.toPrettyMath(math.first().text) }
        assertEquals("E = mc²", pretty)
        val letters = ChatLatex.mathLetterRuns(pretty)
        assertTrue(letters.any { it.italic && it.text == "E" })
        assertFalse(letters.any { it.italic && it.text.contains("mc") })
        val heading = blocks.filterIsInstance<ChatBlock.Heading>().first { it.text.contains("mc") }
        val headingRuns = ChatBlocks.inlineRuns(heading.text)
        assertTrue(headingRuns.any { it.math && it.text.contains("E = mc²") })
        val prose = blocks.filterIsInstance<ChatBlock.Prose>().first()
        val proseRuns = ChatBlocks.inlineRuns(prose.text)
        assertTrue(proseRuns.any { it.math && it.text.contains("E=mc²") })
    }

    @Test
    fun inlineFormula_isMathRun() {
        val runs = ChatBlocks.inlineRuns("答えは \$E=mc^2\$ です")
        assertTrue(runs.any { it.math && it.text.contains("E=mc²") })
        assertTrue(runs.any { !it.math && it.text.contains("答えは") })
    }

    @Test
    fun storedEulerReply_dropsLeftoverDollars() {
        val raw = javaClass.classLoader!!.getResource("euler-536.txt")!!.readText()
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = math.joinToString("\n") { block ->
            ChatLatex.toPrettyBlock(block.text).ifBlank { ChatLatex.toPrettyMath(block.text) }
        }
        assertTrue(pretty.contains("π"))
        assertFalse(pretty.contains("$$"))
        assertFalse(pretty.contains("\\pi"))
        assertFalse(pretty.contains("^"))
        assertTrue(pretty.contains("=0") || pretty.contains("= 0"))
    }

    @Test
    fun storedSchrodingerReply_staysReadable() {
        val raw = javaClass.classLoader!!.getResource("schrodinger-534.txt")!!.readText()
        val blocks = ChatBlocks.parse(raw)
        val math = blocks.filterIsInstance<ChatBlock.Math>()
        assertTrue(math.isNotEmpty())
        val pretty = ChatLatex.toPrettyBlock(math.first().text)
        assertSchrodingerPretty(pretty)
        assertTrue(pretty.contains("量子系において"))
        assertTrue(pretty.contains("ディラック定数"))
        val intro = blocks.joinToString("\n") { block ->
            when (block) {
                is ChatBlock.Prose -> ChatBlocks.inlineRuns(block.text).joinToString("") { it.text }
                is ChatBlock.Heading -> ChatBlocks.inlineRuns(block.text).joinToString("") { it.text }
                else -> ""
            }
        }
        assertTrue(intro.contains("Ψ"))
        assertFalse(intro.contains("\\Psi"))
    }

    private fun assertSchrodingerPretty(pretty: String) {
        assertTrue(pretty.contains("時間依存シュレーディンガー方程式"))
        assertTrue(pretty.contains("ℏ"))
        assertTrue(pretty.contains("∇"))
        assertTrue(pretty.contains("∂"))
        assertFalse(pretty.contains("\\hbar"))
        assertFalse(pretty.contains("\\nabla"))
        assertFalse(pretty.contains("\\frac"))
        assertFalse(pretty.contains("-²/2m²"))
        assertFalse(pretty.contains("-²/2m ²"))
        assertFalse(pretty.contains("\\\\・"))
        assertTrue(pretty.contains("i ℏ") || pretty.contains("iℏ"))
        assertTrue(pretty.contains("ℏ²") || pretty.contains("-ℏ²") || pretty.contains("ℏ²/2m"))
        assertTrue(pretty.contains("∇²") || pretty.contains("∇ ²"))
    }

    @Test
    fun inlineFormula_becomesSuperscript() {
        val runs = ChatBlocks.inlineRuns("答えは \$E=mc^2\$ です")
        val joined = runs.joinToString("") { it.text }
        assertTrue(joined.contains("E=mc²"))
        assertFalse(joined.contains("^2"))
    }

    @Test
    fun ellipseDollars_dropWhenTheyAreMathMarks() {
        val origin = ChatBlocks.inlineRuns("中心が原点 \$(0,0)\$ の場合").joinToString("") { it.text }
        val compare = ChatBlocks.inlineRuns("通常 \$a > b\$ です").joinToString("") { it.text }
        val closer = ChatBlocks.inlineRuns("Ax^2 + Bxy + Cy^2 + Dx + Ey + F =0 \$\$").joinToString("") { it.text }
        assertTrue(origin.contains("(0,0)"))
        assertFalse(origin.contains("$"))
        assertTrue(compare.contains("a > b"))
        assertFalse(compare.contains("$"))
        assertTrue(closer.contains("=0"))
        assertFalse(closer.contains("$"))
    }

    @Test
    fun price_staysPlain() {
        val runs = ChatBlocks.inlineRuns("値段は \$100 です")
        val joined = runs.joinToString("") { it.text }
        assertEquals("値段は \$100 です", joined)
        assertFalse(runs.any { it.math })
    }

    @Test
    fun whySentence_dollarRightArrow_showsArrowNotWord() {
        val raw = "**それはなぜ？ \$\\rightarrow\$ 「液体や大規模な設備変更といった、外部"
        val shown = ChatBlocks.parse(raw)
            .filterIsInstance<ChatBlock.Prose>()
            .joinToString("") { block ->
                ChatBlocks.inlineRuns(block.text).joinToString("") { it.text }
            }
        assertTrue(shown.contains("→"))
        assertFalse(shown.contains("arrow"))
        assertTrue(shown.contains("それはなぜ？"))
        assertTrue(shown.contains("液体や大規模な設備変更"))
    }

    @Test
    fun prettyMath_rightArrow_isNotEatenByRight() {
        val pretty = ChatLatex.toPrettyMath("\\left( a \\rightarrow b \\right)")
        assertTrue(pretty.contains("→"))
        assertFalse(pretty.contains("arrow"))
        assertFalse(pretty.contains("\\left"))
        assertFalse(pretty.contains("\\right"))
    }

    @Test
    fun bullets_stillParseAfterDiagramSplit() {
        val blocks = ChatBlocks.parse("まとめました。*お話し相手*情報の整理")
        val list = blocks.filterIsInstance<ChatBlock.BulletList>().single()
        assertEquals(listOf("お話し相手", "情報の整理"), list.items)
    }

    @Test
    fun prettyMath_keepsOperatorNamesAndRespectsCommandBoundaries() {
        val trig = ChatLatex.toPrettyMath("\\sin(x) + \\cos(x) + \\log(n) + \\lim_{x \\to 0}")
        val top = ChatLatex.toPrettyMath("A^\\top")
        assertTrue(trig.contains("sin"))
        assertTrue(trig.contains("cos"))
        assertTrue(trig.contains("log"))
        assertTrue(trig.contains("lim"))
        assertTrue(trig.contains("→"))
        assertTrue(top.contains("⊤"))
        assertFalse(top.contains("→p"))
    }

    @Test
    fun prettyMath_nthRootAndManyFractions_areRendered() {
        val cube = ChatLatex.toPrettyMath("\\sqrt[3]{8}")
        val tenFracs = List(10) { "\\frac{1}{2}" }.joinToString(" + ")
        val pretty = ChatLatex.toPrettyMath(tenFracs)
        assertTrue(cube.contains("³"))
        assertTrue(cube.contains("√("))
        assertFalse(cube.contains("[3]"))
        assertFalse(pretty.contains("\\frac"))
        assertEquals(10, Regex("""1/2""").findAll(pretty).count())
    }

    @Test
    fun d2_wordContainingStyleInsideLabel_staysIntact() {
        val graph = ChatD2.parse("A[\"lifestyle guide\"] -> B[\"end\"]")
        assertTrue(graph.nodes.any { it.label == "lifestyle guide" })
        assertTrue(graph.nodes.any { it.label == "end" })
        assertTrue(graph.edges.any { it.from == "A" && it.to == "B" })
    }

    @Test
    fun d2_spaceBeforeStyleInsideLabel_staysIntact() {
        val graph = ChatD2.parse("A[\"guide style sheet\"] -> B[\"end\"]")
        assertTrue(graph.nodes.any { it.label == "guide style sheet" })
        assertTrue(graph.nodes.any { it.label == "end" })
    }

    @Test
    fun d2_classBeforeArrow_appliesFillWithoutFakeNode() {
        val graph = ChatD2.parse(
            """
            style dark fill:#111111
            A["暗い"]:::dark -> B["次"]
            """.trimIndent(),
        )
        assertEquals("#111111", graph.fills["dark"])
        assertTrue(graph.nodes.any { it.id == "A" && it.style == "dark" && it.label == "暗い" })
        assertTrue(graph.nodes.any { it.id == "B" && it.label == "次" })
        assertFalse(graph.nodes.any { it.id == "dark" || it.label == "dark" })
        assertTrue(graph.edges.any { it.from == "A" && it.to == "B" })
    }

    @Test
    fun d2_edgeLabel_isKept() {
        val graph = ChatD2.parse("A[\"開始\"] -> B[\"終了\"]: 原因")
        assertTrue(graph.nodes.any { it.label == "開始" })
        assertTrue(graph.nodes.any { it.label == "終了" })
        val edge = graph.edges.single { it.from == "A" && it.to == "B" }
        assertEquals("原因", edge.label)
    }

    @Test
    fun d2_darkFill_needsLightLabel() {
        assertTrue(ChatD2.fillIsDark("#111111"))
        assertFalse(ChatD2.fillIsDark("#fcc"))
        assertFalse(ChatD2.fillIsDark("#E8EEF5"))
    }
}
