package com.magsin.vpn.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.prefs.ThemeMode
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.domain.model.MagsinError
import com.magsin.vpn.domain.model.Subscription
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

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val appSettings: AppSettings,
) : ViewModel() {

    val subscription: StateFlow<Subscription?> = subscriptionRepository.subscription
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val splitTunneling: StateFlow<Boolean> = appSettings.splitTunneling

    val autoReconnect: StateFlow<Boolean> = appSettings.autoReconnect

    val killSwitch: StateFlow<Boolean> = appSettings.killSwitch

    val splitPackages: StateFlow<Set<String>> = appSettings.splitPackages

    val themeMode: StateFlow<ThemeMode> = appSettings.themeMode

    val language: StateFlow<AppLanguage> = appSettings.language

    private val _passwordState = MutableStateFlow(PasswordChangeState())
    val passwordState: StateFlow<PasswordChangeState> = _passwordState.asStateFlow()

    fun username(): String? = authRepository.username()

    fun protocolLabel(): String = appSettings.protocolLabel()

    fun setSplitTunneling(enabled: Boolean) = appSettings.setSplitTunneling(enabled)

    fun setAutoReconnect(enabled: Boolean) = appSettings.setAutoReconnect(enabled)

    fun setKillSwitch(enabled: Boolean) = appSettings.setKillSwitch(enabled)

    fun setThemeMode(mode: ThemeMode) = appSettings.setThemeMode(mode)

    fun setLanguage(language: AppLanguage) = appSettings.setLanguage(language)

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
