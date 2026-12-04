package com.magsin.vpn.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Anti-DPI fragmentation and the tunnel-verification building blocks. */
class FragmentConfigTest {

    private fun profile() = XrayProfile(
        protocol = "vless",
        address = "edge.example.com",
        port = 443,
        uuid = "11111111-2222-3333-4444-555555555555",
        transport = "ws",
        security = "tls",
        path = "/ws",
        host = "edge.example.com",
        sni = "edge.example.com",
    )

    private fun outboundTags(config: String): List<String> {
        val outbounds = JSONObject(config).getJSONArray("outbounds")
        return (0 until outbounds.length()).map { outbounds.getJSONObject(it).getString("tag") }
    }

    private fun proxy(config: String): JSONObject {
        val outbounds = JSONObject(config).getJSONArray("outbounds")
        for (index in 0 until outbounds.length()) {
            val item = outbounds.getJSONObject(index)
            if (item.optString("tag") == "proxy") return item
        }
        error("no proxy outbound")
    }

    @Test
    fun `fragment mode chains the fragment outbound through dialerProxy`() {
        val config = XrayConfigBuilder.build(profile(), fragment = FragmentMode.MEDIUM)
        assertTrue(outboundTags(config).contains("fragment"))

        val stream = proxy(config).getJSONObject("streamSettings")
        assertEquals("fragment", stream.getJSONObject("sockopt").getString("dialerProxy"))

        val fragment = JSONObject(config).getJSONArray("outbounds")
            .let { array ->
                (0 until array.length())
                    .map { array.getJSONObject(it) }
                    .first { it.optString("tag") == "fragment" }
            }
        assertEquals("fragment", fragment.getString("protocol"))
        assertEquals("tlshello", fragment.getJSONObject("settings").getString("packets"))
    }

    @Test
    fun `off leaves the config without a fragment outbound or sockopt`() {
        val config = XrayConfigBuilder.build(profile())
        assertFalse(outboundTags(config).contains("fragment"))
        assertFalse(proxy(config).getJSONObject("streamSettings").has("sockopt"))
    }

    @Test
    fun `every fragment strength produces a usable fragment outbound`() {
        FragmentMode.entries.filter { it != FragmentMode.OFF }.forEach { mode ->
            val config = XrayConfigBuilder.build(profile(), fragment = mode)
            assertTrue("missing fragment for $mode", outboundTags(config).contains("fragment"))
            assertFalse(proxy(config).getJSONObject("streamSettings").isEmpty)
        }
    }

    @Test
    fun `diagnostics redact links and identifiers`() {
        val raw = "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443?type=ws#DE"
        val redacted = TunnelDiagnostics.redact("using $raw")
        assertFalse(redacted.contains("11111111-2222"))
        assertFalse(redacted.contains("vless://"))
    }
}
