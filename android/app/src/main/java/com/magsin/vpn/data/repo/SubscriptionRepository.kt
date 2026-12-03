package com.magsin.vpn.data.repo

import com.magsin.vpn.data.local.ServerDao
import com.magsin.vpn.data.local.ServerEntity
import com.magsin.vpn.data.local.SubscriptionDao
import com.magsin.vpn.data.local.SubscriptionEntity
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
 */
@Singleton
class SubscriptionRepository @Inject constructor(
    private val api: PocketBaseApi,
    private val serverDao: ServerDao,
    private val subscriptionDao: SubscriptionDao,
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

    /** Device-local latency refresh, independent of the backend. */
    suspend fun updatePing(serverId: String, pingMs: Int?) =
        withContext(Dispatchers.IO) { serverDao.updatePing(serverId, pingMs) }

    suspend fun selectServer(id: String?) = appSettings.selectServer(id)

    suspend fun clearLocal(): Unit = withContext(Dispatchers.IO) {
        _lastError.value = null
        serverDao.clear()
        subscriptionDao.clear()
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

    private suspend fun cacheServers(configs: List<ConfigDto>) {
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
    }
}
