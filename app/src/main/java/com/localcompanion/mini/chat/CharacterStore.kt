package com.localcompanion.mini.chat

import android.content.Context
import java.io.File
import java.util.UUID

/** File-backed character list + active selection. Storage only, no prompt logic. */
class CharacterStore(private val context: Context) {
    private val file: File
        get() = File(context.filesDir, "characters.json")

    private val prefs
        get() = context.getSharedPreferences("mini_prefs", Context.MODE_PRIVATE)

    fun all(): List<CharacterDef> {
        val base = CharacterDef(DEFAULT_ID, DEFAULT_NAME, "")
        val saved = if (file.isFile) CharacterCodec.decode(file.readText()) else emptyList()
        return listOf(base) + saved.filter { it.id != DEFAULT_ID }
    }

    fun add(name: String, persona: String): CharacterDef {
        val c = CharacterDef(
            UUID.randomUUID().toString().take(8),
            name.trim(),
            persona.trim(),
        )
        val saved = all().filter { it.id != DEFAULT_ID } + c
        file.writeText(CharacterCodec.encode(saved))
        return c
    }

    /** Updates name/persona for a saved character. Default id is not editable. */
    fun update(id: String, name: String, persona: String): Boolean {
        if (id == DEFAULT_ID) return false
        val n = name.trim()
        if (n.isEmpty()) return false
        val saved = all().filter { it.id != DEFAULT_ID }
        val idx = saved.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val next = saved.toMutableList()
        next[idx] = CharacterDef(id, n, persona.trim())
        file.writeText(CharacterCodec.encode(next))
        return true
    }

    fun delete(id: String) {
        if (id == DEFAULT_ID) return
        val saved = all().filter { it.id != DEFAULT_ID && it.id != id }
        file.writeText(CharacterCodec.encode(saved))
        if (activeId() == id) setActive(DEFAULT_ID)
    }

    fun activeId(): String = prefs.getString(KEY_ACTIVE, DEFAULT_ID) ?: DEFAULT_ID

    fun setActive(id: String) {
        prefs.edit().putString(KEY_ACTIVE, id).apply()
    }

    fun active(): CharacterDef {
        val id = activeId()
        return all().firstOrNull { it.id == id } ?: all().first()
    }

    companion object {
        const val DEFAULT_ID = "default"
        const val DEFAULT_NAME = "規定キャラクター"
        private const val KEY_ACTIVE = "active_character"
    }
}
