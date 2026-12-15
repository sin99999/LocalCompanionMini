package com.localcompanion.mini.remote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

class RemoteProtocolTest {
    @Test
    fun parsesHealthCharactersAndSseEvents() {
        val health = RemoteProtocol.parseHealthJson(
            """{"status":"ok","app":"LocalCompanion","voicevoxAvailable":true,"allowVoicevox":true,"allowMemoryAndRag":false,"characterCount":3}""",
        )
        assertEquals("ok", health.status)
        assertTrue(health.voicevoxAvailable)
        assertEquals(3, health.characterCount)

        val chars = RemoteProtocol.parseCharactersJson(
            """{"characters":[{"fileName":"__none__","name":"AI","isDefault":true},{"fileName":"akari.json","name":"アカリ","isDefault":false}]}""",
        )
        assertEquals(2, chars.size)
        assertEquals("アカリ", chars[1].name)

        val fromPc = RemoteProtocol.parseCharactersJson(
            """{"characters":[{"presetFileName":"","fileName":"__none__","name":"AI","isDefault":true},{"presetFileName":"akari.json","name":"アカリ","isDefault":false}]}""",
        )
        assertEquals(2, fromPc.size)
        assertEquals("__none__", fromPc[0].fileName)
        assertEquals("akari.json", fromPc[1].fileName)
        assertTrue(fromPc[0].isDefault)

        val roundtrip = RemoteProtocol.deserializeCharacters(RemoteProtocol.serializeCharacters(chars))
        assertEquals(chars, roundtrip)

        val voices = RemoteProtocol.parseVoicevoxSpeakersJson(
            """{"speakerId":3,"speakers":[{"id":3,"name":"ずんだもん","style":"ノーマル"},{"id":1,"name":"四国めたん","style":"あまあま"}]}""",
        )
        assertEquals(3, voices.speakerId)
        assertEquals(2, voices.speakers.size)
        assertEquals("四国めたん", voices.speakers[1].name)
        assertEquals("あまあま", voices.speakers[1].style)
        assertEquals("""{"speakerId":1}""", RemoteProtocol.buildSpeakerBody(1))
        assertEquals("""{"enabled":true}""", RemoteProtocol.buildCharacterGrowBody(true))
        assertEquals("""{"enabled":false}""", RemoteProtocol.buildCharacterGrowBody(false))
        assertTrue(RemoteProtocol.parseCharacterGrowJson("""{"enabled":true}""").enabled)
        assertEquals(false, RemoteProtocol.parseCharacterGrowJson("""{"enabled":false}""").enabled)
        assertEquals(false, RemoteProtocol.parseCharacterGrowJson("""{}""").enabled)
        val proposal = RemoteProtocol.parseCharacterGrowProposalJson(
            """{"pending":true,"proposalId":"grow-1","characterName":"アカリ","reason":"口調","diffPreview":"変更後"}""",
        )
        assertTrue(proposal.pending)
        assertEquals("grow-1", proposal.proposalId)
        assertEquals("アカリ", proposal.characterName)
        val decideBody = org.json.JSONObject(RemoteProtocol.buildCharacterGrowDecideBody("grow-1", true))
        assertEquals("grow-1", decideBody.getString("proposalId"))
        assertTrue(decideBody.getBoolean("approve"))
        assertTrue(RemoteProtocol.parseCharacterGrowDecideJson("""{"applied":true}""").applied)
        assertEquals(false, RemoteProtocol.parseCharacterGrowProposalJson("""{"pending":false}""").pending)
        val oldHealth = RemoteProtocol.parseHealthJson(
            """{"status":"ok","app":"LocalCompanion","voicevoxAvailable":true,"allowVoicevox":true,"allowMemoryAndRag":false,"characterCount":3}""",
        )
        assertTrue(oldHealth.imageAttachEnabled)
        val visionHealth = RemoteProtocol.parseHealthJson(
            """{"status":"ok","app":"LocalCompanion","voicevoxAvailable":true,"allowVoicevox":true,"allowMemoryAndRag":false,"characterCount":3,"imageAttachEnabled":false}""",
        )
        assertEquals(false, visionHealth.imageAttachEnabled)
        val chatJson = RemoteProtocol.buildChatBody("見て", "akari.json", false, "abc123")
        assertTrue(chatJson.contains("\"imageBase64\":\"abc123\""))
        val textOnly = RemoteProtocol.buildChatBody("見て", "akari.json", false)
        assertTrue(!textOnly.contains("imageBase64"))

        assertEquals(
            RemoteStreamEvent.Content("こんにちは"),
            RemoteProtocol.parseSseDataLine("""data: {"type":"content","text":"こんにちは"}"""),
        )
        assertEquals(
            RemoteStreamEvent.Thought("考え中"),
            RemoteProtocol.parseSseDataLine("""data: {"type":"thought","text":"考え中"}"""),
        )
        assertEquals(
            RemoteStreamEvent.Done,
            RemoteProtocol.parseSseDataLine("""data: {"type":"done"}"""),
        )
        assertNull(RemoteProtocol.parseSseDataLine(": keep-alive"))
        assertNull(RemoteProtocol.parseSseDataLine("data: {broken"))
    }

