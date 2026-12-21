package com.localcompanion.mini.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localcompanion.mini.chat.ChatD2
import com.localcompanion.mini.chat.ChatLatex
import com.localcompanion.mini.chat.MathLetterRun
import kotlin.math.roundToInt

@Composable
fun ChatDiagramBlock(text: String, style: TextStyle) {
    val graph = remember(text) { ChatD2.parse(text) }
    if (graph.nodes.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Text(
                text = text.ifBlank { "…" },
                style = style.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        return
    }

    val ranks = remember(graph) { ChatD2.ranks(graph) }
    val rankCount = (ranks.values.maxOrNull() ?: 0) + 1
    val byRank = remember(graph, ranks) {
        (0 until rankCount).map { rank -> graph.nodes.filter { ranks[it.id] == rank } }
    }
    val nodeW = 200.dp
    val charsPerLine = 11
    val lineH = 18.dp
    val minNodeH = 52.dp
    val gapX = 16.dp
    val gapY = 44.dp
    val pad = 12.dp
    val wrapped = remember(graph) {
        graph.nodes.associate { node -> node.id to ChatD2.wrapLabel(node.label, charsPerLine) }
    }
    val nodeHeights = remember(wrapped) {
        graph.nodes.associate { node ->
            val lines = wrapped[node.id]?.size ?: 1
            node.id to maxOf(minNodeH, lineH * lines + 16.dp)
        }
    }
    val rankHeights = remember(byRank, nodeHeights) {
        byRank.map { row -> row.maxOfOrNull { nodeHeights[it.id] ?: minNodeH } ?: minNodeH }
    }
    val maxCols = (byRank.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
    val boardW = pad * 2 + nodeW * maxCols + gapX * (maxCols - 1).coerceAtLeast(0)
    val boardH = pad * 2 + rankHeights.fold(0.dp) { sum, height -> sum + height } +
        gapY * (rankCount - 1).coerceAtLeast(0)
    val density = LocalDensity.current
    val line = MaterialTheme.colorScheme.onSurface
    val edgeLabelPaint = remember(line, density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(
                (line.alpha * 255).toInt(),
                (line.red * 255).toInt(),
                (line.green * 255).toInt(),
                (line.blue * 255).toInt(),
            )
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = with(density) { 11.sp.toPx() }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .horizontalScroll(rememberScrollState())
            .padding(4.dp),
    ) {
        Box(Modifier.width(boardW).height(boardH)) {
            Canvas(Modifier.matchParentSize()) {
                val positions = HashMap<String, Offset>()
                val heights = HashMap<String, Float>()
                var y = pad.toPx()
                byRank.forEachIndexed { rank, row ->
                    val rowH = rankHeights[rank].toPx()
                    val rowW = nodeW.toPx() * row.size + gapX.toPx() * (row.size - 1).coerceAtLeast(0)
                    val startX = pad.toPx() + ((boardW.toPx() - pad.toPx() * 2 - rowW) / 2f).coerceAtLeast(0f)
                    row.forEachIndexed { index, node ->
                        positions[node.id] = Offset(startX + index * (nodeW.toPx() + gapX.toPx()), y)
                        heights[node.id] = rowH
                    }
                    y += rowH + gapY.toPx()
                }
                graph.edges.forEach { edge ->
                    val a = positions[edge.from] ?: return@forEach
                    val b = positions[edge.to] ?: return@forEach
                    val fromH = heights[edge.from] ?: return@forEach
                    val x1 = a.x + nodeW.toPx() / 2f
                    val y1 = a.y + fromH
                    val x2 = b.x + nodeW.toPx() / 2f
                    val y2 = b.y
                    val mid = (y1 + y2) / 2f
                    val path = Path().apply {
                        moveTo(x1, y1)
                        cubicTo(x1, mid, x2, mid, x2, y2)
                    }
                    drawPath(path, color = line, style = Stroke(width = 3f))
                    val arrow = Path().apply {
                        moveTo(x2, y2)
                        lineTo(x2 - 8f, y2 - 12f)
                        lineTo(x2 + 8f, y2 - 12f)
                        close()
                    }
                    drawPath(arrow, color = line)
                    if (edge.label.isNotBlank()) {
                        drawContext.canvas.nativeCanvas.drawText(
                            edge.label,
                            (x1 + x2) / 2f,
                            mid - 4f,
                            edgeLabelPaint,
                        )
                    }
                }
                graph.nodes.forEach { node ->
                    val p = positions[node.id] ?: return@forEach
                    val h = heights[node.id] ?: return@forEach
                    drawRoundRect(
                        color = fillFor(node.style, graph.fills),
                        topLeft = p,
                        size = Size(nodeW.toPx(), h),
                        cornerRadius = CornerRadius(16f, 16f),
                    )
                    drawRoundRect(
                        color = line,
                        topLeft = p,
                        size = Size(nodeW.toPx(), h),
                        cornerRadius = CornerRadius(16f, 16f),
                        style = Stroke(width = 2f),
                    )
                }
            }
            var yDp = pad
            byRank.forEachIndexed { rank, row ->
                val rowH = rankHeights[rank]
                val rowW = with(density) { nodeW.toPx() * row.size + gapX.toPx() * (row.size - 1).coerceAtLeast(0) }
                val startX = with(density) { pad.toPx() } + ((with(density) { boardW.toPx() } - with(density) { pad.toPx() } * 2 - rowW) / 2f).coerceAtLeast(0f)
                val y = with(density) { yDp.toPx() }
                row.forEachIndexed { index, node ->
                    val x = startX + index * with(density) { nodeW.toPx() + gapX.toPx() }
                    val lines = wrapped[node.id].orEmpty()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                            .width(nodeW)
                            .height(rowH)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = lines.joinToString("\n").ifBlank { node.label },
                            style = style.copy(
                                color = labelColorFor(node.style, graph.fills),
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                        )
                    }
                }
                yDp += rowH + gapY
            }
        }
    }
}

@Composable
fun ChatMathBlock(text: String, style: TextStyle) {
    val pretty = remember(text) { ChatLatex.toPrettyBlock(text).ifBlank { ChatLatex.toPrettyMath(text) } }
    val formulaOnly = pretty.isNotBlank() && pretty.none { it.isCjk() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Text(
            text = mathAnnotated(pretty.ifBlank { "…" }),
            style = style.copy(
                fontFamily = FontFamily.Serif,
                fontSize = style.fontSize * 1.15f,
                textAlign = if (formulaOnly) TextAlign.Center else TextAlign.Start,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

internal fun mathAnnotated(text: String) = buildAnnotatedString {
    ChatLatex.mathLetterRuns(text).forEach { run: MathLetterRun ->
        if (run.italic) {
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(run.text) }
        } else {
            append(run.text)
        }
    }
}

private fun Char.isCjk(): Boolean =
    this in '\u3040'..'\u30ff' || this in '\u4e00'..'\u9fff'

private fun fillHexFor(style: String, fills: Map<String, String>): String {
    val declared = fills[style]
    if (!declared.isNullOrBlank()) return declared
    val key = style.lowercase()
    return when {
        "root" in key -> "#FFB4A8"
        "solu" in key -> "#B7E4B0"
        "cause" in key -> "#FFE08A"
        "sympt" in key -> "#FFC9C9"
        else -> "#E8EEF5"
    }
}

private fun fillFor(style: String, fills: Map<String, String>): Color =
    parseHex(fillHexFor(style, fills)) ?: Color(0xFFE8EEF5)

private fun labelColorFor(style: String, fills: Map<String, String>): Color =
    if (ChatD2.fillIsDark(fillHexFor(style, fills))) Color.White else Color(0xFF1A1A1A)

private fun parseHex(raw: String): Color? {
    val hex = raw.removePrefix("#")
    val value = hex.toLongOrNull(16) ?: return null
    return when (hex.length) {
        3 -> {
            val r = ((value shr 8) and 0xF) * 17
            val g = ((value shr 4) and 0xF) * 17
            val b = (value and 0xF) * 17
            Color((0xFF000000 or (r shl 16) or (g shl 8) or b).toInt())
        }
        6 -> Color((0xFF000000 or value).toInt())
        8 -> Color(value.toInt())
        else -> null
    }
}
