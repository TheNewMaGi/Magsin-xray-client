package com.magsin.vpn.data.ping

import android.content.Context
import android.util.Log
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.vpn.XrayConfigBuilder
import com.magsin.vpn.vpn.XrayProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Latency measurement.
 *
 * The number shown in the Servers list must be the delay a user actually gets,
 * i.e. a full HTTP round trip *through the proxy*. That is what v2rayNG's
 * "real delay" does, and it is why the old probe was wrong: it opened a plain
 * socket to the proxy port and sent an HTTP request at a VLESS/Trojan listener,
 * which either timed out or measured something that is not the tunnel path.
 *
 * [Libv2ray.measureOutboundDelay] builds a temporary core from the same config
 * the tunnel uses (including TLS/Reality/WebSocket), sends the request through
 * that outbound and returns the round trip in ms. No tun and no running core is
 * involved, so it is safe to call while the VPN is up.
 */
@Singleton
class PingUtil @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettings: AppSettings,
) {

    /** libv2ray sets process-wide environment; initialise it once. */
    private val envReady = AtomicBoolean(false)

    /** Real delay through the proxy, in ms; null when the server did not answer. */
    suspend fun measureDelay(profile: XrayProfile, timeoutHintMs: Int = TIMEOUT_HINT_MS): Int? =
        withContext(Dispatchers.IO) {
            if (profile.address.isBlank() || profile.port <= 0) return@withContext null

            // A dead host fails the TCP handshake in about a second; checking
            // that first avoids spinning up a core for every unreachable entry.
            if (measureTcp(profile.address, profile.port, timeoutHintMs) == null) {
                return@withContext null
            }

            ensureEnv()
            // Probe with the same fragmentation the tunnel would use: a config
            // that only passes with fragmentation must not look dead here.
            val config = runCatching {
                XrayConfigBuilder.build(profile, fragment = appSettings.fragmentMode.value)
            }.getOrNull() ?: return@withContext null

            runCatching {
                val delay = Libv2ray.measureOutboundDelay(config, TEST_URL)
                if (delay > 0) delay.toInt() else null
            }.onFailure {
                // A server that refuses the test URL still gets a TCP number
                // from the caller instead of an unexplained dash.
                Log.w(TAG, "real delay failed for ${profile.address}", it)
            }.getOrNull()
        }

    /** TCP handshake time in ms, or null when unreachable. */
    suspend fun measureTcp(address: String, port: Int, timeoutMs: Int = 2000): Int? =
        withContext(Dispatchers.IO) {
            if (address.isBlank() || port <= 0) return@withContext null

            val started = System.currentTimeMillis()
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                    (System.currentTimeMillis() - started).toInt()
                }
            }.getOrNull()
        }

    /**
     * Cheap liveness probe used by the tunnel supervisor: can we still open a
     * socket to the server? Runs outside the tunnel (our package is excluded),
     * so it measures the real upstream path.
     */
    suspend fun isReachable(address: String, port: Int, timeoutMs: Int = 3000): Boolean =
        withContext(Dispatchers.IO) {
            if (address.isBlank() || port <= 0) return@withContext false
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                }
                true
            }.getOrDefault(false)
        }

    /**
     * The core reads its geo assets and certificates from the app directory;
     * without this the temporary instance cannot resolve files on Android.
     */
    private fun ensureEnv() {
        if (!envReady.compareAndSet(false, true)) return
        runCatching { Libv2ray.initCoreEnv(context.filesDir.absolutePath, "") }
            .onFailure { Log.e(TAG, "initCoreEnv failed", it) }
    }

    private companion object {
        const val TAG = "MagsinPing"

        /**
         * 204 endpoint used by v2rayNG and most clients: tiny, CDN-cached and
         * returns an empty body, so the measured time is the proxy path.
         */
        const val TEST_URL = "https://www.gstatic.com/generate_204"

        const val TIMEOUT_HINT_MS = 2500
    }
}
