package com.magsin.vpn.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderTest {

    private fun profile(
        protocol: String = "vless",
        encryption: String = "none",
        flow: String = "",
        transport: String = "tcp",
        security: String = "tls",
        headerType: String = "none",
    ) = XrayProfile(
        protocol = protocol,
        address = "example.com",
        port = 443,
        uuid = "uuid-1",
        password = "secret",
        method = "aes-256-gcm",
        flow = flow,
        encryption = encryption,
        transport = transport,
        security = security,
        headerType = headerType,
        sni = "cdn.example.com",
        host = "cdn.example.com",
        path = "/path",
        publicKey = "PUBKEY",
        shortId = "abcd",
    )

    private fun outbound(config: String): JSONObject {
        val root = JSONObject(config)
        return root.getJSONArray("outbounds").getJSONObject(0)
    }

    private fun user(config: String): JSONObject =
        outbound(config)
            .getJSONObject("settings")
            .getJSONArray("vnext")
            .getJSONObject(0)
            .getJSONArray("users")
            .getJSONObject(0)

    @Test
    fun `tun inbound uses the fd name the core expects`() {
        val root = JSONObject(XrayConfigBuilder.build(profile()))
        val inbound = root.getJSONArray("inbounds").getJSONObject(0)

        assertEquals("tun", inbound.getString("protocol"))
        assertEquals("xray0", inbound.getJSONObject("settings").getString("name"))
        assertEquals(1500, inbound.getJSONObject("settings").getInt("mtu"))
    }

    @Test
    fun `vless encryption from the link is preserved`() {
        val config = XrayConfigBuilder.build(
            profile(encryption = "mlkem768x25519plus.native.0rtt.key"),
        )

        assertEquals(
            "mlkem768x25519plus.native.0rtt.key",
            user(config).getString("encryption"),
        )
    }

    @Test
    fun `flow is emitted only when encryption is none`() {
        val withFlow = XrayConfigBuilder.build(profile(flow = "xtls-rprx-vision"))
        assertTrue(user(withFlow).has("flow"))
        assertEquals("xtls-rprx-vision", user(withFlow).getString("flow"))

        val encrypted = XrayConfigBuilder.build(
            profile(flow = "xtls-rprx-vision", encryption = "mlkem768x25519plus.key"),
        )
        assertFalse(user(encrypted).has("flow"))
    }

    @Test
    fun `xhttp produces xhttpSettings`() {
        val stream = outbound(XrayConfigBuilder.build(profile(transport = "xhttp")))
            .getJSONObject("streamSettings")

        assertEquals("xhttp", stream.getString("network"))
        val settings = stream.getJSONObject("xhttpSettings")
        assertEquals("/path", settings.getString("path"))
        assertEquals("cdn.example.com", settings.getString("host"))
    }

    @Test
    fun `tcp tunnel emits http header settings`() {
        val stream = outbound(
            XrayConfigBuilder.build(
                profile(protocol = "vmess", transport = "tcp", security = "none", headerType = "http"),
            ),
        ).getJSONObject("streamSettings")

        assertEquals("tcp", stream.getString("network"))
        val header = stream.getJSONObject("tcpSettings").getJSONObject("header")
        assertEquals("http", header.getString("type"))
        val request = header.getJSONObject("request")
        assertEquals("/path", request.getJSONArray("path").getString(0))
        assertEquals(
            "cdn.example.com",
            request.getJSONObject("headers").getJSONArray("Host").getString(0),
        )
    }

    @Test
    fun `plain tcp emits no tcpSettings`() {
        val stream = outbound(
            XrayConfigBuilder.build(profile(transport = "tcp", security = "none")),
        ).getJSONObject("streamSettings")

        assertEquals("tcp", stream.getString("network"))
        assertFalse(stream.has("tcpSettings"))
    }

    @Test
    fun `reality settings carry the public key and short id`() {
        val stream = outbound(XrayConfigBuilder.build(profile(security = "reality")))
            .getJSONObject("streamSettings")

        assertEquals("reality", stream.getString("security"))
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("PUBKEY", reality.getString("publicKey"))
        assertEquals("abcd", reality.getString("shortId"))
        assertEquals("cdn.example.com", reality.getString("serverName"))
    }

    @Test
    fun `vmess outbound keeps alterId and security`() {
        val config = XrayConfigBuilder.build(profile(protocol = "vmess"))
        val outbound = outbound(config)

        assertEquals("vmess", outbound.getString("protocol"))
        val vmessUser = outbound.getJSONObject("settings")
            .getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals(0, vmessUser.getInt("alterId"))
        assertEquals("auto", vmessUser.getString("security"))
    }

    @Test
    fun `trojan and shadowsocks carry their credentials`() {
        val trojan = outbound(XrayConfigBuilder.build(profile(protocol = "trojan")))
        assertEquals(
            "secret",
            trojan.getJSONObject("settings")
                .getJSONArray("servers").getJSONObject(0).getString("password"),
        )

        val ss = outbound(XrayConfigBuilder.build(profile(protocol = "shadowsocks")))
        val server = ss.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("aes-256-gcm", server.getString("method"))
        assertEquals("secret", server.getString("password"))
    }

    @Test
    fun `routing sends everything to the proxy`() {
        val root = JSONObject(XrayConfigBuilder.build(profile()))
        val rule = root.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)

        assertEquals("proxy", rule.getString("outboundTag"))
        assertNotNull(root.getJSONArray("outbounds").getJSONObject(1))
    }
}
