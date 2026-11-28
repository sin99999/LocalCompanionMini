package com.localcompanion.mini.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.localcompanion.mini.chat.ChatFontScale

@Composable
fun chatReadingStyle(sp: Int): TextStyle {
    val size = ChatFontScale.clamp(sp)
    return MaterialTheme.typography.bodyMedium.copy(
        fontSize = size.sp,
        lineHeight = ChatFontScale.lineHeightSp(size).sp,
    )
}
