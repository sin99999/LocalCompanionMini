package com.localcompanion.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.chat.ChatD2
import com.localcompanion.mini.chat.ChatLatex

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
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (rank in 0 until rankCount) {
            val row = graph.nodes.filter { ranks[it.id] == rank }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                row.forEach { node ->
                    Surface(
                        color = fillFor(node.style),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.widthIn(min = 120.dp, max = 220.dp),
                    ) {
                        Text(
                            text = node.label,
                            style = style.copy(color = Color(0xFF1A1A1A), textAlign = TextAlign.Center),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (rank < rankCount - 1) {
                Text("↓", style = style, modifier = Modifier.padding(vertical = 2.dp))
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

private fun fillFor(style: String): Color {
    val key = style.lowercase()
    return when {
        "root" in key -> Color(0xFFFFB4A8)
        "solu" in key -> Color(0xFFB7E4B0)
        "cause" in key -> Color(0xFFFFE08A)
        "sympt" in key -> Color(0xFFFFC9C9)
        else -> Color(0xFFE8EEF5)
    }
}
