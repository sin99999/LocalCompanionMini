package com.localcompanion.mini.chat

object ConversationTitle {
    const val NEW = "新しい会話"
    const val MIGRATED = "これまでの会話"
    private const val MAX = 32

    fun fromUserText(text: String): String {
        val one = text.trim().replace(Regex("[\\r\\n]+"), " ")
        if (one.isEmpty()) return NEW
        return if (one.length <= MAX) one else one.take(MAX) + "…"
    }

    fun needsFill(title: String): Boolean =
        title.isBlank() || title == NEW || title == MIGRATED

    fun reuseAsNew(title: String, messageCount: Int): Boolean =
        messageCount == 0 && needsFill(title)
}
