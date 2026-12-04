package com.magsin.vpn.vpn

/**
 * Live throughput of the tunnel plus the totals since the tunnel came up.
 *
 * Totals are accumulated from the same per-second deltas as the rates, so they
 * cover exactly the connected session (device-wide counters, as libv2ray does
 * not expose per-outbound byte counters through its Java API).
 */
data class TrafficSnapshot(
    val downloadBytesPerSecond: Long = 0,
    val uploadBytesPerSecond: Long = 0,
    val sessionDownloadBytes: Long = 0,
    val sessionUploadBytes: Long = 0,
) {
    companion object {
        val Empty = TrafficSnapshot()
    }
}

/**
 * The supervisor moved to another server on its own (the previous one stopped
 * answering). Shown as a notice, not as an error: the tunnel is up.
 */
data class ServerSwitch(val from: String, val to: String)

/** Result of a connect attempt that needs no UI dialog. */
sealed interface VpnActionResult {
    data object Started : VpnActionResult
    data class Failed(val message: String) : VpnActionResult
}
