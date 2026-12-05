package com.magsin.vpn.ui.account

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.BuildConfig
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.prefs.ThemeMode
import com.magsin.vpn.data.repo.AppUpdate
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.data.repo.Telemetry
import com.magsin.vpn.data.repo.UpdateRepository
import com.magsin.vpn.domain.model.MagsinError
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.domain.model.Subscription
import com.magsin.vpn.vpn.FragmentMode
import com.magsin.vpn.vpn.TunnelDiagnostics
import com.magsin.vpn.vpn.VpnFailure
import com.magsin.vpn.vpn.VpnManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Progress of the change-password form. */
data class PasswordChangeState(
    val submitting: Boolean = false,
    val error: String? = null,
    val success: Boolean = false,
)

data class ReportState(
    val sending: Boolean = false,
    val sent: Boolean = false,
    val done: Boolean = false,
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val appSettings: AppSettings,
    private val updateRepository: UpdateRepository,
    private val vpnManager: VpnManager,
    private val telemetry: Telemetry,
) : ViewModel() {

    /** Progress of "send diagnostics to support" (panel, not the share sheet). */
    private val _reportState = MutableStateFlow(ReportState())
    val reportState: StateFlow<ReportState> = _reportState.asStateFlow()

    val subscription: StateFlow<Subscription?> = subscriptionRepository.subscription
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val splitTunneling: StateFlow<Boolean> = appSettings.splitTunneling

    val autoReconnect: StateFlow<Boolean> = appSettings.autoReconnect

    val killSwitch: StateFlow<Boolean> = appSettings.killSwitch

    val blockIpv6: StateFlow<Boolean> = appSettings.blockIpv6

    val fragmentMode: StateFlow<FragmentMode> = appSettings.fragmentMode

    val splitPackages: StateFlow<Set<String>> = appSettings.splitPackages

    val themeMode: StateFlow<ThemeMode> = appSettings.themeMode

    val language: StateFlow<AppLanguage> = appSettings.language

    val update: StateFlow<AppUpdate?> = updateRepository.update

    val activeServer: StateFlow<ServerConfig?> = vpnManager.activeServer

    val lastError: StateFlow<VpnFailure?> = vpnManager.lastError

    private val _passwordState = MutableStateFlow(PasswordChangeState())
    val passwordState: StateFlow<PasswordChangeState> = _passwordState.asStateFlow()

    fun username(): String? = authRepository.username()

    fun protocolLabel(): String = appSettings.protocolLabel()

    fun setSplitTunneling(enabled: Boolean) = appSettings.setSplitTunneling(enabled)

    fun setAutoReconnect(enabled: Boolean) = appSettings.setAutoReconnect(enabled)

    fun setKillSwitch(enabled: Boolean) = appSettings.setKillSwitch(enabled)

    fun setBlockIpv6(enabled: Boolean) = appSettings.setBlockIpv6(enabled)

    fun setFragmentMode(mode: FragmentMode) = appSettings.setFragmentMode(mode)

    fun setThemeMode(mode: ThemeMode) = appSettings.setThemeMode(mode)

    fun setLanguage(language: AppLanguage) = appSettings.setLanguage(language)

    /**
     * Redacted connection report for the share sheet. It contains stage names,
     * protocol/host/port and the last error - never a link, UUID or password.
     */
    fun diagnosticsReport(): String = TunnelDiagnostics.report(
        appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
        serverName = activeServer.value?.name,
        protocol = activeServer.value?.protocol,
        lastError = lastError.value?.let { failure ->
            listOfNotNull(failure.code, failure.detail).joinToString(": ")
        },
    )

    /**
     * Sends the same redacted report through the API, so it lands in the
     * panel's support inbox instead of the user's share sheet.
     */
    fun sendReportToSupport() {
        if (_reportState.value.sending) return
        _reportState.value = ReportState(sending = true)
        viewModelScope.launch {
            val ok = telemetry.sendSupportReport(diagnosticsReport())
            _reportState.value = ReportState(sent = ok, done = true)
        }
    }

    fun resetReportState() {
        _reportState.value = ReportState()
    }

    fun checkForUpdate() {
        viewModelScope.launch { updateRepository.check(force = true) }
    }

    fun changePassword(current: String, new: String) {
        if (_passwordState.value.submitting) return
        _passwordState.value = PasswordChangeState(submitting = true)

        viewModelScope.launch {
            val result = authRepository.changePassword(current, new)
            _passwordState.value = if (result.isSuccess) {
                PasswordChangeState(success = true)
            } else {
                val error = result.exceptionOrNull()
                PasswordChangeState(
                    error = (error as? MagsinError)?.message ?: error?.message,
                )
            }
        }
    }

    fun resetPasswordState() {
        _passwordState.value = PasswordChangeState()
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            authRepository.logout()
            onDone()
        }
    }
}
