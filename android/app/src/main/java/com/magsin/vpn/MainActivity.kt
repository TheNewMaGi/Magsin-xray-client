package com.magsin.vpn

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.prefs.ThemeMode
import com.magsin.vpn.ui.i18n.LocalStrings
import com.magsin.vpn.ui.i18n.MagsinEnStrings
import com.magsin.vpn.ui.i18n.MagsinFaStrings
import com.magsin.vpn.ui.nav.MagsinRoot
import com.magsin.vpn.ui.theme.MagsinTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appSettings: AppSettings

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, true)

        setContent {
            val themeMode by appSettings.themeMode.collectAsStateWithLifecycle()
            val language by appSettings.language.collectAsStateWithLifecycle()

            val dark = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val strings = if (language == AppLanguage.FA) MagsinFaStrings else MagsinEnStrings

            // System bar icons must contrast with the active background.
            val view = LocalView.current
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }

            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (language == AppLanguage.FA) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalStrings provides strings,
            ) {
                MagsinTheme(darkTheme = dark) {
                    MagsinRoot()
                }
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    /** Android 13+ requires this for the persistent connection notification. */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
