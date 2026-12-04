package com.magsin.vpn.vpn

/**
 * Stable, language-neutral failure codes produced by the tunnel.
 *
 * The service runs outside the Compose tree (no access to the current
 * language), so it reports a code and the UI renders the message.
 */
object VpnErrorCode {
    const val INVALID_LINK = "invalid_link"
    const val UNSUPPORTED_CONFIG = "unsupported_config"
    const val NO_ENCRYPTION = "no_encryption"
    const val TUN_FAILED = "tun_failed"
    const val CONNECT_FAILED = "connect_failed"

    /**
     * The core started but nothing flows through it: the handshake or the
     * transport framing does not match what the server expects.
     */
    const val NO_TRAFFIC = "no_traffic"

    const val SERVICE_START_FAILED = "service_start_failed"
    const val RECONNECT_FAILED = "reconnect_failed"
    const val NETWORK_LOST = "network_lost"

    /** The panel refused a second simultaneous connection for this account. */
    const val DEVICE_LIMIT = "device_limit"
}

/** A tunnel failure: the code plus an optional technical detail for the user. */
data class VpnFailure(val code: String, val detail: String? = null)
