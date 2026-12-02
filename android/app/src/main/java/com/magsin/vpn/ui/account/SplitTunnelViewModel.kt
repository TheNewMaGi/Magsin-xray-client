package com.magsin.vpn.ui.account

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magsin.vpn.data.prefs.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One launchable app shown in the split-tunnelling picker. */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

@HiltViewModel
class SplitTunnelViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettings: AppSettings,
) : ViewModel() {

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    val excluded: StateFlow<Set<String>> = appSettings.splitPackages

    private var loaded = false

    /** Loaded lazily, only when the picker is opened. */
    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { queryLaunchableApps() }
            _apps.value = list
            _loading.value = false
        }
    }

    private fun queryLaunchableApps(): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        @Suppress("DEPRECATION")
        val resolved = pm.queryIntentActivities(intent, 0)

        val seen = HashSet<String>(resolved.size)
        val result = ArrayList<InstalledApp>(resolved.size)

        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            // Our own sockets are always outside the tunnel already.
            if (pkg == context.packageName) continue
            if (!seen.add(pkg)) continue

            val appInfo = info.activityInfo.applicationInfo ?: continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg)
            result += InstalledApp(
                packageName = pkg,
                label = label,
                isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            )
        }

        return result.sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }))
    }

    fun toggle(packageName: String) {
        val current = appSettings.splitPackages.value
        val next = if (packageName in current) current - packageName else current + packageName
        appSettings.setSplitPackages(next)

        // Picking apps implies the feature: otherwise the selection would be
        // saved but silently ignored because the switch is still off.
        if (next.isNotEmpty() && !appSettings.splitTunneling.value) {
            appSettings.setSplitTunneling(true)
        }
    }

    fun clear() = appSettings.setSplitPackages(emptySet())
}
