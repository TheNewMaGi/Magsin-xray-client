package com.magsin.vpn.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.AppUpdate
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.data.repo.UpdateRepository
import com.magsin.vpn.data.repo.UsageForecast
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.domain.model.Subscription
import com.magsin.vpn.vpn.ServerSwitch
import com.magsin.vpn.vpn.VpnFailure
import com.magsin.vpn.vpn.VpnManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val subscriptionRepository: SubscriptionRepository,
    private val vpnManager: VpnManager,
    private val appSettings: AppSettings,
    private val updateRepository: UpdateRepository,
) : ViewModel() {

    val subscription: StateFlow<Subscription?> = subscriptionRepository.subscription
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val connectionState = vpnManager.state
    val traffic = vpnManager.traffic
    val lastError: StateFlow<VpnFailure?> = vpnManager.lastError

    /** Set when the supervisor moved to another server by itself. */
    val notice: StateFlow<ServerSwitch?> = vpnManager.notice

    /** Why the subscription could not be loaded, so Home never looks empty. */
    val subscriptionError = subscriptionRepository.lastError

    /** Daily burn-down estimate shown under the usage bar. */
    val forecast: StateFlow<UsageForecast?> = subscriptionRepository.forecast

    val update: StateFlow<AppUpdate?> = updateRepository.update

    /**
     * The server the big button will connect to: the automatic best-ping
     * choice, or the one the user picked on the Servers screen.
     */
    val currentServer: StateFlow<ServerConfig?> = combine(
        subscriptionRepository.servers,
        appSettings.selectedServerId,
        appSettings.autoSelect,
    ) { servers, selectedId, autoSelect ->
        when {
            servers.isEmpty() -> null
            autoSelect || selectedId == null ->
                servers.minByOrNull { it.pingMs ?: Int.MAX_VALUE } ?: servers.first()
            else -> servers.firstOrNull { it.id == selectedId } ?: servers.first()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { updateRepository.check() }
    }

    fun connect(server: ServerConfig?) {
        if (server == null) return
        vpnManager.connect(server)
    }

    fun disconnect() = vpnManager.disconnect()

    fun refresh() {
        viewModelScope.launch {
            subscriptionRepository.refresh()
            updateRepository.check()
        }
    }

    fun clearError() = vpnManager.clearError()

    fun clearNotice() = vpnManager.clearNotice()

    fun dismissUpdate() = updateRepository.dismiss()
}
