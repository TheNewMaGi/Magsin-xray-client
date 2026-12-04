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
    /** TLS ALPN list as written in the link ("h2,http/1.1"); blank = core default. */
    val alpn: String = "",
    /** Links for servers with a self-signed certificate carry one of these. */
    val allowInsecure: Boolean = false,
    /** mKCP seed; blank means no seed. */
    val seed: String = "",
    /** gRPC "mode" (gun/multi) from the link. */
    val grpcMode: String = "",
    /** VMess `scy`; "auto" when the link does not pin one. */
    val vmessSecurity: String = "auto",
    /** Reality spider path (`spx`); defaults to "/". */
    val spiderX: String = "/",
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
        // A transport name we do not know must not be guessed as tcp: that
        // builds a config the server cannot match, i.e. "connects, no traffic".
        val transport = normalizeTransport(params.value("type", "net")) ?: return null

        return XrayProfile(
            protocol = "vless",
            address = parts.host,
            port = parts.port,
            uuid = parts.userInfo.trim(),
            flow = params.value("flow"),
            // "new version" links carry VLESS Encryption here; dropping it makes
            // the core refuse the outbound (vless without TLS or other encryption).
            encryption = params.value("encryption").ifBlank { "none" },
            transport = transport,
            security = normalizeSecurity(params.value("security", "tls")),
            headerType = normalizeHeaderType(params.value("headerType", "obfs")),
            sni = params.value("sni", "peer", "servername"),
            host = params.value("host"),
            path = params.value("path"),
            // Panels put the gRPC service name in either field.
            serviceName = params.value("serviceName", "path"),
            publicKey = params.value("pbk", "publicKey"),
            shortId = params.value("sid", "shortId"),
            fingerprint = params.value("fp", "fingerprint").ifBlank { "chrome" },
            alpn = params.value("alpn"),
            allowInsecure = isTruthy(params.value("allowInsecure", "insecure", "skip-cert-verify")),
            seed = params.value("seed"),
            grpcMode = params.value("mode"),
            spiderX = params.value("spx", "spiderX").ifBlank { "/" },
            remark = parts.fragment,
        )
    }

    // --- Trojan -------------------------------------------------------------

    private fun parseTrojan(link: String): XrayProfile? {
        val parts = split(link) ?: return null
        if (parts.host.isBlank() || parts.port <= 0) return null
        val params = parts.query
        val transport = normalizeTransport(params.value("type", "net")) ?: return null
        // Trojan is TLS by convention, but an explicit `security=none` link is
        // a real (private) server; forcing TLS made it fail to handshake.
        val securityParam = params.value("security", "tls")

        return XrayProfile(
            protocol = "trojan",
            address = parts.host,
            port = parts.port,
            password = parts.userInfo,
            transport = transport,
            security = normalizeSecurity(
                securityParam,
                defaultTls = securityParam.isBlank(),
            ),
            headerType = normalizeHeaderType(params.value("headerType", "obfs")),
            sni = params.value("sni", "peer", "servername"),
            host = params.value("host"),
            path = params.value("path"),
            serviceName = params.value("serviceName", "path"),
            fingerprint = params.value("fp", "fingerprint").ifBlank { "chrome" },
            alpn = params.value("alpn"),
            allowInsecure = isTruthy(params.value("allowInsecure", "insecure", "skip-cert-verify")),
            seed = params.value("seed"),
            grpcMode = params.value("mode"),
            spiderX = params.value("spx", "spiderX").ifBlank { "/" },
            remark = parts.fragment,
        )
    }

    // --- Shadowsocks --------------------------------------------------------

    private fun parseShadowsocks(link: String): XrayProfile? {
        // SIP002: ss://base64(method:password)@host:port  or  ss://method:password@host:port
        //
        // The legacy shape wraps the *whole* authority: ss://base64(m:pass@host:port).
        // It has no plain "@", so split() cannot see the host and the config was
        // silently dropped.
        val body = link.substringAfter("://")
        if (body.isNotEmpty() && !body.contains('@')) {
            val encoded = body.substringBefore('#').trim()
            if (!isBase64Token(encoded)) return null
            val decoded = decodeBase64OrNull(encoded) ?: return null
            if (!decoded.contains('@')) return null
            val fragment = body.substringAfter('#', "")
            return parseShadowsocks(
                "ss://" + decoded + (if (fragment.isNotEmpty()) "#$fragment" else ""),
            )
        }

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
        // Some panels prepend a UTF-8 BOM inside the payload, which survives
        // base64 and makes JSONObject refuse the whole config.
        val json = decodeBase64OrNull(payload)?.trimStart('\uFEFF', ' ', '\n', '\r')
            ?: return null

        return runCatching {
            val obj = JSONObject(json)
            val address = obj.optString("add").trim()
            val port = obj.optString("port").trim().toIntOrNull()
            if (address.isBlank() || port == null || port <= 0) return null

            // In the VMess v2 payload `type` is the TCP header obfuscation,
            // not the transport (`net`). Panels ship tunnels as
            // `net=tcp` + `type=http`, which needs tcpSettings.
            val transport = normalizeTransport(obj.optString("net")) ?: return null
            val tls = obj.optString("tls").trim().lowercase()
            val scy = obj.optString("scy").trim().lowercase()
            val path = obj.optString("path").trim()
            val host = obj.optString("host").trim()

            XrayProfile(
                protocol = "vmess",
                address = address,
                port = port,
                uuid = obj.optString("id").trim(),
                alterId = obj.optString("aid").trim().toIntOrNull() ?: 0,
                transport = transport,
                security = when (tls) {
                    "tls", "reality" -> tls
                    else -> "none"
                },
                headerType = normalizeHeaderType(obj.optString("type")),
                sni = obj.optString("sni").trim(),
                host = host,
                path = path,
                serviceName = path,
                alpn = obj.optString("alpn").trim(),
                allowInsecure = isTruthy(obj.optString("allowInsecure")),
                seed = obj.optString("seed").trim(),
                vmessSecurity = if (scy in VMESS_SECURITIES) scy else "auto",
                fingerprint = obj.optString("fp").trim().ifBlank { "chrome" },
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
            // Query names are lower-cased: panels are inconsistent about the
            // case of `sni`/`host`/`type` and every lookup expects lower case.
            val key = decodeComponent(pair.substring(0, index)).lowercase()
            result[key] = decodeComponent(pair.substring(index + 1)).trim()
        }
        return result
    }

    /** First non-blank value among the given (lower-case) query names. */
    private fun Map<String, String>.value(vararg keys: String): String {
        for (key in keys) {
            val found = this[key.lowercase()]
            if (!found.isNullOrBlank()) return found.trim()
        }
        return ""
    }

    private fun isTruthy(value: String?): Boolean = when (value?.trim()?.lowercase()) {
        "1", "true", "yes", "on" -> true
        else -> false
    }

    /** True when the text could be a padded or URL-safe base64 blob. */
    private fun isBase64Token(value: String): Boolean {
        if (value.isEmpty()) return false
        return value.all { it in B64 || it == '=' || it == '-' || it == '_' }
    }

    /**
     * Maps the link's transport name onto the core's network name.
     *
     * Returns null for a name we do not implement: falling back to tcp there
     * produced a tunnel that connected and then carried nothing, which is far
     * harder to diagnose than a plain "unsupported config" error.
     */
    private fun normalizeTransport(value: String?): String? = when (value?.trim()?.lowercase()) {
        null, "" -> "tcp"
        "tcp", "raw" -> "tcp"
        "ws", "websocket" -> "ws"
        "grpc", "gun" -> "grpc"
        "httpupgrade" -> "httpupgrade"
        "xhttp", "splithttp" -> "xhttp"
        // h2 is HTTP/2 framing; "http" is HTTP/1.1 obfuscation over TCP. The
        // core treats them as different networks.
        "h2" -> "h2"
        "http" -> "http"
        "kcp", "mkcp" -> "kcp"
        "quic" -> "quic"
        else -> null
    }

    /** True when the config has something other than bare VLESS on the wire. */
    fun hasOuterProtection(profile: XrayProfile): Boolean = when (profile.protocol) {
        "vless" -> profile.security != "none" ||
            (!profile.encryption.equals("none", ignoreCase = true) && profile.encryption.isNotBlank())
        else -> true
    }

    /**
     * Header obfuscation names the core accepts: `http` for a TCP header and
     * the mKCP/QUIC header kinds. Anything else means "no obfuscation".
     */
    private fun normalizeHeaderType(value: String?): String {
        val type = value?.trim()?.lowercase().orEmpty()
        return if (type in HEADER_TYPES) type else "none"
    }

    private fun normalizeSecurity(value: String?, defaultTls: Boolean = false): String =
        when (value?.trim()?.lowercase()) {
            "reality" -> "reality"
            "tls", "xtls" -> "tls"
            "1", "true" -> "tls"
            "none", "0", "false" -> "none"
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

    private val HEADER_TYPES = setOf(
        "none", "http", "srtp", "utp", "dtls", "wireguard", "wechat-video",
    )

    /** VMess encryption values (`scy`); anything else means "auto". */
    private val VMESS_SECURITIES = setOf(
        "auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero",
    )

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
