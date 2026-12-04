package com.magsin.vpn.data.repo

import android.util.Log
import com.magsin.vpn.BuildConfig
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.remote.PocketBaseApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A newer published build than the one installed. */
data class AppUpdate(
    val versionName: String,
    val versionCode: Int,
    val url: String,
    val notes: String?,
)

/**
 * In-app update check.
 *
 * A VPN app is only as good as the build the user runs; without this, every
 * parser fix reaches only the people who happen to reinstall. The endpoint is
 * public and returns a version code plus a download URL - no credentials.
 */
@Singleton
class UpdateRepository @Inject constructor(
    private val api: PocketBaseApi,
    private val appSettings: AppSettings,
) {
    private val _update = MutableStateFlow<AppUpdate?>(null)
    val update: StateFlow<AppUpdate?> = _update.asStateFlow()

    fun dismiss() {
        _update.value = null
    }

    /** Checks at most once per [MIN_INTERVAL_MS]; failures are silent. */
    suspend fun check(force: Boolean = false): AppUpdate? = withContext(Dispatchers.IO) {
        if (BuildFlags.useFakeData) return@withContext null

        val last = appSettings.lastUpdateCheckMillis()
        if (!force && System.currentTimeMillis() - last < MIN_INTERVAL_MS) return@withContext _update.value

        appSettings.setLastUpdateCheckMillis(System.currentTimeMillis())

        val found = runCatching { api.appVersion() }.getOrElse { error ->
            Log.d(TAG, "update check failed: ${error.message}")
            return@withContext _update.value
        }

        if (found.versionCode > BuildConfig.VERSION_CODE && found.url.isNotBlank()) {
            AppUpdate(
                versionName = found.versionName.ifBlank { found.versionCode.toString() },
                versionCode = found.versionCode,
                url = found.url,
                notes = found.notes,
            ).also { _update.value = it }
        } else {
            null
        }
    }

    private companion object {
        const val TAG = "MagsinUpdate"
        const val MIN_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }
}
