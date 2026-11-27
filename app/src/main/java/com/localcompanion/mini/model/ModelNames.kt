package com.localcompanion.mini.model

/** Pure name checks for imported GGUF files (JVM-testable). */
object ModelNames {
    fun isGguf(name: String): Boolean = name.trim().lowercase().endsWith(".gguf")

    /** Keep only the leaf name; drop path separators and characters invalid on Android storage. */
    fun sanitizeLeaf(name: String): String {
        val leaf = name.substringAfterLast('/').substringAfterLast('\\').trim()
        return leaf.filter { ch ->
            ch.code >= 0x20 && ch !in charArrayOf(':', '*', '?', '"', '<', '>', '|')
        }
    }

    /** Returns a safe file name, or null when the pick is not a usable GGUF. */
    fun validImportName(raw: String?): String? {
        val name = sanitizeLeaf(raw ?: return null)
        if (name.isBlank() || !isGguf(name)) return null
        if (name.lowercase() == ".gguf") return null
        return name
    }
}
