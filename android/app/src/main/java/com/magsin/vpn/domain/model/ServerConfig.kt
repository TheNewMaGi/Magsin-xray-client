package com.magsin.vpn.domain.model

/**
 * One server/config from the user's subscription.
 *
 * [rawLink] is the original share link (vless://, vmess://, ...). It is the only
 * thing the VPN core needs; the other fields exist purely for the UI.
 */
data class ServerConfig(
    val id: String,
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int?,
    val transport: String,
    val security: String,
    val countryCode: String,
    val rawLink: String,
    val pingMs: Int? = null,
) {
    /** "VLESS · Reality" style label used in the list. */
    val protocolLabel: String
        get() {
            val proto = protocol.uppercase()
            val sec = when (security) {
                "reality" -> "Reality"
                "tls" -> "TLS"
                else -> transport.uppercase()
            }
            return "$proto · $sec"
        }
}
