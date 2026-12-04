package com.magsin.vpn.vpn

import com.magsin.vpn.domain.model.ServerConfig
import org.json.JSONObject
import java.net.URLDecoder

/**
 * Everything the Xray outbound needs, extracted from a share link.
 *
 * The backend's /configs already returns protocol/address/port/transport, but
 * credentials (uuid/password/method) only exist inside the raw link, and VMess
 * carries its whole profile in a base64 blob - so we parse the link itself.
 */
data class XrayProfile(
    val protocol: String,
    val address: String,
    val port: Int,
    val uuid: String = "",
    val password: String = "",
    val method: String = "",
    val flow: String = "",
    /** VLESS Encryption ("none" when off). Required in the core's user object. */
    val encryption: String = "none",
    val alterId: Int = 0,
    val transport: String = "tcp",
    val security: String = "none",
    /**
     * TCP header obfuscation ("none", "http", "srtp"). VMess/VLESS links put
     * this in `type`/`headerType`: a "tcp" link with `type=http` is a TCP tunnel
     * wrapped in HTTP headers, and sending raw TCP makes it connect but carry
     * no traffic.
     */
    val headerType: String = "none",
    val sni: String = "",
    val host: String = "",
    val path: String = "",
    val serviceName: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val fingerprint: String = "chrome",
    val remark: String = "",
)

/**
 * Parses proxy share links without touching `android.net.Uri`, so the whole
 * parser is plain Kotlin and covered by JVM unit tests.
 */
object ShareLink {

    /** Parses a share link. Returns null for unsupported or malformed input. */
    fun parse(rawLink: String): XrayProfile? {
        val link = rawLink.trim()
        if (link.isEmpty()) return null

        return when {
            link.startsWith("vmess://", ignoreCase = true) -> parseVmess(link)
            link.startsWith("vless://", ignoreCase = true) -> parseVless(link)
            link.startsWith("trojan://", ignoreCase = true) -> parseTrojan(link)
            link.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(link)
            else -> null
        }
    }

    fun fromServer(server: ServerConfig): XrayProfile? = parse(server.rawLink)

    // --- VLESS --------------------------------------------------------------

