package com.localcompanion.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.chat.ChatBlock
import com.localcompanion.mini.chat.ChatBlocks
import com.localcompanion.mini.chat.ChatLatex
import com.localcompanion.mini.chat.ChoiceItem

@Composable
fun ChatMessageBody(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val blocks = remember(text) { ChatBlocks.parse(text) }
    if (blocks.isEmpty()) {
        Text("…", style = style, modifier = modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        blocks.forEach { block ->
            when (block) {
                is ChatBlock.Prose -> InlineText(
                    block.text,
                    style,
                    Modifier.padding(bottom = 8.dp),
                )
                is ChatBlock.Heading -> InlineText(
                    block.text,
                    style.copy(fontWeight = FontWeight.SemiBold, fontSize = style.fontSize * 1.12f),
                    Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                is ChatBlock.BulletList -> ItemList(block.items, numbered = false, style = style)
                is ChatBlock.ChoiceList -> ChoiceBlock(block.items, style)
                is ChatBlock.NumberList -> ItemList(block.items, numbered = true, style = style)
                is ChatBlock.Table -> TableBlock(block, style)
                is ChatBlock.Code -> CodeBlock(block.text, style)
                is ChatBlock.Diagram -> ChatDiagramBlock(block.text, style)
                is ChatBlock.Math -> ChatMathBlock(block.text, style)
                is ChatBlock.Quote -> QuoteBlock(block.lines, style)
                ChatBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun ItemList(items: List<String>, numbered: Boolean, style: TextStyle) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        items.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                Text(
                    text = if (numbered) "${index + 1}." else "・",
                    style = style,
                    modifier = Modifier.width(if (numbered) 28.dp else 18.dp),
                )
                InlineText(item, style, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChoiceBlock(items: List<ChoiceItem>, style: TextStyle) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(
                    text = item.marker,
                    style = style,
                    modifier = Modifier.widthIn(min = 28.dp).padding(end = 6.dp),
                )
                InlineText(item.text, style, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TableBlock(table: ChatBlock.Table, style: TextStyle) {
    if (table.rows.isEmpty()) {
        if (table.headers.isNotEmpty()) {
            InlineText(table.headers.joinToString("　"), style, Modifier.padding(bottom = 8.dp))
        }
        return
    }
    val labelStyle = style.copy(fontSize = style.fontSize * 0.86f, fontWeight = FontWeight.Medium)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        table.rows.forEach { row ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    row.forEachIndexed { index, cell ->
                        val label = table.headers.getOrNull(index).orEmpty()
                        if (label.isEmpty()) {
                            InlineText(cell, style)
                        } else {
                            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                                Text(label, style = labelStyle, modifier = Modifier.weight(0.38f))
                                InlineText(cell, style, Modifier.weight(0.62f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(text: String, style: TextStyle) {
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
}

@Composable
private fun QuoteBlock(lines: List<String>, style: TextStyle) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(bottom = 8.dp),
    ) {
        Box(
            Modifier
                .padding(end = 8.dp)
                .width(3.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outline),
        )
        Column(Modifier.weight(1f)) {
            lines.forEach { line ->
                InlineText(line, style)
            }
        }
    }
}

@Composable
private fun InlineText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val runs = ChatBlocks.inlineRuns(text)
    val plain = runs.size == 1 && !runs[0].bold && !runs[0].code && !runs[0].math
    if (plain) {
        Text(runs[0].text, style = style, modifier = modifier)
        return
    }
    Text(
        text = buildAnnotatedString {
            runs.forEach { run ->
                when {
                    run.math -> withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Serif,
                            fontSize = style.fontSize * 1.05f,
                        ),
                    ) {
                        ChatLatex.mathLetterRuns(run.text).forEach { letter ->
                            if (letter.italic) {
                                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(letter.text) }
                            } else {
                                append(letter.text)
                            }
                        }
                    }
                    run.bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(run.text) }
                    run.code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(run.text) }
                    else -> append(run.text)
                }
            }
        },
        style = style,
        modifier = modifier,
    )
}
