package com.magsin.vpn.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkTest {

    private fun b64(value: String): String =
        java.util.Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    @Test
    fun `vless keeps its encryption string and query parameters`() {
        val link = "vless://0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0@example.com:443" +
            "?type=tcp&security=reality&sni=cdn.example.com&pbk=PUBKEY&sid=abcd&fp=chrome" +
            "&encryption=mlkem768x25519plus.native.0rtt.somekey#Germany"

        val profile = requireNotNull(ShareLink.parse(link))

        assertEquals("vless", profile.protocol)
        assertEquals("example.com", profile.address)
        assertEquals(443, profile.port)
        assertEquals("tcp", profile.transport)
        assertEquals("reality", profile.security)
        assertEquals("cdn.example.com", profile.sni)
        assertEquals("PUBKEY", profile.publicKey)
        assertEquals("abcd", profile.shortId)
        assertEquals(
            "mlkem768x25519plus.native.0rtt.somekey",
            profile.encryption,
        )
        assertEquals("Germany", profile.remark)
    }

    @Test
    fun `vless without encryption defaults to none`() {
        val link = "vless://uuid@1.2.3.4:8080?type=ws&path=%2Fws&host=cdn.example.com#WS"

        val profile = requireNotNull(ShareLink.parse(link))

        assertEquals("none", profile.encryption)
        assertEquals("ws", profile.transport)
        assertEquals("/ws", profile.path)
        assertEquals("cdn.example.com", profile.host)
    }

    @Test
    fun `xhttp and splithttp map to the xhttp transport`() {
        assertEquals(
            "xhttp",
            ShareLink.parse("vless://u@h:443?type=xhttp")?.transport,
        )
        assertEquals(
            "xhttp",
            ShareLink.parse("vless://u@h:443?type=splithttp")?.transport,
        )
    }

    @Test
    fun `hasOuterProtection rejects bare vless and accepts tls or encryption`() {
        val bare = requireNotNull(ShareLink.parse("vless://u@example.com:80?type=tcp"))
        val tls = requireNotNull(ShareLink.parse("vless://u@example.com:443?security=tls"))
        val encrypted = requireNotNull(
            ShareLink.parse("vless://u@example.com:80?encryption=mlkem768x25519plus.x"),
        )

        assertFalse(ShareLink.hasOuterProtection(bare))
        assertTrue(ShareLink.hasOuterProtection(tls))
        assertTrue(ShareLink.hasOuterProtection(encrypted))
        // Every non-VLESS protocol carries its own protection.
        assertTrue(ShareLink.hasOuterProtection(requireNotNull(ShareLink.parse("ss://YWVzLTI1Ni1nY206cGFzcw@1.2.3.4:8388"))))
    }

    @Test
    fun `vmess base64 payload is decoded`() {
        val json = """{"v":"2","ps":"NL","add":"nl.example.com","port":"8443","id":"uuid-1","aid":"0","net":"grpc","tls":"tls","path":"svc","host":"nl.example.com","sni":"nl.example.com"}"""
        val link = "vmess://" + b64(json)

        val profile = requireNotNull(ShareLink.parse(link))

        assertEquals("vmess", profile.protocol)
        assertEquals("nl.example.com", profile.address)
        assertEquals(8443, profile.port)
        assertEquals("uuid-1", profile.uuid)
        assertEquals("grpc", profile.transport)
        assertEquals("tls", profile.security)
        assertEquals("svc", profile.serviceName)
        assertEquals("NL", profile.remark)
    }

    @Test
    fun `vmess tcp tunnel keeps its http header obfuscation`() {
        // Real panel link for a "Tunnel" config: net=tcp, type=http.
        val json = """{"v":"2","ps":"Tunnel 1","add":"tpc.example.com","port":8093,"id":"uuid-1","aid":"0","net":"tcp","type":"http","path":"/","scy":"auto"}"""

        val profile = requireNotNull(ShareLink.parse("vmess://" + b64(json)))

        assertEquals("tcp", profile.transport)
        assertEquals("http", profile.headerType)
        assertEquals("/", profile.path)
    }

    @Test
    fun `vmess tcp without a header type stays plain tcp`() {
        val json = """{"v":"2","add":"a.example.com","port":"443","id":"uuid-1","net":"tcp"}"""

        val profile = requireNotNull(ShareLink.parse("vmess://" + b64(json)))

        assertEquals("tcp", profile.transport)
        assertEquals("none", profile.headerType)
    }

    @Test
    fun `vless headerType is parsed`() {
        val profile = requireNotNull(
            ShareLink.parse("vless://u@example.com:80?type=tcp&headerType=http&path=%2Fh&host=a.example.com"),
        )

        assertEquals("tcp", profile.transport)
        assertEquals("http", profile.headerType)
    }

    @Test
    fun `trojan defaults to tls and keeps the password`() {
        val link = "trojan://secret@tr.example.com:443?type=ws&path=%2Ft#Trojan"

        val profile = requireNotNull(ShareLink.parse(link))

        assertEquals("trojan", profile.protocol)
        assertEquals("secret", profile.password)
        assertEquals("tls", profile.security)
        assertEquals("ws", profile.transport)
        assertEquals("/t", profile.path)
    }

    @Test
    fun `shadowsocks sip002 base64 user info is decoded`() {
        val link = "ss://" + b64("aes-256-gcm:pa:ss+word") + "@ss.example.com:8388#SS"

        val profile = requireNotNull(ShareLink.parse(link))

        assertEquals("shadowsocks", profile.protocol)
        assertEquals("aes-256-gcm", profile.method)
        assertEquals("pa:ss+word", profile.password)
        assertEquals(8388, profile.port)
    }

    @Test
    fun `shadowsocks plain sip002 user info is accepted`() {
        val profile = requireNotNull(ShareLink.parse("ss://aes-128-gcm:p%40ss@ss.example.com:8388#Plain"))

        assertEquals("aes-128-gcm", profile.method)
        assertEquals("p@ss", profile.password)
        assertEquals("Plain", profile.remark)
    }

    @Test
    fun `unsupported and malformed links return null`() {
        assertNull(ShareLink.parse(""))
        assertNull(ShareLink.parse("http://example.com"))
        assertNull(ShareLink.parse("vless://uuid@example.com"))
        assertNull(ShareLink.parse("vless://uuid@example.com:0"))
        assertNull(ShareLink.parse("vmess://not-base64!!!"))
    }

    @Test
    fun `ipv6 authority is parsed`() {
        val profile = ShareLink.parse("vless://uuid@[2001:db8::1]:443?security=tls")
        assertNotNull(profile)
        assertEquals("2001:db8::1", profile!!.address)
        assertEquals(443, profile.port)
    }
}
