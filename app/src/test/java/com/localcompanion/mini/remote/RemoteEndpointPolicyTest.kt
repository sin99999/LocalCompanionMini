package com.localcompanion.mini.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteEndpointPolicyTest {
    @Test
    fun allowsLoopbackVpnAndPrivateLanOverHttp() {
        val validInputs = listOf(
            "http://127.0.0.1:8787" to "http://127.0.0.1:8787",
            "127.0.0.1:8787/" to "http://127.0.0.1:8787",
            "http://100.64.0.1:8787" to "http://100.64.0.1:8787",
            "http://100.127.255.254:8787/" to "http://100.127.255.254:8787",
            "http://192.168.1.25:8787" to "http://192.168.1.25:8787",
            "http://10.0.0.5:8787" to "http://10.0.0.5:8787",
            "http://172.16.0.2:8787" to "http://172.16.0.2:8787",
            "http://172.31.255.1:8787" to "http://172.31.255.1:8787",
            "https://192.168.1.25:8787" to "https://192.168.1.25:8787",
            "https://100.64.0.1:8787" to "https://100.64.0.1:8787",
        )
        for ((input, expected) in validInputs) {
            val res = RemoteEndpointPolicy.validateEndpoint(input)
            assertTrue("Expected valid for $input but got $res", res is EndpointValidation.Valid)
            assertEquals(expected, (res as EndpointValidation.Valid).normalizedUrl)
        }
    }

    @Test
    fun blocksPublicCleartextAndMalformedEndpoints() {
        val blocked = listOf(
            "",
            "   ",
            "http://0.0.0.0:8787",
            "http://8.8.8.8:8787",
            "http://100.63.255.255:8787",
            "http://100.128.0.1:8787",
            "http://172.15.0.1:8787",
            "http://172.32.0.1:8787",
            "http://example.com:8787",
            "https://lc.example.com",
            "https://8.8.8.8:8787",
            "ftp://127.0.0.1:8787",
            "http://user:pass@127.0.0.1:8787",
            "http://127.0.0.1:8787/extra/path",
            "http://127.0.0.1:8787?foo=1",
        )
        for (input in blocked) {
            val res = RemoteEndpointPolicy.validateEndpoint(input)
            assertTrue("Expected invalid for '$input' but got $res", res is EndpointValidation.Invalid)
        }
    }

    @Test
    fun parsesPairingJsonSafely() {
        val token = "AbCdEfGhIjKlMnOpQrStUvWxYz012345"
        val json = """{"endpoint":"http://100.100.10.20:8787/","token":"$token"}"""
        val ok = RemoteEndpointPolicy.parsePairingPayload(json)
        assertTrue(ok is PairingParseResult.Valid)
        ok as PairingParseResult.Valid
        assertEquals("http://100.100.10.20:8787", ok.endpoint)
        assertEquals(token, ok.token)

        val urlKey = """{"url":"http://192.168.0.20:8787","token":"$token"}"""
        val fromUrl = RemoteEndpointPolicy.parsePairingPayload(urlKey)
        assertTrue(fromUrl is PairingParseResult.Valid)
        assertEquals("http://192.168.0.20:8787", (fromUrl as PairingParseResult.Valid).endpoint)

        val loopback = RemoteEndpointPolicy.parsePairingPayload(
            """{"endpoint":"http://127.0.0.1:8787","token":"$token"}""",
        )
        assertTrue(loopback is PairingParseResult.Invalid)
        assertEquals("loopback", (loopback as PairingParseResult.Invalid).reason)

        assertTrue(RemoteEndpointPolicy.parsePairingPayload("not json") is PairingParseResult.Invalid)
        assertTrue(
            RemoteEndpointPolicy.parsePairingPayload("""{"endpoint":"http://8.8.8.8:8787","token":"$token"}""")
                is PairingParseResult.Invalid,
        )
        assertTrue(
            RemoteEndpointPolicy.parsePairingPayload("""{"endpoint":"http://127.0.0.1:8787","token":"short"}""")
                is PairingParseResult.Invalid,
        )
    }

    @Test
    fun masksTokensWithoutLeakingMiddle() {
        assertEquals("", RemoteEndpointPolicy.maskToken(""))
        assertEquals("••••••••", RemoteEndpointPolicy.maskToken("12345678"))
        val masked = RemoteEndpointPolicy.maskToken("abcdEFGHijklmnop1234")
        assertTrue(masked.startsWith("abcd"))
        assertTrue(masked.endsWith("1234"))
        assertFalse(masked.contains("EFGH"))
    }
}
