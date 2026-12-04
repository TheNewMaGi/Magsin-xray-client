package com.magsin.vpn.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.util.Log
import com.magsin.vpn.data.ping.PingUtil
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.data.repo.Telemetry
import com.magsin.vpn.domain.model.ConnectionState
import com.magsin.vpn.domain.model.ServerConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for tunnel state, shared by the service and the UI
 * (same process, so no IPC needed).
 *
 * It also supervises the tunnel: a periodic reachability probe plus a network
 * callback catch dead links, a backed-off reconnect restores the tunnel, and a
 * server that keeps failing is replaced by the next best config instead of
 * being retried forever.
 */
@Singleton
class VpnManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettings: AppSettings,
    private val pingUtil: PingUtil,
    private val subscriptionRepository: SubscriptionRepository,
    private val telemetry: Telemetry,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _activeServer = MutableStateFlow<ServerConfig?>(null)
    val activeServer: StateFlow<ServerConfig?> = _activeServer.asStateFlow()

    private val _traffic = MutableStateFlow(TrafficSnapshot.Empty)
    val traffic: StateFlow<TrafficSnapshot> = _traffic.asStateFlow()

    private val _lastError = MutableStateFlow<VpnFailure?>(null)
    val lastError: StateFlow<VpnFailure?> = _lastError.asStateFlow()

    /** Set when the supervisor moved to another server on its own. */
    private val _notice = MutableStateFlow<ServerSwitch?>(null)
    val notice: StateFlow<ServerSwitch?> = _notice.asStateFlow()

    private var samplingJob: Job? = null
    private var disconnectWatchdog: Job? = null
    private var healthJob: Job? = null
    private var reconnectJob: Job? = null

    /** The user asked for a tunnel; distinguishes "user disconnected" from "dropped". */
    private var userWantsTunnel = false
    private var reconnectAttempt = 0
    private var lastServer: ServerConfig? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /** Servers that failed in this session, so failover does not loop on them. */
    private val failedServerIds = mutableSetOf<String>()

    /** Failures on the current config; two in a row means "try the next one". */
    private var attemptsOnCurrent = 0

    /** Requires that VPN consent was already granted (see HomeScreen). */
    fun connect(server: ServerConfig) {
        if (_state.value is ConnectionState.Connected ||
            _state.value is ConnectionState.Connecting
        ) {
            return
        }

        userWantsTunnel = true
        reconnectAttempt = 0
        attemptsOnCurrent = 0
        failedServerIds.clear()
        _notice.value = null
        lastServer = server
        // Persisted so always-on / sticky restarts can rebuild the tunnel.
        appSettings.setLastLink(server.name, server.rawLink)
        cancelReconnect()
        startTunnel(server)
    }

    fun disconnect() {
        userWantsTunnel = false
        reconnectAttempt = 0
        attemptsOnCurrent = 0
        failedServerIds.clear()
        cancelReconnect()

        if (_state.value is ConnectionState.Disconnected) {
            // Still make sure the service is not lingering in the background.
            runCatching { context.stopService(Intent(context, MagsinVpnService::class.java)) }
            setState(ConnectionState.Disconnected)
            return
        }

        setState(ConnectionState.Disconnecting)

        val stopIntent = Intent(context, MagsinVpnService::class.java).apply {
            action = MagsinVpnService.ACTION_STOP
        }

        val delivered = runCatching { context.startService(stopIntent) }.isSuccess
        if (!delivered) {
            // Android 12+ refuses background service starts; stopping the
            // service outright still tears the tunnel down.
            runCatching { context.stopService(Intent(context, MagsinVpnService::class.java)) }
            onDisconnected()
            return
        }

        // The UI must never keep showing a live tunnel because the stop intent
        // was lost (killed service, revoked consent, blocked start).
        disconnectWatchdog?.cancel()
        disconnectWatchdog = scope.launch {
            delay(DISCONNECT_GRACE_MS)
            if (_state.value !is ConnectionState.Disconnected) {
                Log.w(TAG, "disconnect not confirmed by service, forcing teardown")
                runCatching { context.stopService(Intent(context, MagsinVpnService::class.java)) }
                onDisconnected()
            }
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun clearNotice() {
        _notice.value = null
    }

    // --- Called by the service ---------------------------------------------

    fun onConnected() {
        disconnectWatchdog?.cancel()
        disconnectWatchdog = null
        reconnectAttempt = 0
        attemptsOnCurrent = 0
        failedServerIds.clear()
        setState(ConnectionState.Connected(System.currentTimeMillis()))
        startSampling()
        startHealthMonitor()

        // Best-effort support signal: which config worked, for how long. The
        // payload carries no address and no credential.
        val server = lastServer
        if (server != null) {
            scope.launch {
                val protocol = ShareLink.parse(server.rawLink)?.protocol.orEmpty()
                telemetry.connected(protocol)
            }
        }
    }

    fun onConnectFailed(code: String, detail: String? = null) {
        onConnectFailed(VpnFailure(code, detail))
    }

    fun onConnectFailed(failure: VpnFailure) {
        stopSampling()
        stopHealthMonitor()
        _traffic.value = TrafficSnapshot.Empty
        _activeServer.value = null
        _lastError.value = failure

        if (userWantsTunnel && retryable(failure.code)) {
            // Keep the error on screen while the supervisor retries.
            setState(ConnectionState.Disconnected)
            handleRetryableFailure()
            return
        }

        userWantsTunnel = false
        cancelReconnect()
        setState(ConnectionState.Disconnected)
    }

    fun onDisconnected() {
        disconnectWatchdog?.cancel()
        disconnectWatchdog = null
        stopSampling()
        stopHealthMonitor()
        _traffic.value = TrafficSnapshot.Empty
        if (_state.value !is ConnectionState.Disconnected) {
            setState(ConnectionState.Disconnected)
        }
        _activeServer.value = null
    }

    // --- Tunnel start ------------------------------------------------------

    private fun startTunnel(server: ServerConfig) {
        _lastError.value = null
        _activeServer.value = server
        setState(ConnectionState.Connecting)

        val intent = Intent(context, MagsinVpnService::class.java).apply {
            action = MagsinVpnService.ACTION_START
            putExtra(MagsinVpnService.EXTRA_RAW_LINK, server.rawLink)
            putExtra(MagsinVpnService.EXTRA_SERVER_NAME, server.name)
        }

        runCatching { context.startForegroundService(intent) }
            .onFailure { failStart(it) }
    }

    private fun failStart(throwable: Throwable) {
        Log.e(TAG, "could not start VPN service", throwable)
        onConnectFailed(
            VpnFailure(
                VpnErrorCode.SERVICE_START_FAILED,
                throwable.message?.takeIf { it.isNotBlank() }?.take(160),
            ),
        )
    }

    /** Only failures that a retry can plausibly fix are retried. */
    private fun retryable(code: String): Boolean = when (code) {
        VpnErrorCode.CONNECT_FAILED,
        VpnErrorCode.SERVICE_START_FAILED,
        VpnErrorCode.TUN_FAILED,
        VpnErrorCode.NETWORK_LOST,
        VpnErrorCode.NO_TRAFFIC,
        -> true

        else -> false
    }

    /**
     * One failure on the current config -> retry it with backoff. A second one
     * means this config is probably unusable from here: move to the next best
     * server instead of retrying the same dead host five times.
     */
    private fun handleRetryableFailure() {
        if (!userWantsTunnel) return
        if (!appSettings.autoReconnect.value) {
            userWantsTunnel = false
            setState(ConnectionState.Disconnected)
            return
        }

        val current = lastServer
        if (current != null) failedServerIds += current.id
        attemptsOnCurrent++

        if (attemptsOnCurrent >= ATTEMPTS_BEFORE_FAILOVER) {
            scope.launch {
                val next = nextServerCandidate(excludeId = current?.id)
                if (next != null && userWantsTunnel) {
                    Log.i(TAG, "failing over to ${next.name}")
                    attemptsOnCurrent = 0
                    reconnectAttempt = 0
                    lastServer = next
                    _lastError.value = null
                    _notice.value = ServerSwitch(current?.name.orEmpty(), next.name)
                    appSettings.setLastLink(next.name, next.rawLink)
                    cancelReconnect()
                    startTunnel(next)
                } else {
                    giveUpIfExhausted()
                }
            }
            return
        }

        scheduleReconnect()
    }

    /** Best remaining config: fastest measured ping, skipping failed ones. */
    private suspend fun nextServerCandidate(excludeId: String?): ServerConfig? {
        val all = runCatching { subscriptionRepository.cachedServers() }
            .getOrDefault(emptyList())
            .filter { ShareLink.parse(it.rawLink) != null }
        if (all.isEmpty()) return null

        val candidates = all.filter { it.id != excludeId && it.id !in failedServerIds }
        if (candidates.isEmpty()) {
            // Everything was tried at least once: restart the cycle instead of
            // stranding the user while a server may have recovered.
            failedServerIds.clear()
            return all.filter { it.id != excludeId }
                .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
        }

        return candidates.minByOrNull { it.pingMs ?: Int.MAX_VALUE }
    }

    private fun giveUpIfExhausted() {
        if (reconnectAttempt >= MAX_RECONNECT_ATTEMPTS) {
            Log.w(TAG, "giving up after $reconnectAttempt attempts")
            userWantsTunnel = false
            _lastError.value = VpnFailure(VpnErrorCode.RECONNECT_FAILED)
            setState(ConnectionState.Disconnected)
        } else {
            scheduleReconnect()
        }
    }

    // --- Auto reconnect ----------------------------------------------------

    private fun scheduleReconnect() {
        if (!userWantsTunnel) return
        if (!appSettings.autoReconnect.value) {
            userWantsTunnel = false
            setState(ConnectionState.Disconnected)
            return
        }

        if (reconnectAttempt >= MAX_RECONNECT_ATTEMPTS) {
            Log.w(TAG, "giving up after $reconnectAttempt attempts")
            userWantsTunnel = false
            _lastError.value = VpnFailure(VpnErrorCode.RECONNECT_FAILED)
            setState(ConnectionState.Disconnected)
            return
        }

        reconnectAttempt++
        val delayMs = backoffFor(reconnectAttempt)
        Log.i(TAG, "reconnect attempt $reconnectAttempt in ${delayMs}ms")

        // Stay Disconnected-with-error during the backoff: the service really
        // is down, and claiming "Connecting" here was immediately overwritten
        // by the teardown that runs right after a failed start.
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            val server = lastServer ?: return@launch
            if (!userWantsTunnel) return@launch

            // A fresh core needs a fresh TUN: stop the old service first.
            runCatching { context.stopService(Intent(context, MagsinVpnService::class.java)) }
            delay(RESTART_SETTLE_MS)
            if (!userWantsTunnel) return@launch
            startTunnel(server)
        }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun backoffFor(attempt: Int): Long {
        val step = 1_500L shl (attempt - 1).coerceIn(0, 4)
        return step.coerceAtMost(MAX_BACKOFF_MS)
    }

    // --- Health check + network monitoring ---------------------------------

    /**
     * A dead upstream path (antenna lost, Wi-Fi handover, server down) leaves
     * the core "running" while nothing flows. Probing the server's own socket
     * from outside the tunnel is the cheapest honest signal we have.
     */
    private fun startHealthMonitor() {
        stopHealthMonitor()
        healthJob = scope.launch {
            var consecutiveFailures = 0

            while (isActive) {
                delay(HEALTH_INTERVAL_MS)
                if (_state.value !is ConnectionState.Connected) {
                    consecutiveFailures = 0
                    continue
                }

                val server = lastServer ?: continue
                val port = server.port ?: continue
                val reachable = pingUtil.isReachable(server.address, port, HEALTH_TIMEOUT_MS)

                if (reachable) {
                    consecutiveFailures = 0
                } else {
                    consecutiveFailures++
                    Log.w(TAG, "health check failed ($consecutiveFailures)")
                    if (consecutiveFailures >= HEALTH_FAILURES_BEFORE_RECONNECT) {
                        consecutiveFailures = 0
                        reconnectNow(VpnErrorCode.NETWORK_LOST)
                    }
                }
            }
        }
    }

    private fun stopHealthMonitor() {
        healthJob?.cancel()
        healthJob = null
    }

    /** Drops the current tunnel and schedules a backed-off reconnect. */
    private fun reconnectNow(reasonCode: String) {
        if (!userWantsTunnel) return
        if (!appSettings.autoReconnect.value) {
            _lastError.value = VpnFailure(reasonCode)
            return
        }

        Log.i(TAG, "reconnecting: $reasonCode")
        cancelReconnect()
        stopHealthMonitor()
        stopSampling()
        _traffic.value = TrafficSnapshot.Empty
        runCatching { context.stopService(Intent(context, MagsinVpnService::class.java)) }
        setState(ConnectionState.Disconnected)
        scheduleReconnect()
    }

    /** Reacts to a new default network (Wi-Fi <-> mobile handover). */
    private fun startNetworkMonitor() {
        if (networkCallback != null) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                when (_state.value) {
                    is ConnectionState.Connected -> {
                        // The old sockets died with the previous network.
                        scope.launch {
                            val server = lastServer ?: return@launch
                            val port = server.port ?: return@launch
                            delay(NETWORK_SETTLE_MS)
                            val ok = pingUtil.isReachable(server.address, port, HEALTH_TIMEOUT_MS)
                            if (!ok) reconnectNow(VpnErrorCode.NETWORK_LOST)
                        }
                    }

                    is ConnectionState.Disconnected -> {
                        if (userWantsTunnel) scheduleReconnect()
                    }

                    else -> Unit
                }
            }

            override fun onLost(network: Network) {
                // Nothing to do: the next onAvailable (or a health failure)
                // drives the recovery.
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        runCatching { cm.registerNetworkCallback(request, callback) }
            .onSuccess { networkCallback = callback }
            .onFailure { Log.w(TAG, "could not watch networks", it) }
    }

    // --- Traffic sampling --------------------------------------------------

    /**
     * Samples device-wide throughput once a second while connected.
     *
     * Note: libv2ray v26.11.26 does not expose per-outbound traffic counters
     * through its Java API, so this measures the device's own RX/TX delta -
     * a real measurement, but not filtered to tunnel traffic. It keeps running
     * without a UI subscriber because the ongoing notification shows the same
     * numbers; two cheap counter reads per second cost nothing measurable.
     */
    private fun startSampling() {
        stopSampling()
        _traffic.value = TrafficSnapshot.Empty
        samplingJob = scope.launch {
            var lastRx = TrafficStats.getTotalRxBytes()
            var lastTx = TrafficStats.getTotalTxBytes()
            // Totals for this session only: reset on every (re)connect.
            var sessionDown = 0L
            var sessionUp = 0L

            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)

                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()

                if (rx == TrafficStats.UNSUPPORTED.toLong() ||
                    tx == TrafficStats.UNSUPPORTED.toLong()
                ) {
                    break
                }

                val down = (rx - lastRx).coerceAtLeast(0)
                val up = (tx - lastTx).coerceAtLeast(0)
                lastRx = rx
                lastTx = tx

                sessionDown += down
                sessionUp += up

                _traffic.value = TrafficSnapshot(
                    downloadBytesPerSecond = down,
                    uploadBytesPerSecond = up,
                    sessionDownloadBytes = sessionDown,
                    sessionUploadBytes = sessionUp,
                )
            }
        }
    }

    private fun stopSampling() {
        samplingJob?.cancel()
        samplingJob = null
    }

    // --- Lifecycle ---------------------------------------------------------

    init {
        // Health probes run inside the app process: the app's own sockets are
        // excluded from the tunnel, so this measures the real upstream path
        // instead of looping back into the core.
        startNetworkMonitor()
    }

    // --- State plumbing ----------------------------------------------------

    private fun setState(next: ConnectionState) {
        _state.value = next
        // Keep the quick-settings tile in step with the tunnel.
        runCatching {
            MagsinTileService.requestRefresh(context)
        }
    }

    fun logError(tag: String, throwable: Throwable) {
        Log.e(tag, throwable.message, throwable)
    }

    private companion object {
        const val TAG = "MagsinVpnManager"

        const val DISCONNECT_GRACE_MS = 3000L
        const val HEALTH_INTERVAL_MS = 25_000L
        const val HEALTH_TIMEOUT_MS = 3000
        const val HEALTH_FAILURES_BEFORE_RECONNECT = 2
        const val NETWORK_SETTLE_MS = 1200L
        const val RESTART_SETTLE_MS = 450L
        const val SAMPLE_INTERVAL_MS = 1000L
        const val MAX_RECONNECT_ATTEMPTS = 5
        const val MAX_BACKOFF_MS = 20_000L

        /** Failures on one config before trying the next one. */
        const val ATTEMPTS_BEFORE_FAILOVER = 2
    }
}
