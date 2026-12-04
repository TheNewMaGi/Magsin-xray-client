package com.magsin.vpn.vpn

import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.domain.model.ConnectionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * TUN-based VPN service.
 *
 * It does not implement any tunnelling itself: the packet path is
 *
 *   apps -> TUN (this service) -> Xray core (libv2ray) -> server
 *
 * The established TUN file descriptor is handed to the Xray core, whose `tun`
 * inbound reads from the `xray.tun.fd` environment variable that libv2ray sets
 * from the `tunFd` argument.
 *
 * A tunnel is only reported as connected after [ConfigProbe] has pushed a real
 * HTTP request through the same outbound: "core is running" alone used to mean
 * "connected with no traffic" for configs the server could not match.
 */
@AndroidEntryPoint
class MagsinVpnService : VpnService() {

    @Inject
    lateinit var vpnManager: VpnManager

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    lateinit var appSettings: AppSettings

    @Inject
    lateinit var configProbe: ConfigProbe

    private var tunInterface: ParcelFileDescriptor? = null
    private val core = XrayCore()
    private var coreStarted = false
    private var tornDown = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var notificationJob: Job? = null

    /**
     * Bumped on every start/teardown so a slow verification (or a stale probe)
     * can never publish state for a tunnel that has already been replaced.
     */
    @Volatile
    private var generation = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                teardown(stopSelf = true, startId = startId)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val rawLink = intent.getStringExtra(EXTRA_RAW_LINK)
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME)

                if (rawLink.isNullOrBlank()) {
                    // Restore path: the system (always-on) or a sticky restart
                    // asked for the service without naming a config.
                    if (!restoreLastTunnel(startId)) return START_NOT_STICKY
                    return START_STICKY
                }

                startTunnel(rawLink, serverName ?: "Magsin")
                return START_STICKY
            }
        }

        // No action at all: this is the system starting an always-on VPN.
        if (restoreLastTunnel(startId)) return START_STICKY

        return START_NOT_STICKY
    }

    /** Restarts the last config, used by always-on VPN and sticky restarts. */
    private fun restoreLastTunnel(startId: Int): Boolean {
        val rawLink = appSettings.lastLink()
        if (rawLink.isNullOrBlank()) {
            vpnManager.onConnectFailed(VpnErrorCode.INVALID_LINK)
            teardown(stopSelf = true, startId = startId)
            return false
        }

        startTunnel(rawLink, appSettings.lastServerName() ?: "Magsin")
        return true
    }

    private fun startTunnel(rawLink: String, serverName: String) {
        // A second START (reconnect racing a sticky restart) must never leave
        // the previous TUN interface and core running: that would be two
        // tunnels and a leaked descriptor.
        stopCore()

        tornDown = false
        val token = ++generation

        // xray.location.asset must be set before the core is constructed.
        core.initEnv(applicationContext)

        notificationHelper.ensureChannel()
        startForeground(
            NotificationHelper.NOTIFICATION_ID,
            notificationHelper.build(serverName),
        )

        TunnelDiagnostics.log("connect", "start $serverName")
        val profile = ShareLink.parse(rawLink)
        if (profile == null) {
            TunnelDiagnostics.log("parse", "link could not be parsed")
            failWith(VpnErrorCode.UNSUPPORTED_CONFIG)
            return
        }

        TunnelDiagnostics.log(
            "parse",
            "${profile.protocol} ${profile.address}:${profile.port} " +
                "net=${profile.transport} sec=${profile.security} " +
                "hdr=${profile.headerType}",
        )

        if (!ShareLink.hasOuterProtection(profile) && !isPrivateAddress(profile.address)) {
            // Xray-core >= 26.7.11 refuses this itself, with an English
            // config-time error; report it in the user's language instead.
            failWith(VpnErrorCode.NO_ENCRYPTION)
            return
        }

        val fragment = appSettings.fragmentMode.value
        if (fragment != FragmentMode.OFF) {
            TunnelDiagnostics.log("fragment", fragment.name)
        }

        val descriptor = try {
            establishTun()
        } catch (t: Throwable) {
            Log.e(TAG, "establish failed", t)
            null
        }

        if (descriptor == null) {
            TunnelDiagnostics.log("tun", "establish returned null")
            failWith(VpnErrorCode.TUN_FAILED)
            return
        }

        try {
            // The descriptor stays owned by this service: the core only borrows
            // the raw fd. Android keeps the VPN key in the status bar for as
            // long as *any* descriptor for the TUN device is open, so handing
            // ownership to the native core used to leave the key behind when
            // the core did not close it promptly on stop.
            tunInterface = descriptor
            core.start(XrayConfigBuilder.build(profile, fragment = fragment), descriptor.fd)
            coreStarted = true
            TunnelDiagnostics.log("core", "started")
        } catch (t: Throwable) {
            Log.e(TAG, "core start failed", t)
            TunnelDiagnostics.log("core", "start failed: ${t.message}")
            runCatching { descriptor.close() }
            tunInterface = null
            val detail = t.message?.takeIf { it.isNotBlank() }?.take(160)
            failWith(VpnErrorCode.CONNECT_FAILED, detail)
            return
        }

        verifyTunnel(profile, serverName, token)
    }

    /**
     * Confirms the tunnel actually carries data before telling the UI it is up.
     *
     * The check runs the same outbound in a temporary core (our own package is
     * excluded from the TUN, so an in-process HTTP request would bypass the
     * tunnel). If that request cannot get through, the server expects a
     * transport/header the config does not produce - a failure the user used to
     * see as "connected" with nothing working.
     */
    private fun verifyTunnel(profile: XrayProfile, serverName: String, token: Int) {
        scope.launch {
            var result = configProbe.probe(profile)
            // A slow-but-healthy server must not be torn down: give it one
            // more, longer chance before declaring the config dead.
            if (!result.ok && result.stage == ProbeStage.HANDSHAKE) {
                TunnelDiagnostics.log("probe", "retry with a longer timeout")
                delay(1200)
                result = configProbe.probe(profile, timeoutMs = 6000)
            }
            if (token != generation || tornDown) return@launch

            val summary = buildString {
                append(result.stage.name.lowercase())
                result.tcpMs?.let { append(" tcp=").append(it).append("ms") }
                result.proxyMs?.let { append(" proxy=").append(it).append("ms") }
                result.detail?.let { append(" (").append(it.take(120)).append(")") }
            }
            TunnelDiagnostics.log("probe", summary)

            if (result.ok) {
                vpnManager.onConnected()
                startNotificationUpdates(serverName)
            } else {
                failWith(VpnErrorCode.NO_TRAFFIC, result.detail?.take(120))
            }
        }
    }

    private fun isPrivateAddress(address: String): Boolean {
        val host = address.trim().lowercase()
        if (host.isEmpty()) return true
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan")) return true
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
            host.startsWith("169.254.") || host.startsWith("::1")
        ) {
            return true
        }
        if (host.startsWith("172.")) {
            val second = host.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    private fun establishTun(): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Magsin VPN")
            .setMtu(MTU)
            .addAddress(TUN_IPV4, 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(DNS_PRIMARY)
            .addDnsServer(DNS_SECONDARY)
            // Kill switch: block every packet the tunnel cannot carry, so a
            // crash or drop never leaks traffic over the raw connection.
            .setBlocking(appSettings.killSwitch.value)

        // IPv6 leak: with only an IPv4 route, every IPv6 flow of every app
        // bypasses the tunnel on a dual-stack network. Capturing ::/0 sends it
        // into the tunnel; if the server cannot carry it, the request fails
        // closed instead of leaking the user's real address.
        if (appSettings.blockIpv6.value) {
            runCatching {
                builder.addAddress(TUN_IPV6, 128)
                builder.addRoute("::", 0)
            }.onFailure { Log.w(TAG, "could not add the IPv6 route", it) }
        }

        // Keep the app's own sockets (including the core's upstream) out of the
        // tunnel, otherwise traffic would loop back into the TUN.
        runCatching { builder.addDisallowedApplication(packageName) }
            .onFailure {
                if (it !is PackageManager.NameNotFoundException) {
                    Log.w(TAG, "could not exclude own package", it)
                }
            }

        // Split tunnelling: exclude the packages the user selected. With an
        // empty selection this is a no-op (full tunnel).
        if (appSettings.splitTunneling.value) {
            for (pkg in appSettings.splitExcludedPackages()) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(false) }
        }

        return builder.establish()
    }

    private fun failWith(code: String, detail: String? = null) {
        TunnelDiagnostics.log("fail", "$code ${detail.orEmpty()}")
        vpnManager.onConnectFailed(code, detail)
        teardown(stopSelf = true)
    }

    /**
     * Refreshes the ongoing notification once a second with live throughput and
     * the connection age, until the tunnel leaves the connected state.
     */
    private fun startNotificationUpdates(serverName: String) {
        notificationJob?.cancel()
        notificationJob = scope.launch {
            while (isActive) {
                val state = vpnManager.state.value
                if (state !is ConnectionState.Connected) break

                val elapsed = ((System.currentTimeMillis() - state.sinceMillis) / 1000)
                    .coerceAtLeast(0)
                notificationHelper.update(
                    serverName = serverName,
                    traffic = vpnManager.traffic.value,
                    elapsedSeconds = elapsed,
                )
                delay(NOTIFICATION_INTERVAL_MS)
            }
        }
    }

    /**
     * Tears the tunnel down and, before anything slow happens, publishes the
     * disconnected state so the UI can never keep showing "connected".
     */
    private fun teardown(stopSelf: Boolean, startId: Int? = null) {
        // Invalidate any verification still in flight.
        generation++

        // UI first: state must never lag behind a teardown.
        vpnManager.onDisconnected()

        notificationJob?.cancel()
        notificationJob = null

        stopCore()

        if (tornDown) {
            if (stopSelf) stopSelf()
            return
        }
        tornDown = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        if (stopSelf) {
            // stopSelf(startId) keeps the service alive when another start is
            // already queued, which would leave a stale foreground service.
            stopSelf()
        }
    }

    /** Closes the TUN and stops the core. Idempotent, never notifies the UI. */
    private fun stopCore() {
        if (coreStarted || core.isRunning) {
            coreStarted = false
            // Detach synchronously (so a new core cannot be captured by this
            // stop) and only run the blocking stopLoop in the background.
            val stopper = core.detachStop()
            if (stopper != null) {
                Thread(stopper, "magsin-core-stop").apply { isDaemon = true }.start()
            }
        }

        // Closing our own descriptor is what actually drops the TUN interface
        // and removes the VPN key from the status bar. It runs after the core
        // was detached (the stop itself may still be finishing in the
        // background, which is fine: a closed fd just ends its read loop).
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    override fun onRevoke() {
        // Another VPN app took over, or the user revoked consent.
        teardown(stopSelf = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        teardown(stopSelf = false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.magsin.vpn.action.START"
        const val ACTION_STOP = "com.magsin.vpn.action.STOP"
        const val EXTRA_RAW_LINK = "extra_raw_link"
        const val EXTRA_SERVER_NAME = "extra_server_name"

        private const val TAG = "MagsinVpnService"
        private const val MTU = 1500
        private const val TUN_IPV4 = "10.10.10.2"
        private const val TUN_IPV6 = "fc00::1"
        private const val DNS_PRIMARY = "1.1.1.1"
        private const val DNS_SECONDARY = "8.8.8.8"
        private const val NOTIFICATION_INTERVAL_MS = 1000L
    }
}
