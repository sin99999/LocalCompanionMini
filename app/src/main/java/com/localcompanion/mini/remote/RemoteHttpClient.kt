package com.localcompanion.mini.remote

import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

enum class RemoteErrorKind {
    INVALID_ENDPOINT,
    UNAUTHORIZED,
    FORBIDDEN,
    CONFLICT,
    BAD_REQUEST,
    SERVER,
    NETWORK,
    CANCELLED,
}

class RemoteCallException(
    val kind: RemoteErrorKind,
    val statusCode: Int = 0,
    override val message: String = "",
) : Exception(message)

/**
 * Windows 版 LocalCompanion の認証つき遠隔窓口（/api/remote/）と通信する軽量クライアント。
 * 標準の HttpURLConnection のみを使い、外部 HTTP ライブラリを追加しない。
 */
object RemoteHttpClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val SHORT_READ_TIMEOUT_MS = 15_000
    private const val STREAM_READ_TIMEOUT_MS = 180_000
    private const val TTS_READ_TIMEOUT_MS = 45_000
    private const val GROW_READ_TIMEOUT_MS = 200_000
    private const val MAX_JSON_BYTES = 512 * 1024
    private const val MAX_WAV_BYTES = 16 * 1024 * 1024

    fun fetchHealth(endpoint: String, token: String): RemoteHealth {
        val base = requireValidEndpoint(endpoint)
        val body = getText("$base/api/remote/health", token)
        return RemoteProtocol.parseHealthJson(body)
    }

    fun fetchCharacters(endpoint: String, token: String): List<RemoteCharacter> {
        val base = requireValidEndpoint(endpoint)
        val body = getText("$base/api/remote/characters", token)
        return RemoteProtocol.parseCharactersJson(body)
    }

    fun fetchVoicevoxSpeakers(endpoint: String, token: String): RemoteVoicevoxSpeakers {
        val base = requireValidEndpoint(endpoint)
        val body = getText("$base/api/remote/voicevox/speakers", token)
        return RemoteProtocol.parseVoicevoxSpeakersJson(body)
    }

    fun setVoicevoxSpeaker(endpoint: String, token: String, speakerId: Int): RemoteVoicevoxSpeakers {
        val base = requireValidEndpoint(endpoint)
        val body = postText(
            urlText = "$base/api/remote/voicevox/speaker",
            token = token,
            payload = RemoteProtocol.buildSpeakerBody(speakerId),
        )
        return RemoteProtocol.parseVoicevoxSpeakersJson(body)
    }

    fun fetchCharacterGrow(endpoint: String, token: String): RemoteCharacterGrow {
        val base = requireValidEndpoint(endpoint)
        val body = getText("$base/api/remote/character-grow", token)
        return RemoteProtocol.parseCharacterGrowJson(body)
    }

    fun setCharacterGrow(endpoint: String, token: String, enabled: Boolean): RemoteCharacterGrow {
        val base = requireValidEndpoint(endpoint)
        val body = postText(
            urlText = "$base/api/remote/character-grow",
            token = token,
            payload = RemoteProtocol.buildCharacterGrowBody(enabled),
        )
        return RemoteProtocol.parseCharacterGrowJson(body)
    }

    fun proposeCharacterGrow(endpoint: String, token: String): RemoteCharacterGrowProposal {
        val base = requireValidEndpoint(endpoint)
        val body = postText(
            urlText = "$base/api/remote/character-grow/propose",
            token = token,
            payload = "{}",
            readTimeoutMs = GROW_READ_TIMEOUT_MS,
        )
        return RemoteProtocol.parseCharacterGrowProposalJson(body)
    }

    fun decideCharacterGrow(
        endpoint: String,
        token: String,
        proposalId: String,
        approve: Boolean,
    ): RemoteCharacterGrowDecide {
        val base = requireValidEndpoint(endpoint)
        val body = postText(
            urlText = "$base/api/remote/character-grow/proposal",
            token = token,
            payload = RemoteProtocol.buildCharacterGrowDecideBody(proposalId, approve),
        )
        return RemoteProtocol.parseCharacterGrowDecideJson(body)
    }

    fun streamChat(
        endpoint: String,
        token: String,
        message: String,
        presetFileName: String?,
        useReasoning: Boolean,
        shouldStop: () -> Boolean,
        imageBase64: String? = null,
        onConnectionOpened: (HttpURLConnection) -> Unit,
        onEvent: (RemoteStreamEvent) -> Unit,
    ) {
        val base = requireValidEndpoint(endpoint)
        val conn = openConnection(
            urlText = "$base/api/remote/chat/stream",
            method = "POST",
            token = token,
            readTimeoutMs = STREAM_READ_TIMEOUT_MS,
            accept = "text/event-stream",
        )
        onConnectionOpened(conn)

        try {
            val payload = RemoteProtocol.buildChatBody(message, presetFileName, useReasoning, imageBase64)
                .toByteArray(StandardCharsets.UTF_8)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }

            val code = conn.responseCode
            if (code !in 200..299) {
                throw mapHttpError(code, readBodyText(conn.errorStream))
            }

            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    if (shouldStop()) {
                        throw RemoteCallException(RemoteErrorKind.CANCELLED, 0, "Cancelled")
                    }
                    val line = reader.readLine() ?: break
                    val ev = RemoteProtocol.parseSseDataLine(line) ?: continue
                    onEvent(ev)
                    if (ev is RemoteStreamEvent.Done) break
                }
            }
        } catch (ex: RemoteCallException) {
            throw ex
        } catch (ex: IOException) {
            if (shouldStop()) {
                throw RemoteCallException(RemoteErrorKind.CANCELLED, 0, "Cancelled")
            }
            throw RemoteCallException(RemoteErrorKind.NETWORK, 0, ex.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    fun synthesizeTts(endpoint: String, token: String, text: String, speakerId: Int? = null): ByteArray {
        val base = requireValidEndpoint(endpoint)
        val conn = openConnection(
            urlText = "$base/api/remote/tts",
            method = "POST",
            token = token,
            readTimeoutMs = TTS_READ_TIMEOUT_MS,
            accept = "audio/wav",
        )
        try {
            val payload = RemoteProtocol.buildTtsBody(text, speakerId)
                .toByteArray(StandardCharsets.UTF_8)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }

            val code = conn.responseCode
            if (code !in 200..299) {
                throw mapHttpError(code, readBodyText(conn.errorStream))
            }
            return readBytesBounded(conn.inputStream, MAX_WAV_BYTES)
        } catch (ex: RemoteCallException) {
            throw ex
        } catch (ex: IOException) {
            throw RemoteCallException(RemoteErrorKind.NETWORK, 0, ex.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    private fun postText(
        urlText: String,
        token: String,
        payload: String,
        readTimeoutMs: Int = SHORT_READ_TIMEOUT_MS,
    ): String {
        val conn = openConnection(
            urlText = urlText,
            method = "POST",
            token = token,
            readTimeoutMs = readTimeoutMs,
            accept = "application/json",
        )
        try {
            val bytes = payload.toByteArray(StandardCharsets.UTF_8)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw mapHttpError(code, readBodyText(conn.errorStream))
            }
            return readBodyText(conn.inputStream)
        } catch (ex: RemoteCallException) {
            throw ex
        } catch (ex: IOException) {
            throw RemoteCallException(RemoteErrorKind.NETWORK, 0, ex.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    private fun getText(urlText: String, token: String): String {
        val conn = openConnection(
            urlText = urlText,
            method = "GET",
            token = token,
            readTimeoutMs = SHORT_READ_TIMEOUT_MS,
            accept = "application/json",
        )
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw mapHttpError(code, readBodyText(conn.errorStream))
            }
            return readBodyText(conn.inputStream)
        } catch (ex: RemoteCallException) {
            throw ex
        } catch (ex: IOException) {
            throw RemoteCallException(RemoteErrorKind.NETWORK, 0, ex.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    private fun requireValidEndpoint(endpoint: String): String {
        return when (val v = RemoteEndpointPolicy.validateEndpoint(endpoint)) {
            is EndpointValidation.Valid -> v.normalizedUrl
            is EndpointValidation.Invalid -> throw RemoteCallException(
                RemoteErrorKind.INVALID_ENDPOINT,
                0,
                v.reason.name,
            )
        }
    }

    private fun openConnection(
        urlText: String,
        method: String,
        token: String,
        readTimeoutMs: Int,
        accept: String,
    ): HttpURLConnection {
        val conn = (URL(urlText).openConnection() as HttpURLConnection)
        conn.requestMethod = method
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = readTimeoutMs
        conn.useCaches = false
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        conn.setRequestProperty("Accept", accept)
        return conn
    }

    private fun mapHttpError(code: Int, rawBody: String): RemoteCallException {
        val msg = RemoteProtocol.parseErrorMessage(rawBody)
        val kind = when (code) {
            401 -> RemoteErrorKind.UNAUTHORIZED
            403 -> RemoteErrorKind.FORBIDDEN
            409 -> RemoteErrorKind.CONFLICT
            in 400..499 -> RemoteErrorKind.BAD_REQUEST
            else -> RemoteErrorKind.SERVER
        }
        return RemoteCallException(kind, code, msg.ifEmpty { "HTTP $code" })
    }

    private fun readBodyText(stream: InputStream?): String {
        if (stream == null) return ""
        val bytes = readBytesBounded(stream, MAX_JSON_BYTES)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun readBytesBounded(stream: InputStream, limit: Int): ByteArray {
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > limit) {
                    throw RemoteCallException(RemoteErrorKind.SERVER, 0, "Response too large")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }
}
