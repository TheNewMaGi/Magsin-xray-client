package com.magsin.vpn.ui.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.AuthRepository
import com.magsin.vpn.data.repo.SubscriptionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val appSettings: AppSettings,
) : ViewModel() {

    val isLoggedIn: StateFlow<Boolean> = authRepository.isLoggedIn

    /** Set when an invite link arrived and has not been used yet. */
    val pendingInviteCode: StateFlow<String?> = appSettings.pendingInviteCode

    init {
        if (authRepository.isLoggedIn.value) {
            viewModelScope.launch {
                // Extend the token, then refresh the cache. A rejected token
                // flips isLoggedIn to false and the UI returns to Login.
                if (authRepository.refreshSession()) {
                    subscriptionRepository.refresh()
                }
            }
        }
    }
}
