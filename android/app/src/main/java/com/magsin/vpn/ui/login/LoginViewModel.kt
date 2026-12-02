package com.magsin.vpn.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.SubscriptionRepository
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
    val loading: Boolean = false,
    val error: String? = null,
    val loggedIn: Boolean = false,
) {
    val canSubmit: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && !loading
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onUsernameChange(value: String) {
        _uiState.update { it.copy(username = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun submit() {
        val state = _uiState.value
        if (!state.canSubmit) return

        _uiState.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            val result = authRepository.login(state.username, state.password)

            result.fold(
                onSuccess = {
                    // Warm the cache so Home has data immediately.
                    subscriptionRepository.refresh()
                    _uiState.update { it.copy(loading = false, loggedIn = true, password = "") }
                },
                onFailure = { throwable ->
                    val error = throwable as? MagsinError ?: MagsinError.unknown()
                    _uiState.update { it.copy(loading = false, error = error.message) }
                },
            )
        }
    }
}