    private fun parseVless(link: String): XrayProfile? {
        val parts = split(link) ?: return null
        if (parts.host.isBlank() || parts.port <= 0) return null
        val params = parts.query

        return XrayProfile(
            protocol = "vless",
            address = parts.host,
            port = parts.port,
            uuid = parts.userInfo,
            flow = params["flow"].orEmpty(),
            // "new version" links carry VLESS Encryption here; dropping it makes
            // the core refuse the outbound (vless without TLS or other encryption).
            encryption = params["encryption"]?.takeIf { it.isNotBlank() } ?: "none",
            transport = normalizeTransport(params["type"]),
            security = normalizeSecurity(params["security"]),
            headerType = normalizeHeaderType(params["headerType"]),
            sni = params["sni"] ?: params["peer"].orEmpty(),
            host = params["host"].orEmpty(),
            path = params["path"].orEmpty(),
            serviceName = params["serviceName"].orEmpty(),
            publicKey = params["pbk"].orEmpty(),
            shortId = params["sid"].orEmpty(),
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() } ?: "chrome",
            remark = parts.fragment,
        )
    }

    // --- Trojan -------------------------------------------------------------

    private fun parseTrojan(link: String): XrayProfile? {
        val parts = split(link) ?: return null
        if (parts.host.isBlank() || parts.port <= 0) return null
        val params = parts.query

        return XrayProfile(
            protocol = "trojan",
            address = parts.host,
            port = parts.port,
            password = parts.userInfo,
            transport = normalizeTransport(params["type"]),
            security = normalizeSecurity(params["security"], defaultTls = true),
            sni = params["sni"] ?: params["peer"].orEmpty(),
            host = params["host"].orEmpty(),
            path = params["path"].orEmpty(),
            serviceName = params["serviceName"].orEmpty(),
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() } ?: "chrome",
            remark = parts.fragment,
        )
    }

    // --- Shadowsocks --------------------------------------------------------

    private fun parseShadowsocks(link: String): XrayProfile? {
        // SIP002: ss://base64(method:password)@host:port  or  ss://method:password@host:port
        val parts = split(link) ?: return null
        if (parts.host.isBlank() || parts.port <= 0) return null

        // Both SIP002 shapes exist in the wild: plain "method:password" and
        // the base64 envelope. Only the latter may be decoded - feeding the
        // plain form through the decoder produced binary garbage.
        val decoded = if (parts.userInfo.contains(':')) {
            parts.userInfo
        } else {
            decodeBase64OrNull(parts.userInfo) ?: parts.userInfo
        }
        val separator = decoded.indexOf(':')
        if (separator <= 0) return null

        val method = decoded.substring(0, separator)
        val password = decoded.substring(separator + 1)
        if (method.isBlank()) return null

        return XrayProfile(
            protocol = "shadowsocks",
            address = parts.host,
            port = parts.port,
            method = method,
            password = password,
            transport = "tcp",
            security = "none",
            remark = parts.fragment,
        )
    }

    // --- VMess --------------------------------------------------------------

    private fun parseVmess(link: String): XrayProfile? {
        val payload = link.substringAfter("://").trim()
        val json = decodeBase64OrNull(payload) ?: return null

        return runCatching {
            val obj = JSONObject(json)
            val address = obj.optString("add")
            val port = obj.optString("port").toIntOrNull()
            if (address.isBlank() || port == null) return null

            XrayProfile(
                protocol = "vmess",
                address = address,
                port = port,
                uuid = obj.optString("id"),
                alterId = obj.optString("aid").toIntOrNull() ?: 0,
                transport = normalizeTransport(obj.optString("net")),
                security = when (val tls = obj.optString("tls").lowercase()) {
                    "tls", "reality" -> tls
                    else -> "none"
                },
                // In the VMess v2 payload `type` is the TCP header obfuscation,
                // not the transport (`net`). Panels ship tunnels as
                // `net=tcp` + `type=http`, which needs tcpSettings.
                headerType = normalizeHeaderType(obj.optString("type")),
                sni = obj.optString("sni"),
                host = obj.optString("host"),
                path = obj.optString("path"),
                serviceName = obj.optString("path"),
                fingerprint = obj.optString("fp").ifBlank { "chrome" },
                remark = obj.optString("ps"),
            )
        }.getOrNull()
    }

    // --- Helpers ------------------------------------------------------------

    private class Parts(
        val userInfo: String,
        val host: String,
        val port: Int,
        val query: Map<String, String>,
        val fragment: String,
    )

    /**
     * Splits `scheme://userinfo@host:port/path?query#fragment` by hand.
     *
     * The last `@` is used as the separator so base64 user-info that happens to
     * contain `/` (Shadowsocks) is not cut in half.
     */
    private fun split(link: String): Parts? {
        val schemeEnd = link.indexOf("://")
        if (schemeEnd < 0) return null
        val body = link.substring(schemeEnd + 3)
        if (body.isBlank()) return null

        val hashIndex = body.indexOf('#')
        val fragment = if (hashIndex >= 0) {
            decodeComponent(body.substring(hashIndex + 1))
        } else {
            ""
        }
        val withoutFragment = if (hashIndex >= 0) body.substring(0, hashIndex) else body

        val queryIndex = withoutFragment.indexOf('?')
        val query = if (queryIndex >= 0) {
            parseQuery(withoutFragment.substring(queryIndex + 1))
        } else {
            emptyMap()
        }
        val head = if (queryIndex >= 0) withoutFragment.substring(0, queryIndex) else withoutFragment

        val atIndex = head.lastIndexOf('@')
        val userInfo = if (atIndex >= 0) decodeComponent(head.substring(0, atIndex)) else ""
        val hostPort = if (atIndex >= 0) head.substring(atIndex + 1) else head

        // A path can follow the authority; it is not needed for the outbound.
        val authority = hostPort.substringBefore('/').substringBefore('?')
        if (authority.isBlank()) return null

        val (host, port) = parseAuthority(authority) ?: return null
        if (host.isBlank()) return null

        return Parts(userInfo, host, port, query, fragment)
    }

    private fun parseAuthority(authority: String): Pair<String, Int>? {
        // IPv6: [2001:db8::1]:443
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            val host = authority.substring(1, close)
            val portPart = authority.substring(close + 1).removePrefix(":")
            val port = portPart.toIntOrNull() ?: return null
            return host to port
        }

        val colon = authority.lastIndexOf(':')
        if (colon <= 0) return null
        val host = authority.substring(0, colon)
        val port = authority.substring(colon + 1).toIntOrNull() ?: return null
        return host to port
    }

    private fun parseQuery(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val index = pair.indexOf('=')
            if (index <= 0) continue
            val key = decodeComponent(pair.substring(0, index))
            result[key] = decodeComponent(pair.substring(index + 1))
        }
        return result
    }

    private fun normalizeTransport(value: String?): String = when (value?.lowercase()) {
        "ws", "websocket" -> "ws"
        "grpc", "gun" -> "grpc"
        "httpupgrade" -> "httpupgrade"
        "xhttp", "splithttp" -> "xhttp"
        "h2", "http" -> "http"
        "kcp", "mkcp" -> "kcp"
        "quic" -> "quic"
        else -> "tcp"
    }

    /** True when the config has something other than bare VLESS on the wire. */
    fun hasOuterProtection(profile: XrayProfile): Boolean = when (profile.protocol) {
        "vless" -> profile.security != "none" ||
            (!profile.encryption.equals("none", ignoreCase = true) && profile.encryption.isNotBlank())
        else -> true
    }

    private fun normalizeHeaderType(value: String?): String = when (value?.lowercase()) {
        "http" -> "http"
        "srtp" -> "srtp"
        else -> "none"
    }

    private fun normalizeSecurity(value: String?, defaultTls: Boolean = false): String =
        when (value?.lowercase()) {
            "reality" -> "reality"
            "tls", "xtls" -> "tls"
            "none", "" -> if (defaultTls) "tls" else "none"
            else -> if (defaultTls) "tls" else "none"
        }

    /** Percent-decodes only when needed, so base64 user-info keeps its `+`. */
    private fun decodeComponent(value: String): String {
        if (value.isEmpty() || !value.contains('%')) return value
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    private fun decodeBase64OrNull(input: String): String? {
        if (input.isBlank()) return null
        val normalized = input
            .replace('-', '+')
            .replace('_', '/')
            .trim()

        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }

        return runCatching {
            String(decodeBase64(padded), Charsets.UTF_8).trim()
        }.getOrNull()
    }

    private val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()

    /**
     * Dependency-free base64 decoder. `android.util.Base64` is a stub in JVM
     * tests and `java.util.Base64` is not available on every supported API
     * level, so the parser carries its own three lines of arithmetic.
     */
    private fun decodeBase64(value: String): ByteArray {
        val out = java.io.ByteArrayOutputStream(value.length * 3 / 4)
        var buffer = 0
        var bits = 0
        for (ch in value) {
            if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ') continue
            val index = when (ch) {
                '-' -> 62
                '_' -> 63
                else -> B64.indexOf(ch)
            }
            if (index < 0) continue
            buffer = (buffer shl 6) or index
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }
}
