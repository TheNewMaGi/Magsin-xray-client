package com.magsin.vpn.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Dark, light, or follow the system. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** UI language. Persian is the default and is right-to-left. */
enum class AppLanguage { FA, EN }

/**
 * Non-secret user preferences. Deliberately separate from [TokenStore]:
 * these are plain settings, not credentials.
 */
@Singleton
class AppSettings @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("magsin_settings", Context.MODE_PRIVATE)

    private val _selectedServerId = MutableStateFlow(prefs.getString(KEY_SELECTED, null))
    val selectedServerId: StateFlow<String?> = _selectedServerId.asStateFlow()

    private val _autoSelect = MutableStateFlow(prefs.getBoolean(KEY_AUTO, true))
    val autoSelect: StateFlow<Boolean> = _autoSelect.asStateFlow()

    private val _splitTunneling = MutableStateFlow(prefs.getBoolean(KEY_SPLIT, false))
    val splitTunneling: StateFlow<Boolean> = _splitTunneling.asStateFlow()

    private val _splitPackages = MutableStateFlow(splitExcludedPackages())
    val splitPackages: StateFlow<Set<String>> = _splitPackages.asStateFlow()

    private val _autoReconnect = MutableStateFlow(prefs.getBoolean(KEY_AUTO_RECONNECT, true))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect.asStateFlow()

    private val _killSwitch = MutableStateFlow(prefs.getBoolean(KEY_KILL_SWITCH, true))
    val killSwitch: StateFlow<Boolean> = _killSwitch.asStateFlow()

    private val _themeMode = MutableStateFlow(
        runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM),
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _language = MutableStateFlow(
        runCatching {
            AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, null) ?: AppLanguage.FA.name)
        }.getOrDefault(AppLanguage.FA),
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun selectServer(id: String?) {
        _selectedServerId.value = id
        prefs.edit { putString(KEY_SELECTED, id) }
        // Picking a specific server turns automatic selection off.
        if (id != null) setAutoSelect(false)
    }

    fun setAutoSelect(enabled: Boolean) {
        _autoSelect.value = enabled
        prefs.edit { putBoolean(KEY_AUTO, enabled) }
    }

    fun setSplitTunneling(enabled: Boolean) {
        _splitTunneling.value = enabled
        prefs.edit { putBoolean(KEY_SPLIT, enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        _autoReconnect.value = enabled
        prefs.edit { putBoolean(KEY_AUTO_RECONNECT, enabled) }
    }

    fun setKillSwitch(enabled: Boolean) {
        _killSwitch.value = enabled
        prefs.edit { putBoolean(KEY_KILL_SWITCH, enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit { putString(KEY_THEME, mode.name) }
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        prefs.edit { putString(KEY_LANGUAGE, language.name) }
    }

    /**
     * Last config used, so the service can restore the tunnel on its own: the
     * system starts an always-on VPN without any intent, and START_STICKY
     * restarts arrive empty as well.
     */
    fun setLastLink(serverName: String, rawLink: String) {
        prefs.edit {
            putString(KEY_LAST_LINK, rawLink)
            putString(KEY_LAST_NAME, serverName)
        }
    }

    fun lastLink(): String? = prefs.getString(KEY_LAST_LINK, null)

    fun lastServerName(): String? = prefs.getString(KEY_LAST_NAME, null)

    fun clearLastLink() {
        prefs.edit {
            remove(KEY_LAST_LINK)
            remove(KEY_LAST_NAME)
        }
    }

    fun protocolLabel(): String = prefs.getString(KEY_PROTOCOL, "auto") ?: "auto"

    fun setProtocolLabel(label: String) {
        prefs.edit { putString(KEY_PROTOCOL, label) }
    }

    fun clearSelection() {
        selectServer(null)
        setAutoSelect(true)
    }

    /**
     * Packages excluded from the tunnel when split tunnelling is on.
     * Populated by the app picker; an empty set means "full tunnel".
     */
    fun splitExcludedPackages(): Set<String> =
        prefs.getStringSet(KEY_SPLIT_PACKAGES, emptySet())?.toSet().orEmpty()

    fun setSplitPackages(packages: Set<String>) {
        _splitPackages.value = packages
        prefs.edit { putStringSet(KEY_SPLIT_PACKAGES, packages) }
    }

    /**
     * Remembers that a UI-development build seeded the demo profile and
     * servers into the cache, so a later real build can drop them instead of
     * showing the demo account as the logged-in user.
     */
    fun markFakeDataSeeded() {
        prefs.edit { putBoolean(KEY_FAKE_SEEDED, true) }
    }

    /** True once, when demo rows from an earlier build are still cached. */
    fun consumeFakeDataMarker(): Boolean {
        if (!prefs.getBoolean(KEY_FAKE_SEEDED, false)) return false
        prefs.edit { remove(KEY_FAKE_SEEDED) }
        return true
    }

    private companion object {
        const val KEY_SELECTED = "selected_server_id"
        const val KEY_AUTO = "auto_select"
        const val KEY_SPLIT = "split_tunneling"
        const val KEY_PROTOCOL = "protocol_label"
        const val KEY_SPLIT_PACKAGES = "split_packages"
        const val KEY_THEME = "theme_mode"
        const val KEY_LAST_LINK = "last_link"
        const val KEY_LAST_NAME = "last_server_name"
        const val KEY_AUTO_RECONNECT = "auto_reconnect"
        const val KEY_KILL_SWITCH = "kill_switch"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_FAKE_SEEDED = "fake_data_seeded"
    }
}
