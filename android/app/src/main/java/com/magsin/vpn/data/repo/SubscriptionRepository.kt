package com.magsin.vpn.data.repo

import com.magsin.vpn.data.local.ServerDao
import com.magsin.vpn.data.local.ServerEntity
import com.magsin.vpn.data.local.SubscriptionDao
import com.magsin.vpn.data.local.SubscriptionEntity
import com.magsin.vpn.data.local.UsageDao
import com.magsin.vpn.data.local.UsageSampleEntity
import com.magsin.vpn.data.local.toDomain
import com.magsin.vpn.data.remote.ApiErrors
import com.magsin.vpn.data.remote.PocketBaseApi
import com.magsin.vpn.data.remote.dto.ConfigDto
import com.magsin.vpn.data.remote.dto.MeResponse
import com.magsin.vpn.data.fake.FakeData
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.domain.model.MagsinError
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.domain.model.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for subscription data.
 *
 * The UI always reads from Room, so Home/Servers keep working offline. A
 * successful [refresh] replaces the cache.
 *
 * A refresh also feeds the two "quiet" features: it records one usage sample
 * per day (for the burn-down estimate and the 80/95% warnings) and reports when
 * servers appeared or disappeared, so the app can say "2 new servers" instead
 * of waiting for the user to notice.
 */
