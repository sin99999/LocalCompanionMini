package com.localcompanion.mini.chat

import org.json.JSONArray
import org.json.JSONObject

data class CharacterDef(val id: String, val name: String, val persona: String)

/** Pure JSON (de)serialization so it stays unit-testable on the JVM. */
object CharacterCodec {
    fun encode(list: List<CharacterDef>): String {
        val arr = JSONArray()
        for (c in list) {
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("persona", c.persona),
            )
        }
        return arr.toString()
    }

    fun decode(json: String): List<CharacterDef> {
        return try {
            val arr = JSONArray(json)
            val out = ArrayList<CharacterDef>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val name = o.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                out.add(CharacterDef(id, name, o.optString("persona")))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}
