package com.magsin.vpn.ui.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.ping.PingUtil
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.vpn.ConfigProbe
import com.magsin.vpn.vpn.ProbeStage
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.domain.model.MagsinError
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.vpn.ShareLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** Result of the on-demand "test this config" action. */
data class ConfigDiagnostic(
    val serverId: String,
    val serverName: String,
    val stage: ProbeStage,
    val tcpMs: Int?,
    val proxyMs: Int?,
    val detail: String?,
)

data class ServersUiState(
    val servers: List<ServerConfig> = emptyList(),
    val selectedId: String? = null,
    val autoSelect: Boolean = true,
    val refreshing: Boolean = false,
    val measuring: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val subscriptionRepository: SubscriptionRepository,
    private val appSettings: AppSettings,
    private val pingUtil: PingUtil,
    private val configProbe: ConfigProbe,
) : ViewModel() {

    private val _transient = MutableStateFlow(ServersUiState())

    private val _diagnostic = MutableStateFlow<ConfigDiagnostic?>(null)
    val diagnostic: StateFlow<ConfigDiagnostic?> = _diagnostic.asStateFlow()

    /** Id of the server currently being probed, or null. */
    private val _testing = MutableStateFlow<String?>(null)
    val testing: StateFlow<String?> = _testing.asStateFlow()

    val uiState: StateFlow<ServersUiState> = combine(
        subscriptionRepository.servers,
        appSettings.selectedServerId,
        appSettings.autoSelect,
        _transient,
    ) { servers, selectedId, autoSelect, transient ->
        transient.copy(
            servers = servers,
            selectedId = selectedId,
            autoSelect = autoSelect,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServersUiState())

    init {
        viewModelScope.launch {
            // First offline paint comes from Room; then measure real latency -
            // unless this screen was opened again moments ago.
            val fresh = System.currentTimeMillis() - lastMeasureAt < MEASURE_TTL_MS
            if (!fresh) measureLatencies()
        }
    }

    fun refresh() {
        if (_transient.value.refreshing) return
        _transient.value = _transient.value.copy(refreshing = true, error = null)

        viewModelScope.launch {
            val result = subscriptionRepository.refresh()
            _transient.value = _transient.value.copy(
                refreshing = false,
                error = result.exceptionOrNull()?.let { throwable ->
                    (throwable as? MagsinError)?.message ?: MagsinError.unknown().message
                },
            )
            if (result.isSuccess) measureLatencies()
        }
    }

    /** Real delay through each server's proxy; results are cached in Room. */
    fun measureLatencies() {
        if (_transient.value.measuring) return
        _transient.value = _transient.value.copy(measuring = true)

        viewModelScope.launch {
            // `_transient` never holds the server list: it is combined into
            // uiState from Room. Read the repository so the loop is not empty.
            val servers = subscriptionRepository.servers.first()

            // Probes take seconds each, so run them side by side - but only a
            // handful at a time: a subscription with 40 configs must not open
            // 80 sockets and TLS handshakes on a mobile radio.
            coroutineScope {
                val gate = Semaphore(PROBE_CONCURRENCY)
                servers.map { server ->
                    async {
                        gate.withPermit {
                            val profile = ShareLink.fromServer(server)
                            if (profile == null) {
                                subscriptionRepository.updatePing(server.id, null)
                                return@withPermit
                            }

                            // Full HTTP round trip through the proxy, the same
                            // number v2rayNG reports as the real delay.
                            val real = pingUtil.measureDelay(profile)
                            // Fall back to the plain TCP handshake when the
                            // server refuses the test URL: still a real RTT.
                            val fallback = if (real == null) {
                                pingUtil.measureTcp(profile.address, profile.port)
                            } else {
                                null
                            }

                            subscriptionRepository.updatePing(server.id, real ?: fallback)
                        }
                    }
                }.awaitAll()
            }

            lastMeasureAt = System.currentTimeMillis()
            _transient.value = _transient.value.copy(measuring = false)
        }
    }

    private companion object {
        /**
         * Each probe builds a temporary core instance, so keep the number of
         * concurrent probes bounded (memory + radio). Too low and a normal
         * 4-6 config subscription takes several rounds to finish, which is what
         * made the list feel slow.
         */
        const val PROBE_CONCURRENCY = 4

        /** Re-opening the tab within this window reuses the last results. */
        const val MEASURE_TTL_MS = 120_000L

        @Volatile
        var lastMeasureAt = 0L
    }

    /**
     * Probes one config stage by stage (parse -> TCP -> proxy handshake) so the
     * user - and support - can see exactly where it stops.
     */
    fun testServer(server: ServerConfig) {
        if (_testing.value != null) return
        _testing.value = server.id

        viewModelScope.launch {
            val result = configProbe.probe(ShareLink.fromServer(server))
            _diagnostic.value = ConfigDiagnostic(
                serverId = server.id,
                serverName = server.name,
                stage = result.stage,
                tcpMs = result.tcpMs,
                proxyMs = result.proxyMs,
                detail = result.detail,
            )
            _testing.value = null
        }
    }

    fun dismissDiagnostic() {
        _diagnostic.value = null
    }

    fun select(serverId: String) {
        viewModelScope.launch { subscriptionRepository.selectServer(serverId) }
    }

    fun selectAuto() {
        viewModelScope.launch {
            appSettings.selectServer(null)
            // selectServer(null) deliberately leaves the flag alone, so turn
            // automatic selection back on explicitly.
            appSettings.setAutoSelect(true)
        }
    }
}
