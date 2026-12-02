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
 */
@AndroidEntryPoint
class MagsinVpnService : VpnService() {

    @Inject
    lateinit var vpnManager: VpnManager

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    lateinit var appSettings: AppSettings

    private var tunInterface: ParcelFileDescriptor? = null
    private val core = XrayCore()
    private var coreStarted = false
    private var tornDown = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var notificationJob: Job? = null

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

        // xray.location.asset must be set before the core is constructed.
        core.initEnv(applicationContext)

        notificationHelper.ensureChannel()
        startForeground(
            NotificationHelper.NOTIFICATION_ID,
            notificationHelper.build(serverName),
        )

        val profile = ShareLink.parse(rawLink)
        if (profile == null) {
            failWith(VpnErrorCode.UNSUPPORTED_CONFIG)
            return
        }

        if (!ShareLink.hasOuterProtection(profile) && !isPrivateAddress(profile.address)) {
            // Xray-core >= 26.7.11 refuses this itself, with an English
            // config-time error; report it in the user's language instead.
            failWith(VpnErrorCode.NO_ENCRYPTION)
            return
        }

        val descriptor = try {
            establishTun()
        } catch (t: Throwable) {
            Log.e(TAG, "establish failed", t)
            null
        }

        if (descriptor == null) {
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
            core.start(XrayConfigBuilder.build(profile), descriptor.fd)
            coreStarted = true
            vpnManager.onConnected()
            startNotificationUpdates(serverName)
        } catch (t: Throwable) {
            Log.e(TAG, "core start failed", t)
            runCatching { descriptor.close() }
            tunInterface = null
            val detail = t.message?.takeIf { it.isNotBlank() }?.take(160)
            failWith(VpnErrorCode.CONNECT_FAILED, detail)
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
        private const val DNS_PRIMARY = "1.1.1.1"
        private const val DNS_SECONDARY = "8.8.8.8"
        private const val NOTIFICATION_INTERVAL_MS = 1000L
    }
}
