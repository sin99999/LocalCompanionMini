package com.localcompanion.mini.remote

import org.json.JSONArray
import org.json.JSONObject

data class RemoteHealth(
    val status: String,
    val app: String,
    val voicevoxAvailable: Boolean,
    val allowVoicevox: Boolean,
    val allowMemoryAndRag: Boolean,
    val characterCount: Int,
    val imageAttachEnabled: Boolean = true,
)

data class RemoteCharacter(
    val fileName: String,
    val name: String,
    val isDefault: Boolean,
)

data class RemoteVoicevoxSpeaker(
    val id: Int,
    val name: String,
    val style: String,
)

data class RemoteVoicevoxSpeakers(
    val speakerId: Int,
    val speakers: List<RemoteVoicevoxSpeaker>,
)

data class RemoteCharacterGrow(
    val enabled: Boolean,
)

data class RemoteCharacterGrowProposal(
    val pending: Boolean,
    val proposalId: String,
    val characterName: String,
    val reason: String,
    val diffPreview: String,
)

data class RemoteCharacterGrowDecide(
    val applied: Boolean,
)

sealed class RemoteStreamEvent {
    data class Content(val text: String) : RemoteStreamEvent()
    data class Thought(val text: String) : RemoteStreamEvent()
    data class Error(val message: String) : RemoteStreamEvent()
    data object Done : RemoteStreamEvent()
}

object RemoteProtocol {
    fun buildChatBody(
        message: String,
        presetFileName: String?,
        useReasoning: Boolean,
        imageBase64: String? = null,
    ): String {
        val obj = JSONObject()
        obj.put("message", message)
        if (!presetFileName.isNullOrBlank()) {
            obj.put("presetFileName", presetFileName)
        }
        obj.put("useReasoning", useReasoning)
        if (!imageBase64.isNullOrBlank()) {
            obj.put("imageBase64", imageBase64)
        }
        return obj.toString()
    }

    fun buildSpeakerBody(speakerId: Int): String {
        return JSONObject().put("speakerId", speakerId).toString()
    }

    fun buildCharacterGrowBody(enabled: Boolean): String {
        return JSONObject().put("enabled", enabled).toString()
    }

    fun parseCharacterGrowJson(raw: String): RemoteCharacterGrow {
        val obj = JSONObject(raw)
        return RemoteCharacterGrow(enabled = obj.optBoolean("enabled", false))
    }

    fun parseCharacterGrowProposalJson(raw: String): RemoteCharacterGrowProposal {
        val obj = JSONObject(raw)
        return RemoteCharacterGrowProposal(
            pending = obj.optBoolean("pending", false),
            proposalId = obj.optString("proposalId", "").trim(),
            characterName = obj.optString("characterName", "").trim(),
            reason = obj.optString("reason", "").trim(),
            diffPreview = obj.optString("diffPreview", "").trim(),
        )
    }

    fun buildCharacterGrowDecideBody(proposalId: String, approve: Boolean): String {
        return JSONObject()
            .put("proposalId", proposalId)
            .put("approve", approve)
            .toString()
    }

    fun parseCharacterGrowDecideJson(raw: String): RemoteCharacterGrowDecide {
        val obj = JSONObject(raw)
        return RemoteCharacterGrowDecide(applied = obj.optBoolean("applied", false))
    }

    fun parseVoicevoxSpeakersJson(raw: String): RemoteVoicevoxSpeakers {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("speakers") ?: JSONArray()
        val list = ArrayList<RemoteVoicevoxSpeaker>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (!item.has("id")) continue
            val name = item.optString("name", "").trim()
            if (name.isEmpty()) continue
            list.add(
                RemoteVoicevoxSpeaker(
                    id = item.getInt("id"),
                    name = name,
                    style = item.optString("style", "").trim(),
                ),
            )
        }
        val current = if (obj.has("speakerId")) obj.getInt("speakerId") else -1
        return RemoteVoicevoxSpeakers(current, list)
    }

    fun buildTtsBody(text: String, speakerId: Int? = null): String {
        val obj = JSONObject()
        obj.put("text", text)
        if (speakerId != null && speakerId >= 0) {
            obj.put("speakerId", speakerId)
        }
        return obj.toString()
    }

    fun parseHealthJson(raw: String): RemoteHealth {
        val obj = JSONObject(raw)
        return RemoteHealth(
            status = obj.optString("status", ""),
            app = obj.optString("app", ""),
            voicevoxAvailable = obj.optBoolean("voicevoxAvailable", false),
            allowVoicevox = obj.optBoolean("allowVoicevox", false),
            allowMemoryAndRag = obj.optBoolean("allowMemoryAndRag", false),
            characterCount = obj.optInt("characterCount", 0),
            imageAttachEnabled = if (obj.has("imageAttachEnabled")) obj.optBoolean("imageAttachEnabled", true) else true,
        )
    }

    fun parseCharactersJson(raw: String): List<RemoteCharacter> {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("characters") ?: JSONArray()
        return parseCharacterArray(arr)
    }

    fun serializeCharacters(list: List<RemoteCharacter>): String {
        val arr = JSONArray()
        for (c in list) {
            val item = JSONObject()
            item.put("fileName", c.fileName)
            item.put("name", c.name)
            item.put("isDefault", c.isDefault)
            arr.put(item)
        }
        return arr.toString()
    }

    fun deserializeCharacters(raw: String): List<RemoteCharacter> {
        if (raw.isBlank()) return emptyList()
        return try {
            parseCharacterArray(JSONArray(raw))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseCharacterArray(arr: JSONArray): List<RemoteCharacter> {
        val out = ArrayList<RemoteCharacter>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val raw = item.optString("fileName", "").trim()
                .ifBlank { item.optString("presetFileName", "").trim() }
            val name = item.optString("name", "").trim()
            if (name.isEmpty()) continue
            val isDefault = item.optBoolean("isDefault", false) ||
                raw.isEmpty() ||
                raw == RemoteEndpointPolicy.NONE_PRESET
            val fileName = if (isDefault && (raw.isEmpty() || raw == RemoteEndpointPolicy.NONE_PRESET)) {
                RemoteEndpointPolicy.NONE_PRESET
            } else {
                raw
            }
            if (fileName.isEmpty()) continue
            out.add(
                RemoteCharacter(
                    fileName = fileName,
                    name = name,
                    isDefault = isDefault,
                ),
            )
        }
        return out
    }

    fun parseErrorMessage(raw: String): String {
        if (raw.isBlank()) return ""
        return try {
            JSONObject(raw).optString("error", "").trim()
        } catch (_: Exception) {
            ""
        }
    }

    fun parseSseDataLine(line: String): RemoteStreamEvent? {
        if (!line.startsWith("data:")) return null
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        return try {
            val obj = JSONObject(payload)
            when (obj.optString("type", "")) {
                "content" -> {
                    val text = obj.optString("text", "")
                    if (text.isEmpty()) null else RemoteStreamEvent.Content(text)
                }
                "thought" -> {
                    val text = obj.optString("text", "")
                    if (text.isEmpty()) null else RemoteStreamEvent.Thought(text)
                }
                "error" -> RemoteStreamEvent.Error(obj.optString("text", "Remote error"))
                "done" -> RemoteStreamEvent.Done
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
