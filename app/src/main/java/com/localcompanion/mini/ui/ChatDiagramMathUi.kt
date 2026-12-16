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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.chat.ChatD2
import com.localcompanion.mini.chat.ChatLatex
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
    val nodeW = 176.dp
    val nodeH = 64.dp
    val gapX = 16.dp
    val gapY = 44.dp
    val pad = 12.dp
    val maxCols = (byRank.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
    val boardW = pad * 2 + nodeW * maxCols + gapX * (maxCols - 1).coerceAtLeast(0)
    val boardH = pad * 2 + nodeH * rankCount + gapY * (rankCount - 1).coerceAtLeast(0)
    val density = LocalDensity.current
    val line = MaterialTheme.colorScheme.onSurface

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
                byRank.forEachIndexed { rank, row ->
                    val rowW = nodeW.toPx() * row.size + gapX.toPx() * (row.size - 1).coerceAtLeast(0)
                    val startX = pad.toPx() + ((boardW.toPx() - pad.toPx() * 2 - rowW) / 2f).coerceAtLeast(0f)
                    val y = pad.toPx() + rank * (nodeH.toPx() + gapY.toPx())
                    row.forEachIndexed { index, node ->
                        positions[node.id] = Offset(startX + index * (nodeW.toPx() + gapX.toPx()), y)
                    }
                }
                graph.edges.forEach { edge ->
                    val a = positions[edge.from] ?: return@forEach
                    val b = positions[edge.to] ?: return@forEach
                    val x1 = a.x + nodeW.toPx() / 2f
                    val y1 = a.y + nodeH.toPx()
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
                }
                graph.nodes.forEach { node ->
                    val p = positions[node.id] ?: return@forEach
                    drawRoundRect(
                        color = fillFor(node.style, graph.fills),
                        topLeft = p,
                        size = Size(nodeW.toPx(), nodeH.toPx()),
                        cornerRadius = CornerRadius(16f, 16f),
                    )
                    drawRoundRect(
                        color = line,
                        topLeft = p,
                        size = Size(nodeW.toPx(), nodeH.toPx()),
                        cornerRadius = CornerRadius(16f, 16f),
                        style = Stroke(width = 2f),
                    )
                }
            }
            byRank.forEachIndexed { rank, row ->
                val rowW = with(density) { nodeW.toPx() * row.size + gapX.toPx() * (row.size - 1).coerceAtLeast(0) }
                val startX = with(density) { pad.toPx() } + ((with(density) { boardW.toPx() } - with(density) { pad.toPx() } * 2 - rowW) / 2f).coerceAtLeast(0f)
                val y = with(density) { pad.toPx() + rank * (nodeH.toPx() + gapY.toPx()) }
                row.forEachIndexed { index, node ->
                    val x = startX + index * with(density) { nodeW.toPx() + gapX.toPx() }
                    Text(
                        text = node.label,
                        style = style.copy(color = Color(0xFF1A1A1A), textAlign = TextAlign.Center),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                            .width(nodeW)
                            .height(nodeH)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ChatMathBlock(text: String, style: TextStyle) {
    val pretty = remember(text) { ChatLatex.toPrettyBlock(text).ifBlank { ChatLatex.toPrettyMath(text) } }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Text(
            text = pretty.ifBlank { "…" },
            style = style.copy(textAlign = TextAlign.Center),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

private fun fillFor(style: String, fills: Map<String, String>): Color {
    val declared = fills[style]
    if (!declared.isNullOrBlank()) {
        parseHex(declared)?.let { return it }
    }
    val key = style.lowercase()
    return when {
        "root" in key -> Color(0xFFFFB4A8)
        "solu" in key -> Color(0xFFB7E4B0)
        "cause" in key -> Color(0xFFFFE08A)
        "sympt" in key -> Color(0xFFFFC9C9)
        else -> Color(0xFFE8EEF5)
    }
}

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