@Singleton
class SubscriptionRepository @Inject constructor(
    private val api: PocketBaseApi,
    private val serverDao: ServerDao,
    private val subscriptionDao: SubscriptionDao,
    private val usageDao: UsageDao,
    private val appSettings: AppSettings,
) {
    val subscription: Flow<Subscription?> =
        subscriptionDao.observe().map { entity -> entity?.toDomain() }

    val servers: Flow<List<ServerConfig>> =
        serverDao.observeAll().map { list -> list.map { it.toDomain() } }

    /**
     * Why the last refresh failed, if it did. The UI shows this instead of
     * silently painting an empty Home screen (a 409 "no subscription" or a
     * panel outage used to look exactly like a brand-new account).
     */
    private val _lastError = MutableStateFlow<MagsinError?>(null)
    val lastError: StateFlow<MagsinError?> = _lastError.asStateFlow()

    /** Latest burn-down estimate, recomputed on every successful refresh. */
    private val _forecast = MutableStateFlow<UsageForecast?>(null)
    val forecast: StateFlow<UsageForecast?> = _forecast.asStateFlow()

    /** Emits how many servers were added by the most recent refresh. */
    private val _newServers = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val newServers: SharedFlow<Int> = _newServers.asSharedFlow()

    /** Emits once when the account crosses 80% / 95% of its quota. */
    private val _alerts = MutableSharedFlow<UsageAlert>(extraBufferCapacity = 4)
    val alerts: SharedFlow<UsageAlert> = _alerts.asSharedFlow()

    /** Days left (0..3) for the daily "expiring soon" reminder. */
    private val _expiryAlerts = MutableSharedFlow<Int>(extraBufferCapacity = 2)
    val expiryAlerts: SharedFlow<Int> = _expiryAlerts.asSharedFlow()

    /**
     * Fetches /me and /configs. A dead subscription still yields a successful
     * refresh: the status is cached so the UI can explain why connecting is
     * blocked, while the previously cached servers are kept.
     */
    suspend fun refresh(): Result<Unit> = withContext(Dispatchers.IO) {
        if (BuildFlags.useFakeData) {
            seedFakeDataIfEmpty()
            _lastError.value = null
            return@withContext Result.success(Unit)
        }

        val me = try {
            api.me()
        } catch (t: Throwable) {
            val error = ApiErrors.map(t)
            _lastError.value = error
            return@withContext Result.failure(error)
        }

        cacheSubscription(me)
        recordUsage(me)
        maybeNotifyExpiry(me)
        _lastError.value = null

        if (!me.canConnect) {
            // Nothing more to fetch: /configs would (correctly) refuse.
            return@withContext Result.success(Unit)
        }

        try {
            val configs = api.configs()
            // The panel may ship an account-info pseudo config first; it is not
            // a server and must never appear in the list.
            cacheServers(ConfigFilter.visible(configs.configs, me.username))
        } catch (t: Throwable) {
            val error = ApiErrors.map(t)
            return@withContext if (error.httpStatus == 403) {
                // Subscription died between the two calls.
                _lastError.value = null
                Result.success(Unit)
            } else {
                _lastError.value = error
                Result.failure(error)
            }
        }

        Result.success(Unit)
    }

    /** Refreshes only when the cache is older than [maxAgeMillis]. */
    suspend fun refreshIfStale(maxAgeMillis: Long): Result<Unit> {
        val last = withContext(Dispatchers.IO) { subscriptionDao.get()?.updatedAtMillis ?: 0L }
        val age = System.currentTimeMillis() - last
        if (last > 0L && age in 0 until maxAgeMillis) return Result.success(Unit)
        return refresh()
    }

    /** The cached list, for code outside a Composable (failover, sync). */
    suspend fun cachedServers(): List<ServerConfig> = withContext(Dispatchers.IO) {
        serverDao.getAll().map { it.toDomain() }
    }

    /** Device-local latency refresh, independent of the backend. */
    suspend fun updatePing(serverId: String, pingMs: Int?) =
        withContext(Dispatchers.IO) { serverDao.updatePing(serverId, pingMs) }

    suspend fun selectServer(id: String?) = appSettings.selectServer(id)

    suspend fun clearLocal(): Unit = withContext(Dispatchers.IO) {
        _lastError.value = null
        _forecast.value = null
        serverDao.clear()
        subscriptionDao.clear()
        usageDao.clear()
        appSettings.clearSelection()
        // The saved config must not outlive the session it belongs to.
        appSettings.clearLastLink()
    }

    suspend fun seedFakeDataIfEmpty() = withContext(Dispatchers.IO) {
        if (!BuildFlags.useFakeData) return@withContext
        if (subscriptionDao.get() == null) {
            subscriptionDao.upsert(FakeData.subscription())
        }
        if (serverDao.count() == 0) {
            serverDao.replaceAll(FakeData.servers())
        }
        // Flagged so a real build clears these rows instead of showing them.
        appSettings.markFakeDataSeeded()
    }

    private suspend fun cacheSubscription(me: MeResponse) {
        subscriptionDao.upsert(
            SubscriptionEntity(
                username = me.username,
                planNote = me.planNote,
                status = me.status,
                usedBytes = me.usedTraffic,
                limitBytes = me.dataLimit,
                expireAtMillis = me.expireTimestamp?.times(1000),
                daysLeft = me.daysLeft,
                canConnect = me.canConnect,
                blockReason = me.blockReason,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    // --- usage history -----------------------------------------------------

    private suspend fun recordUsage(me: MeResponse) {
        val today = System.currentTimeMillis() / DAY_MS
        usageDao.upsert(UsageSampleEntity(day = today, usedBytes = me.usedTraffic))
        usageDao.prune(today - HISTORY_DAYS)

        val limit = me.dataLimit?.takeIf { it > 0 }
        val remaining = limit?.let { (it - me.usedTraffic).coerceAtLeast(0) }

        // Oldest (first) to newest (last) sample; the daily average only makes
        // sense across at least one full day.
        val samples = usageDao.since(today - HISTORY_DAYS)
        val first = samples.firstOrNull()
        val last = samples.lastOrNull()
        val daily = if (first != null && last != null && last.day > first.day) {
            ((last.usedBytes - first.usedBytes) / (last.day - first.day)).coerceAtLeast(0)
        } else {
            null
        }

        _forecast.value = UsageForecast(
            dailyBytes = daily ?: 0L,
            daysLeft = if (daily != null && daily > 0 && remaining != null) {
                (remaining / daily).toInt()
            } else {
                null
            },
            remainingBytes = remaining,
        )

        if (limit == null || me.usedTraffic <= 0) return
        val fraction = (me.usedTraffic.toFloat() / limit.toFloat()).coerceIn(0f, 1f)

        for (level in ALERT_LEVELS) {
            val reached = fraction >= level / 100f
            if (reached && !appSettings.quotaAlertSent(level)) {
                appSettings.setQuotaAlertSent(level, true)
                _alerts.tryEmit(UsageAlert(level, fraction, remaining))
            } else if (!reached && appSettings.quotaAlertSent(level)) {
                // Usage was reset (new cycle or an admin reset): warn again.
                appSettings.setQuotaAlertSent(level, false)
            }
        }
    }

    /**
     * One reminder per day in the last three days, plus one when the account
     * has already expired. The mark includes the expiry timestamp, so renewing
     * the plan starts a fresh countdown.
     */
    private fun maybeNotifyExpiry(me: MeResponse) {
        val days = me.daysLeft ?: return
        if (days < 0 || days > EXPIRY_REMINDER_DAYS) return
        val mark = "${me.expireTimestamp ?: 0L}:$days"
        if (appSettings.expiryAlertMark() == mark) return
        appSettings.setExpiryAlertMark(mark)
        _expiryAlerts.tryEmit(days)
    }

    // --- servers -----------------------------------------------------------

    private suspend fun cacheServers(configs: List<ConfigDto>) {
        val before = serverDao.getAll().map { it.id }.toSet()

        val entities = configs.mapIndexed { index, dto ->
            ServerEntity(
                id = dto.id,
                name = dto.name,
                protocol = dto.protocol,
                address = dto.address,
                port = dto.port?.toIntOrNull(),
                transport = dto.transport,
                security = dto.security,
                countryCode = dto.countryCode.orEmpty(),
                rawLink = dto.rawLink,
                pingMs = null,
                sortOrder = index,
            )
        }
        serverDao.replaceAll(entities)

        // A stale selection could point at a server that left the subscription.
        val selected = appSettings.selectedServerId.value
        if (selected != null && entities.none { it.id == selected }) {
            appSettings.clearSelection()
        }

        // Tell the user when the subscription grew. The very first load is not
        // "new servers": there was nothing to compare against.
        if (before.isNotEmpty()) {
            val added = entities.count { it.id !in before }
            if (added > 0) _newServers.tryEmit(added)
        }
    }

    private companion object {
        const val DAY_MS = 86_400_000L

        /** Two weeks is enough for a stable daily average. */
        const val HISTORY_DAYS = 14L

        val ALERT_LEVELS = listOf(80, 95)

        /** Daily reminder window before the plan ends. */
        const val EXPIRY_REMINDER_DAYS = 3
    }
}
