package com.magsin.vpn

import android.app.Application
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.BuildFlags
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.data.repo.Telemetry
import com.magsin.vpn.data.repo.UpdateRepository
import com.magsin.vpn.ui.util.Formats
import com.magsin.vpn.vpn.NotificationHelper
import com.magsin.vpn.vpn.VpnManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MagsinApp : Application() {

    @Inject
    lateinit var subscriptionRepository: SubscriptionRepository

    @Inject
    lateinit var appSettings: AppSettings

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    lateinit var updateRepository: UpdateRepository

    @Inject
    lateinit var telemetry: Telemetry

    @Inject
    lateinit var vpnManager: VpnManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (BuildFlags.useFakeData) {
            appScope.launch { subscriptionRepository.seedFakeDataIfEmpty() }
        } else if (appSettings.consumeFakeDataMarker()) {
            // The same app id may have run a UI-development build, which seeded
            // the demo profile and servers into this database. Drop them, or the
            // demo account would still be shown as the real one until a refresh
            // succeeds.
            appScope.launch { subscriptionRepository.clearLocal() }
        }

        watchNewServers()
        watchQuotaAlerts()
        watchExpiryAlerts()
        watchTunnelFailures()
        startBackgroundSync()
    }

    /** "2 new servers" - the user does not open the Servers tab by itself. */
    private fun watchNewServers() {
        appScope.launch {
            subscriptionRepository.newServers.collect { count ->
                if (count > 0 && notificationHelper.canNotify()) {
                    notificationHelper.notifyNewServers(count)
                }
            }
        }
    }

    /** 80% / 95% quota warnings. */
    private fun watchQuotaAlerts() {
        appScope.launch {
            subscriptionRepository.alerts.collect { alert ->
                if (!notificationHelper.canNotify()) return@collect
                val remaining = alert.remainingBytes?.let { Formats.bytes(it) } ?: "—"
                notificationHelper.notifyQuota(alert.level, remaining)
            }
        }
    }

    /** Last three days of the plan: one reminder per day. */
    private fun watchExpiryAlerts() {
        appScope.launch {
            subscriptionRepository.expiryAlerts.collect { daysLeft ->
                if (notificationHelper.canNotify()) {
                    notificationHelper.notifyExpiry(daysLeft)
                }
            }
        }
    }

    /**
     * Reports the stage a tunnel stopped at, so the panel's "connection
     * failures" card has data without the user sending a screenshot. One event
     * per code per ten minutes - a reconnect loop must not spam the server.
     */
    private fun watchTunnelFailures() {
        appScope.launch {
            vpnManager.lastError.collect { failure ->
                val code = failure?.code ?: return@collect
                val now = System.currentTimeMillis()
                if (code == lastFailureCode && now - lastFailureAt < FAILURE_REPORT_GAP_MS) {
                    return@collect
                }
                lastFailureCode = code
                lastFailureAt = now
                telemetry.handshakeFailed(
                    listOfNotNull(code, failure.detail).joinToString(": "),
                )
            }
        }
    }

    /**
     * Keeps the cached subscription fresh without the user pressing refresh,
     * and checks for a newer build.
     *
     * This runs while the process is alive (which for a connected tunnel is
     * most of the time); it is not a scheduled job, so a device that never
     * opens Magsin still refreshes on the next launch.
     */
    private fun startBackgroundSync() {
        appScope.launch {
            while (isActive) {
                if (authRepository.isLoggedIn.value) {
                    runCatching { subscriptionRepository.refreshIfStale(SYNC_INTERVAL_MS) }
                    runCatching { updateRepository.check() }
                }
                delay(SYNC_WAKE_MS)
            }
        }
    }

    @Volatile
    private var lastFailureCode: String? = null

    @Volatile
    private var lastFailureAt = 0L

    private companion object {
        const val FAILURE_REPORT_GAP_MS = 10 * 60 * 1000L

        /** Refresh the subscription at most every 6 hours. */
        const val SYNC_INTERVAL_MS = 6 * 60 * 60 * 1000L

        /** Wake every 30 minutes to re-check whether the cache is stale. */
        const val SYNC_WAKE_MS = 30 * 60 * 1000L
    }
}
