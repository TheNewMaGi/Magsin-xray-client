package com.magsin.vpn.vpn

import android.content.Context
import android.util.Log
import com.magsin.vpn.data.prefs.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Where a connection attempt stopped, from the cheapest check to the tunnel. */
enum class ProbeStage {
    /** The share link could not be parsed into an outbound. */
    PARSE,

    /** The server's TCP port does not answer. */
    TCP,

    /** TCP works but the proxy handshake / TLS / framed transport fails. */
    HANDSHAKE,

    /** Everything works: an HTTP request came back through the proxy. */
    OK,
}

data class ProbeResult(
    val stage: ProbeStage,
    val tcpMs: Int? = null,
    val proxyMs: Int? = null,
    val detail: String? = null,
) {
    val ok: Boolean get() = stage == ProbeStage.OK
}

/**
 * Probes one config in the same stages a real connection goes through, so the
 * UI can say *where* it broke instead of "could not connect".
 *
 * The last stage uses libv2ray's temporary core with the very config the tunnel
 * would run: if the core cannot send an HTTP request through that outbound, the
 * tunnel would come up and carry nothing - the exact failure that used to be
 * invisible.
 */
@Singleton
class ConfigProbe @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettings: AppSettings,
) {
    private val envReady = AtomicBoolean(false)

    suspend fun probe(profile: XrayProfile?, timeoutMs: Int = TIMEOUT_MS): ProbeResult =
        withContext(Dispatchers.IO) {
            if (profile == null || profile.address.isBlank() || profile.port <= 0) {
                return@withContext ProbeResult(ProbeStage.PARSE, detail = "unparsed link")
            }

            val tcpMs = measureTcp(profile.address, profile.port, timeoutMs)
                ?: return@withContext ProbeResult(
                    ProbeStage.TCP,
                    detail = "${profile.address}:${profile.port} unreachable",
                )

            // Same fragmentation the tunnel uses: a config that only passes
            // with it must not fail verification.
            val config = runCatching {
                XrayConfigBuilder.build(profile, fragment = appSettings.fragmentMode.value)
            }.getOrElse { error ->
                return@withContext ProbeResult(
                    ProbeStage.PARSE,
                    tcpMs = tcpMs,
                    detail = error.message,
                )
            }

            ensureEnv()

            val result = runCatching { Libv2ray.measureOutboundDelay(config, TEST_URL) }
            val delay = result.getOrNull()

            if (delay != null && delay > 0) {
                ProbeResult(ProbeStage.OK, tcpMs = tcpMs, proxyMs = delay.toInt())
            } else {
                val detail = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: "no reply through the proxy"
                Log.w(TAG, "proxy probe failed: $detail")
                ProbeResult(ProbeStage.HANDSHAKE, tcpMs = tcpMs, detail = detail)
            }
        }

    private suspend fun measureTcp(address: String, port: Int, timeoutMs: Int): Int? =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                    (System.currentTimeMillis() - started).toInt()
                }
            }.getOrNull()
        }

    private fun ensureEnv() {
        if (!envReady.compareAndSet(false, true)) return
        runCatching { Libv2ray.initCoreEnv(context.filesDir.absolutePath, "") }
            .onFailure { Log.e(TAG, "initCoreEnv failed", it) }
    }

    private companion object {
        const val TAG = "MagsinProbe"
        const val TIMEOUT_MS = 2500
        const val TEST_URL = "https://www.gstatic.com/generate_204"
    }
}