    @Test
    fun liveHttpClientHandlesHealthCharactersStreamTtsAndErrors() {
        val token = "TestToken0123456789abcdefghijkl"
        val wavSample = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x24, 0x00, 0x00, 0x00,
        )

        val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        server.soTimeout = 10_000
        val executor = Executors.newSingleThreadExecutor()
        val serverTask = executor.submit {
            repeat(5) {
                server.accept().use { sock ->
                    sock.soTimeout = 5_000
                    val rawIn = sock.getInputStream()
                    val headerBuf = java.io.ByteArrayOutputStream()
                    var prev3 = 0
                    var prev2 = 0
                    var prev1 = 0
                    while (true) {
                        val b = rawIn.read()
                        if (b < 0) return@use
                        headerBuf.write(b)
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                            break
                        }
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                    }
                    val headerLines = headerBuf.toString(StandardCharsets.ISO_8859_1.name()).split("\r\n")
                    val requestLine = headerLines.firstOrNull() ?: return@use
                    var authHeader = ""
                    var contentLength = 0
                    for (h in headerLines.drop(1)) {
                        if (h.isEmpty()) break
                        if (h.startsWith("Authorization:", ignoreCase = true)) {
                            authHeader = h.substringAfter(":").trim()
                        } else if (h.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = h.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = rawIn.read(bodyBytes, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                    }

                    val out = sock.getOutputStream()
                    if (authHeader != "Bearer $token") {
                        val body = """{"error":"Unauthorized."}""".toByteArray(StandardCharsets.UTF_8)
                        val hdr = "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                        out.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                        out.write(body)
                        out.flush()
                        return@use
                    }

                    when {
                        requestLine.startsWith("GET /api/remote/health ") -> {
                            val body = """{"status":"ok","app":"LocalCompanion","voicevoxAvailable":true,"allowVoicevox":true,"allowMemoryAndRag":false,"characterCount":2}"""
                                .toByteArray(StandardCharsets.UTF_8)
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                            out.write(body)
                        }
                        requestLine.startsWith("GET /api/remote/characters ") -> {
                            val body = """{"characters":[{"fileName":"__none__","name":"AI","isDefault":true},{"fileName":"akari.json","name":"アカリ","isDefault":false}]}"""
                                .toByteArray(StandardCharsets.UTF_8)
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                            out.write(body)
                        }
                        requestLine.startsWith("POST /api/remote/chat/stream ") -> {
                            val sse = buildString {
                                append("data: {\"type\":\"content\",\"text\":\"おは\"}\n\n")
                                append("data: {\"type\":\"content\",\"text\":\"よう！\"}\n\n")
                                append("data: {\"type\":\"done\"}\n\n")
                            }.toByteArray(StandardCharsets.UTF_8)
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                            out.write(sse)
                        }
                        requestLine.startsWith("POST /api/remote/tts ") -> {
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nContent-Length: ${wavSample.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                            out.write(wavSample)
                        }
                    }
                    out.flush()
                }
            }
        }

        try {
            val base = "http://127.0.0.1:${server.localPort}"

            // 1. Wrong token -> 401
            try {
                RemoteHttpClient.fetchHealth(base, "WrongToken0123456789abcdefghijkl")
                fail("Expected 401")
            } catch (ex: RemoteCallException) {
                assertEquals(RemoteErrorKind.UNAUTHORIZED, ex.kind)
                assertEquals(401, ex.statusCode)
            }

            // 2. Health OK
            val health = RemoteHttpClient.fetchHealth(base, token)
            assertEquals("ok", health.status)
            assertEquals(2, health.characterCount)

            // 3. Characters OK
            val chars = RemoteHttpClient.fetchCharacters(base, token)
            assertEquals(2, chars.size)
            assertEquals("akari.json", chars[1].fileName)

            // 4. SSE chat streaming OK
            val chunks = mutableListOf<String>()
            var done = false
            RemoteHttpClient.streamChat(
                endpoint = base,
                token = token,
                message = "おはよう",
                presetFileName = "akari.json",
                useReasoning = false,
                shouldStop = { false },
                onConnectionOpened = {},
                onEvent = { ev ->
                    when (ev) {
                        is RemoteStreamEvent.Content -> chunks.add(ev.text)
                        RemoteStreamEvent.Done -> done = true
                        else -> Unit
                    }
                },
            )
            assertEquals("おはよう！", chunks.joinToString(""))
            assertTrue(done)

            // 5. TTS WAV OK
            val wav = RemoteHttpClient.synthesizeTts(base, token, "おはよう")
            assertArrayEquals(wavSample, wav)
        } finally {
            server.close()
            serverTask.cancel(true)
            executor.shutdownNow()
        }
    }
}
