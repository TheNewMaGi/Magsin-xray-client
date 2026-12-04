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
    private const val TAG_FRAGMENT = "fragment"

    fun build(
        profile: XrayProfile,
        mtu: Int = 1500,
        fragment: FragmentMode = FragmentMode.OFF,
    ): String {
        val config = JSONObject()

        config.put("log", JSONObject().put("loglevel", "warning"))

        config.put("inbounds", JSONArray().put(tunInbound(mtu)))

        val outbounds = JSONArray().put(proxyOutbound(profile, fragment))
        // The fragment outbound only exists when the user turned it on; it is
        // chained in through sockopt.dialerProxy on the proxy outbound.
        if (fragment != FragmentMode.OFF) {
            outbounds.put(fragmentOutbound(fragment))
        }
        config.put(
            "outbounds",
            // Kept last so a future routing rule can fall back to direct.
            outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom")),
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

    /**
     * Splits the TLS ClientHello so DPI cannot match the SNI in one packet.
     *
     * This is Xray's `fragment` outbound: `packets: tlshello` asks the core to
     * fragment the handshake itself, `length`/`interval` set how.
     */
    private fun fragmentOutbound(mode: FragmentMode): JSONObject {
        val (length, interval) = when (mode) {
            FragmentMode.LIGHT -> "1-3" to "1-2"
            FragmentMode.MEDIUM -> "5-10" to "1-2"
            FragmentMode.STRONG -> "100-200" to "10-20"
            FragmentMode.OFF -> "1-3" to "1-2"
        }

        return JSONObject()
            .put("tag", TAG_FRAGMENT)
            .put("protocol", "fragment")
            .put(
                "settings",
                JSONObject()
                    .put("packets", "tlshello")
                    .put("length", length)
                    .put("interval", interval),
            )
    }

    private fun proxyOutbound(profile: XrayProfile, fragment: FragmentMode = FragmentMode.OFF): JSONObject {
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
                // VLESS Encryption and flow (XTLS Vision) are mutually
                // exclusive, and Vision only exists inside TLS/Reality - the
                // core refuses the config when flow is set on bare TCP.
                if (
                    profile.flow.isNotBlank() &&
                    profile.encryption.equals("none", true) &&
                    profile.security != "none"
                ) {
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
                                            // `scy` from the link; auto negotiates
                                            // when the panel does not pin one.
                                            .put(
                                                "security",
                                                profile.vmessSecurity.ifBlank { "auto" },
                                            ),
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

        val stream = streamSettings(profile)
        if (fragment != FragmentMode.OFF) {
            // Route this outbound's TCP dials through the fragment chained
            // outbound (TCP only; UDP is not fragmented this way).
            stream.put("sockopt", JSONObject().put("dialerProxy", TAG_FRAGMENT))
        }
        outbound.put("streamSettings", stream)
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
                    put("allowInsecure", profile.allowInsecure)
                    if (profile.alpn.isNotBlank()) {
                        put(
                            "alpn",
                            JSONArray(
                                profile.alpn.split(',')
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() },
                            ),
                        )
                    }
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
                    put("spiderX", profile.spiderX.ifBlank { "/" })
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
                JSONObject().apply {
                    put("serviceName", profile.serviceName.ifBlank { profile.path })
                    // gRPC multi mode multiplexes several streams over one
                    // HTTP/2 connection; the server must have it enabled too.
                    if (profile.grpcMode.contains("multi", ignoreCase = true)) {
                        put("multiMode", true)
                    }
                },
            )

            "kcp" -> stream.put(
                "kcpSettings",
                JSONObject().apply {
                    put("mtu", 1350)
                    put("tti", 50)
                    put("uplinkCapacity", 5)
                    put("downlinkCapacity", 20)
                    put("congestion", false)
                    put("readBufferSize", 2)
                    put("writeBufferSize", 2)
                    // mKCP obfuscation ("wechat-video", "dtls", ...) is part
                    // of the transport; a mismatch makes the stream unreadable.
                    put("header", JSONObject().put("type", profile.headerType))
                    if (profile.seed.isNotBlank()) put("seed", profile.seed)
                },
            )

            "quic" -> stream.put(
                "quicSettings",
                JSONObject().apply {
                    put("security", "none")
                    put("key", "")
                    put("header", JSONObject().put("type", profile.headerType))
                },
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

            // HTTP/1.1 obfuscation and HTTP/2 share the settings object but are
            // different networks; mixing them up breaks the handshake.
            "http", "h2" -> stream.put(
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
