package com.localcompanion.mini.remote

import org.json.JSONObject
import java.net.URI

sealed class EndpointValidation {
    data class Valid(val normalizedUrl: String) : EndpointValidation()
    data class Invalid(val reason: Reason) : EndpointValidation()

    enum class Reason {
        EMPTY,
        MALFORMED,
        UNSUPPORTED_SCHEME,
        CLEARTEXT_PUBLIC_HOST_BLOCKED,
        INVALID_PORT,
    }
}

sealed class PairingParseResult {
    data class Valid(val endpoint: String, val token: String) : PairingParseResult()
    data class Invalid(val reason: String) : PairingParseResult()
}

object RemoteEndpointPolicy {
    const val DEFAULT_PORT = 8787
    const val MIN_TOKEN_LENGTH = 24
    const val NONE_PRESET = "__none__"

    fun validateEndpoint(raw: String): EndpointValidation {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return EndpointValidation.Invalid(EndpointValidation.Reason.EMPTY)

        val candidate = if (trimmed.contains("://")) trimmed else "http://$trimmed"
        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return EndpointValidation.Invalid(EndpointValidation.Reason.MALFORMED)
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return EndpointValidation.Invalid(EndpointValidation.Reason.UNSUPPORTED_SCHEME)
        }

        if (!uri.userInfo.isNullOrEmpty() || !uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty()) {
            return EndpointValidation.Invalid(EndpointValidation.Reason.MALFORMED)
        }

        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) return EndpointValidation.Invalid(EndpointValidation.Reason.MALFORMED)

        val port = uri.port
        if (port != -1 && (port < 1 || port > 65535)) {
            return EndpointValidation.Invalid(EndpointValidation.Reason.INVALID_PORT)
        }

        if (scheme == "http" && !isAllowedPrivateOrVpnIpv4(host)) {
            return EndpointValidation.Invalid(EndpointValidation.Reason.CLEARTEXT_PUBLIC_HOST_BLOCKED)
        }

        val path = uri.path?.trimEnd('/').orEmpty()
        if (path.isNotEmpty()) {
            return EndpointValidation.Invalid(EndpointValidation.Reason.MALFORMED)
        }

        val normalized = if (port > 0) "$scheme://$host:$port" else "$scheme://$host"
        return EndpointValidation.Valid(normalized)
    }

    /**
     * 平文 HTTP の接続先として、ループバック・CGNAT/Tailscale・プライベート LAN の IPv4 のみ許可する。
     * グローバル IP や外部ドメインへの平文トークン送信をアプリ側で防ぐ。
     */
    fun isAllowedPrivateOrVpnIpv4(host: String): Boolean {
        val octets = parseIpv4Octets(host) ?: return false
        val o0 = octets[0]
        val o1 = octets[1]
        val o2 = octets[2]
        val o3 = octets[3]

        // loopback
        if (o0 == 127 && o1 == 0 && o2 == 0 && o3 == 1) return true
        // CGNAT / Tailscale VPN range
        if (o0 == 100 && o1 in 64..127) return true
        // RFC 1918 private networks
        if (o0 == 10) return true
        if (o0 == 172 && o1 in 16..31) return true
        if (o0 == 192 && o1 == 168) return true
        return false
    }

    private fun parseIpv4Octets(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3) return null
            if (p.length > 1 && p[0] == '0') return null
            if (!p.all { it in '0'..'9' }) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }

    fun parsePairingPayload(raw: String): PairingParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PairingParseResult.Invalid("empty")

        val obj = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            return PairingParseResult.Invalid("not_json")
        }

        val endpointRaw = obj.optString("endpoint", "").trim()
            .ifBlank { obj.optString("url", "").trim() }
        val token = obj.optString("token", "").trim()

        val ep = validateEndpoint(endpointRaw)
        if (ep !is EndpointValidation.Valid) {
            return PairingParseResult.Invalid("invalid_endpoint")
        }
        if (isLoopbackEndpoint(ep.normalizedUrl)) {
            return PairingParseResult.Invalid("loopback")
        }
        if (token.length < MIN_TOKEN_LENGTH) {
            return PairingParseResult.Invalid("invalid_token")
        }
        return PairingParseResult.Valid(ep.normalizedUrl, token)
    }

    fun isLoopbackEndpoint(normalizedUrl: String): Boolean {
        val host = try {
            URI(normalizedUrl).host?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
        return host == "127.0.0.1"
    }

    fun maskToken(token: String): String {
        val t = token.trim()
        if (t.isEmpty()) return ""
        if (t.length <= 8) return "••••••••"
        return "${t.take(4)}••••••••${t.takeLast(4)}"
    }
}
