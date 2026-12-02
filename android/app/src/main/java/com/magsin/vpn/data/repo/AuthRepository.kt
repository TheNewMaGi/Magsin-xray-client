package com.magsin.vpn.data.repo

import com.magsin.vpn.data.remote.ApiErrors
import com.magsin.vpn.data.remote.PocketBaseApi
import com.magsin.vpn.data.remote.dto.AuthRequest
import com.magsin.vpn.data.remote.dto.ChangePasswordRequest
import com.magsin.vpn.data.session.TokenStore
import com.magsin.vpn.domain.model.MagsinError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Login, logout and token refresh against PocketBase.
 *
 * The app only ever holds a PocketBase auth token; it never sees the panel
 * address, an admin token or the raw subscription URL.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val api: PocketBaseApi,
    private val tokenStore: TokenStore,
    private val subscriptionRepository: SubscriptionRepository,
) {
    private val _isLoggedIn = MutableStateFlow(tokenStore.isLoggedIn())
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    fun username(): String? = tokenStore.username()

    suspend fun login(username: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            // UI-only builds have no backend: accept any credentials so the
            // screens can be exercised with the seeded fake subscription.
            if (BuildFlags.useFakeData) {
                tokenStore.save(
                    token = "fake-token",
                    username = username.trim().ifBlank { "user_1042" },
                    recordId = "fake_record",
                )
                _isLoggedIn.value = true
                return@withContext Result.success(Unit)
            }

            try {
                val response = api.authWithPassword(
                    AuthRequest(identity = username.trim(), password = password),
                )
                tokenStore.save(
                    token = response.token,
                    username = response.record.username,
                    recordId = response.record.id,
                )
                _isLoggedIn.value = true
                Result.success(Unit)
            } catch (t: Throwable) {
                Result.failure(ApiErrors.map(t))
            }
        }

    /**
     * Extends the session using PocketBase's `auth-refresh`. Returns false when
     * the token is no longer valid, in which case the session is cleared.
     */
    suspend fun refreshSession(): Boolean = withContext(Dispatchers.IO) {
        if (!tokenStore.isLoggedIn()) return@withContext false
        if (BuildFlags.useFakeData) return@withContext true

        try {
            val response = api.authRefresh()
            tokenStore.save(
                token = response.token,
                username = response.record.username,
                recordId = response.record.id,
            )
            true
        } catch (t: Throwable) {
            if (ApiErrors.map(t).httpStatus == 401) {
                logout()
                false
            } else {
                // Transient failure: keep the existing token.
                tokenStore.isLoggedIn()
            }
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        tokenStore.clear()
        subscriptionRepository.clearLocal()
        _isLoggedIn.value = false
    }

    /**
     * Changes the account password.
     *
     * PocketBase rotates the record's token key when the password changes, so
     * the current token stops working; the session is re-established with the
     * new password before this returns.
     */
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (BuildFlags.useFakeData) {
                return@withContext if (newPassword.length >= 8 && currentPassword.isNotBlank()) {
                    Result.success(Unit)
                } else {
                    Result.failure(MagsinError("invalid_password", "رمز فعلی درست نیست.", 403))
                }
            }

            val identity = tokenStore.username()
            if (identity.isNullOrBlank()) {
                return@withContext Result.failure(
                    MagsinError(MagsinError.CODE_UNAUTHORIZED, "دوباره وارد حساب شوید.", 401),
                )
            }

            try {
                api.changePassword(ChangePasswordRequest(currentPassword, newPassword))
                val renewed = api.authWithPassword(AuthRequest(identity = identity, password = newPassword))
                tokenStore.save(
                    token = renewed.token,
                    username = renewed.record.username,
                    recordId = renewed.record.id,
                )
                Result.success(Unit)
            } catch (t: Throwable) {
                Result.failure(ApiErrors.map(t))
            }
        }
}
