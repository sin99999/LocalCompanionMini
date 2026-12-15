package com.localcompanion.mini.remote

internal fun shouldRestoreDraft(stopped: Boolean, failed: Boolean, keepArrived: Boolean): Boolean {
    if (stopped) return false
    if (failed) return true
    return !keepArrived
}

data class ChatDraftRestore(
    val text: String,
    val imageBase64: String?,
)
