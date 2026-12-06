package com.magsin.vpn.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.magsin.vpn.vpn.FragmentMode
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

    /** Route IPv6 into the tunnel instead of letting it bypass the VPN. */
    private val _blockIpv6 = MutableStateFlow(prefs.getBoolean(KEY_BLOCK_IPV6, true))
    val blockIpv6: StateFlow<Boolean> = _blockIpv6.asStateFlow()

    /** TLS fragmentation strength, used against SNI-based filtering. */
    private val _fragmentMode = MutableStateFlow(
        FragmentMode.fromName(prefs.getString(KEY_FRAGMENT, null)),
    )
    val fragmentMode: StateFlow<FragmentMode> = _fragmentMode.asStateFlow()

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

    /**
     * A friend's invite code that arrived through magsin://invite?code=... .
     * Kept on disk so it survives the cold start the link triggers, and until
     * it is redeemed or the user dismisses the form.
     */
    private val _pendingInviteCode = MutableStateFlow(prefs.getString(KEY_PENDING_INVITE, null))
    val pendingInviteCode: StateFlow<String?> = _pendingInviteCode.asStateFlow()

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

    fun setBlockIpv6(enabled: Boolean) {
        _blockIpv6.value = enabled
        prefs.edit { putBoolean(KEY_BLOCK_IPV6, enabled) }
    }

    fun setFragmentMode(mode: FragmentMode) {
        _fragmentMode.value = mode
        prefs.edit { putString(KEY_FRAGMENT, mode.name) }
    }

    /**
     * Quota warnings are sent once per level: 80 and 95 percent. The flag is
     * cleared when usage drops below the level again (a new cycle or a reset).
     */
    fun quotaAlertSent(level: Int): Boolean =
        prefs.getBoolean("$KEY_QUOTA_ALERT$level", false)

    fun setQuotaAlertSent(level: Int, sent: Boolean) {
        prefs.edit { putBoolean("$KEY_QUOTA_ALERT$level", sent) }
    }

    /**
     * "expireTimestamp:daysLeft" of the last expiry reminder. New value each
     * day of the final three days, so the reminder repeats daily - and once
     * more when the subscription actually expires - without Spamming.
     */
    fun expiryAlertMark(): String? = prefs.getString(KEY_EXPIRY_ALERT, null)

    fun setExpiryAlertMark(mark: String) {
        prefs.edit { putString(KEY_EXPIRY_ALERT, mark) }
    }

    fun lastUpdateCheckMillis(): Long = prefs.getLong(KEY_UPDATE_CHECK, 0L)

    fun setLastUpdateCheckMillis(value: Long) {
        prefs.edit { putLong(KEY_UPDATE_CHECK, value) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit { putString(KEY_THEME, mode.name) }
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        prefs.edit { putString(KEY_LANGUAGE, language.name) }
    }

    /** Normalises an invite code the same way the login form does. */
    fun setPendingInviteCode(code: String?) {
        val clean = code
            ?.uppercase()
            ?.filter { it.isLetterOrDigit() }
            ?.take(16)
            ?.takeIf { it.length >= 4 }
        _pendingInviteCode.value = clean
        prefs.edit {
            if (clean == null) remove(KEY_PENDING_INVITE) else putString(KEY_PENDING_INVITE, clean)
        }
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
        const val KEY_BLOCK_IPV6 = "block_ipv6"
        const val KEY_FRAGMENT = "fragment_mode"
        const val KEY_QUOTA_ALERT = "quota_alert_sent_"
        const val KEY_UPDATE_CHECK = "update_check_at"
        const val KEY_EXPIRY_ALERT = "expiry_alert_mark"
        const val KEY_PENDING_INVITE = "pending_invite_code"
    }
}
