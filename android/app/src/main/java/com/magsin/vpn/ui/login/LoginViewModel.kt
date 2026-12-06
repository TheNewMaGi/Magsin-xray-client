package com.magsin.vpn.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.ReferralRepository
import com.magsin.vpn.data.repo.SubscriptionRepository
import com.magsin.vpn.domain.model.InviteReward
import com.magsin.vpn.domain.model.MagsinError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val inviteCode: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val loggedIn: Boolean = false,
    /** What the invite code did once applied, for a one-time toast. */
    val inviteReward: InviteReward? = null,
    val inviteError: String? = null,
) {
    val canSubmit: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && !loading
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val referralRepository: ReferralRepository,
    private val appSettings: AppSettings,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        // An invite link opens the app straight onto this screen: pre-fill the
        // code so a friend only has to enter their own account.
        viewModelScope.launch {
            appSettings.pendingInviteCode.collect { code ->
                if (code.isNullOrBlank()) return@collect
                _uiState.update {
                    if (it.inviteCode.isBlank()) it.copy(inviteCode = code) else it
                }
            }
        }
    }

    fun onUsernameChange(value: String) {
        _uiState.update { it.copy(username = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun onInviteCodeChange(value: String) {
        // Codes are case-insensitive; keep only what the server accepts.
        val cleaned = value.uppercase().filter { it.isLetterOrDigit() }.take(16)
        _uiState.update { it.copy(inviteCode = cleaned, inviteError = null) }
    }

    fun submit() {
        val state = _uiState.value
        if (!state.canSubmit) return

        _uiState.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            val result = authRepository.login(state.username, state.password)

            result.fold(
                onSuccess = {
                    // A new install may carry a friend's code: redeem it before
                    // the user reaches Home, but never block the login on it.
                    val code = state.inviteCode.trim()
                    var reward: InviteReward? = null
                    var inviteError: String? = null
                    if (code.isNotEmpty()) {
                        referralRepository.redeem(code).fold(
                            onSuccess = { reward = it },
                            onFailure = { throwable ->
                                inviteError = (throwable as? MagsinError)?.message
                                    ?: throwable.message
                            },
                        )
                    }

                    // The link's code has been used (or reported): it must not
                    // be applied to the next login on this device.
                    if (code.isNotEmpty()) appSettings.setPendingInviteCode(null)

                    // Warm the cache so Home has data immediately.
                    subscriptionRepository.refresh()
                    _uiState.update {
                        it.copy(
                            loading = false,
                            loggedIn = true,
                            password = "",
                            inviteReward = reward,
                            inviteError = inviteError,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? MagsinError ?: MagsinError.unknown()
                    _uiState.update { it.copy(loading = false, error = error.message) }
                },
            )
        }
    }
}
