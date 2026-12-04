package com.magsin.vpn.vpn

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds an Xray-core JSON config for a TUN-fronted connection.
 *
 * The TUN inbound takes its file descriptor from the `xray.tun.fd` environment
 * variable, which libv2ray sets from the `tunFd` argument of `startLoop`.
 *
 * DNS is deliberately not configured here: VpnService sets the TUN's DNS
 * servers, so port-53 traffic arrives through the tunnel and is proxied like
 * any other UDP - there is nothing to leak.
 */
object XrayConfigBuilder {

    private const val TAG_PROXY = "proxy"
    private const val TAG_TUN = "tun-in"

    fun build(profile: XrayProfile, mtu: Int = 1500): String {
        val config = JSONObject()

        config.put("log", JSONObject().put("loglevel", "warning"))

        config.put("inbounds", JSONArray().put(tunInbound(mtu)))

        config.put(
            "outbounds",
            JSONArray()
                .put(proxyOutbound(profile))
                // Kept last so a future routing rule can fall back to direct.
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom")),
        )

        config.put(
            "routing",
            JSONObject()
                .put("domainStrategy", "AsIs")
                .put(
                    "rules",
                    JSONArray().put(
                        JSONObject()
                            .put("type", "field")
                            .put("network", "tcp,udp")
                            .put("outboundTag", TAG_PROXY),
                    ),
                ),
        )

        return config.toString()
    }

    private fun tunInbound(mtu: Int): JSONObject = JSONObject()
        .put("tag", TAG_TUN)
        .put("protocol", "tun")
        .put(
            "settings",
            JSONObject()
                // The core needs a device name even when the fd is supplied by
                // VpnService; without it, tun setup fails at startup.
                .put("name", "xray0")
                .put("mtu", mtu)
                .put("userLevel", 0),
        )
        .put(
            "sniffing",
            JSONObject()
                .put("enabled", true)
                .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                // routeOnly keeps the original destination for routing while
                // still reporting the sniffed domain.
                .put("routeOnly", true),
        )

    private fun proxyOutbound(profile: XrayProfile): JSONObject {
        val outbound = JSONObject()
            .put("tag", TAG_PROXY)

        when (profile.protocol) {
            "vless" -> {
                outbound.put("protocol", "vless")
                val user = JSONObject()
                    .put("id", profile.uuid)
                    // Must be the link's own value: VLESS Encryption strings
                    // (mlkem768x25519plus...) live here, and "none" is only
                    // valid for TLS/Reality or private peers.
                    .put("encryption", profile.encryption.ifBlank { "none" })
                // VLESS Encryption and flow (XTLS Vision) are mutually exclusive.
                if (profile.flow.isNotBlank() && profile.encryption.equals("none", true)) {
                    user.put("flow", profile.flow)
                }

                outbound.put(
                    "settings",
                    JSONObject().put(
                        "vnext",
                        JSONArray().put(
                            JSONObject()
                                .put("address", profile.address)
                                .put("port", profile.port)
                                .put("users", JSONArray().put(user)),
                        ),
                    ),
                )
            }

            "vmess" -> {
                outbound.put("protocol", "vmess")
                outbound.put(
                    "settings",
                    JSONObject().put(
                        "vnext",
                        JSONArray().put(
                            JSONObject()
                                .put("address", profile.address)
                                .put("port", profile.port)
                                .put(
                                    "users",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("id", profile.uuid)
                                            .put("alterId", profile.alterId)
                                            .put("security", "auto"),
                                    ),
                                ),
                        ),
                    ),
                )
            }

            "trojan" -> {
                outbound.put("protocol", "trojan")
                outbound.put(
                    "settings",
                    JSONObject().put(
                        "servers",
                        JSONArray().put(
                            JSONObject()
                                .put("address", profile.address)
                                .put("port", profile.port)
                                .put("password", profile.password),
                        ),
                    ),
                )
            }

            "shadowsocks" -> {
                outbound.put("protocol", "shadowsocks")
                outbound.put(
                    "settings",
                    JSONObject().put(
                        "servers",
                        JSONArray().put(
                            JSONObject()
                                .put("address", profile.address)
                                .put("port", profile.port)
                                .put("method", profile.method)
                                .put("password", profile.password)
                                .put("uot", true),
                        ),
                    ),
                )
            }

            else -> error("Unsupported protocol for the core: ${profile.protocol}")
        }

        outbound.put("streamSettings", streamSettings(profile))
        return outbound
    }

    private fun tcpHeaderSettings(profile: XrayProfile): JSONObject {
        val header = JSONObject().put("type", profile.headerType)

        if (profile.headerType == "http") {
            header.put(
                "request",
                JSONObject()
                    .put("version", "1.1")
                    .put("method", "GET")
                    .put("path", JSONArray().put(profile.path.ifBlank { "/" }))
                    .put(
                        "headers",
                        JSONObject().put(
                            // The Host header decides which vhost the server
                            // answers as, so it must match the link, not the IP.
                            "Host",
                            JSONArray().put(profile.host.ifBlank { profile.address }),
                        ),
                    ),
            )
        }

        return JSONObject().put("header", header)
    }

    private fun streamSettings(profile: XrayProfile): JSONObject {
        val stream = JSONObject().put("network", profile.transport)

        when (profile.security) {
            "tls" -> stream.put(
                "security",
                "tls",
            ).put(
                "tlsSettings",
                JSONObject().apply {
                    put("serverName", profile.sni.ifBlank { profile.host })
                    put("fingerprint", profile.fingerprint)
                    put("allowInsecure", false)
                },
            )

            "reality" -> stream.put(
                "security",
                "reality",
            ).put(
                "realitySettings",
                JSONObject().apply {
                    put("serverName", profile.sni)
                    put("fingerprint", profile.fingerprint)
                    put("publicKey", profile.publicKey)
                    put("shortId", profile.shortId)
                    put("spiderX", "/")
                },
            )

            else -> stream.put("security", "none")
        }

        when (profile.transport) {
            // Bare TCP sends the proxy protocol as-is. A link with
            // headerType=http/srtp is not bare: the server expects each frame
            // dressed as an HTTP request (VMess "Tunnel" configs), so omitting
            // tcpSettings makes the tunnel connect and then carry nothing.
            "tcp" -> if (profile.headerType == "http" || profile.headerType == "srtp") {
                stream.put("tcpSettings", tcpHeaderSettings(profile))
            }

            "ws" -> stream.put(
                "wsSettings",
                JSONObject().apply {
                    put("path", profile.path.ifBlank { "/" })
                    if (profile.host.isNotBlank()) {
                        put("headers", JSONObject().put("Host", profile.host))
                    }
                },
            )

            "grpc" -> stream.put(
                "grpcSettings",
                JSONObject().put(
                    "serviceName",
                    profile.serviceName.ifBlank { profile.path },
                ),
            )

            "xhttp" -> stream.put(
                "xhttpSettings",
                JSONObject().apply {
                    put("path", profile.path.ifBlank { "/" })
                    if (profile.host.isNotBlank()) put("host", profile.host)
                },
            )

            "httpupgrade" -> stream.put(
                "httpupgradeSettings",
                JSONObject().apply {
                    put("path", profile.path.ifBlank { "/" })
                    put("host", profile.host)
                },
            )

            "http" -> stream.put(
                "httpSettings",
                JSONObject().apply {
                    put("path", profile.path.ifBlank { "/" })
                    if (profile.host.isNotBlank()) {
                        put("host", JSONArray().put(profile.host))
                    }
                },
            )
        }

        return stream
    }
}
