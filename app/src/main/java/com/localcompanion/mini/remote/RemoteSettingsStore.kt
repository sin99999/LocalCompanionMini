package com.localcompanion.mini.remote

import android.content.Context

data class RemoteConnectionSettings(
    val endpoint: String,
    val token: String,
    val selectedPresetFileName: String,
    val selectedCharacterName: String,
    val voicevoxEnabled: Boolean,
    val cachedCharacters: List<RemoteCharacter>,
) {
    val isConfigured: Boolean
        get() = endpoint.isNotBlank() && token.length >= RemoteEndpointPolicy.MIN_TOKEN_LENGTH
}

/**
 * PC 連携の接続設定と取得済みキャラクター一覧を端末内専用領域（MODE_PRIVATE）へ保存する。
 * AndroidManifest の allowBackup="false" と併せて、クラウドバックアップへの流出を防ぐ。
 */
object RemoteSettingsStore {
    private const val PREFS_NAME = "mini_remote_prefs"
    private const val KEY_ENDPOINT = "endpoint"
    private const val KEY_TOKEN = "token"
    private const val KEY_PRESET_FILE = "selected_preset_file"
    private const val KEY_CHAR_NAME = "selected_char_name"
    private const val KEY_VOICEVOX = "remote_voicevox_enabled"
    private const val KEY_CACHED_CHARS = "cached_characters_json"

    private const val DEFAULT_CHAR_NAME = "AI"

    fun load(context: Context): RemoteConnectionSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = RemoteProtocol.deserializeCharacters(prefs.getString(KEY_CACHED_CHARS, "") ?: "")
        val preset = prefs.getString(KEY_PRESET_FILE, RemoteEndpointPolicy.NONE_PRESET)
            ?.ifBlank { RemoteEndpointPolicy.NONE_PRESET }
            ?: RemoteEndpointPolicy.NONE_PRESET
        val name = prefs.getString(KEY_CHAR_NAME, DEFAULT_CHAR_NAME)
            ?.ifBlank { DEFAULT_CHAR_NAME }
            ?: DEFAULT_CHAR_NAME

        return RemoteConnectionSettings(
            endpoint = prefs.getString(KEY_ENDPOINT, "")?.trim().orEmpty(),
            token = prefs.getString(KEY_TOKEN, "")?.trim().orEmpty(),
            selectedPresetFileName = preset,
            selectedCharacterName = name,
            voicevoxEnabled = prefs.getBoolean(KEY_VOICEVOX, true),
            cachedCharacters = if (cached.isEmpty()) {
                listOf(RemoteCharacter(RemoteEndpointPolicy.NONE_PRESET, DEFAULT_CHAR_NAME, isDefault = true))
            } else {
                cached
            },
        )
    }

    fun saveConnection(context: Context, endpoint: String, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENDPOINT, endpoint.trim())
            .putString(KEY_TOKEN, token.trim())
            .apply()
    }

    fun saveCharacters(context: Context, characters: List<RemoteCharacter>) {
        if (characters.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentPreset = prefs.getString(KEY_PRESET_FILE, RemoteEndpointPolicy.NONE_PRESET)
            ?: RemoteEndpointPolicy.NONE_PRESET
        val matched = characters.firstOrNull { it.fileName == currentPreset }
            ?: characters.firstOrNull { it.isDefault }
            ?: characters.first()

        prefs.edit()
            .putString(KEY_CACHED_CHARS, RemoteProtocol.serializeCharacters(characters))
            .putString(KEY_PRESET_FILE, matched.fileName)
            .putString(KEY_CHAR_NAME, matched.name)
            .apply()
    }

    fun selectCharacter(context: Context, character: RemoteCharacter) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESET_FILE, character.fileName)
            .putString(KEY_CHAR_NAME, character.name)
            .apply()
    }

    fun setVoicevoxEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VOICEVOX, enabled)
            .apply()
    }

    fun activeCharacterKey(context: Context): String {
        return load(context).selectedPresetFileName
    }
}
