package com.magsin.vpn.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.magsin.vpn.MainActivity
import com.magsin.vpn.domain.model.ConnectionState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Quick-settings tile: shows the tunnel state and disconnects it.
 *
 * Connecting from the tile needs the VPN consent dialog and a server choice,
 * so an inactive tap simply opens the app.
 */
@RequiresApi(Build.VERSION_CODES.N)
@AndroidEntryPoint
class MagsinTileService : TileService() {

    @Inject
    lateinit var vpnManager: VpnManager

    @Inject
    lateinit var appSettings: com.magsin.vpn.data.prefs.AppSettings

    override fun onStartListening() {
        super.onStartListening()
        renderTunnelState()
    }

    override fun onClick() {
        super.onClick()

        when (vpnManager.state.value) {
            is ConnectionState.Connected, is ConnectionState.Connecting -> {
                vpnManager.disconnect()
                renderTunnelState()
            }

            else -> {
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startActivityAndCollapse(
                        android.app.PendingIntent.getActivity(
                            this,
                            0,
                            intent,
                            android.app.PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(intent)
                }
            }
        }
    }

    private fun renderTunnelState() {
        val tile = qsTile ?: return
        val state = vpnManager.state.value

        tile.state = when (state) {
            is ConnectionState.Connected -> Tile.STATE_ACTIVE
            is ConnectionState.Connecting, is ConnectionState.Disconnecting -> Tile.STATE_INACTIVE
            else -> Tile.STATE_INACTIVE
        }
        val english = appSettings.language.value == com.magsin.vpn.data.prefs.AppLanguage.EN
        tile.label = getString(com.magsin.vpn.R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (state) {
                is ConnectionState.Connected -> if (english) "Connected" else "متصل"
                is ConnectionState.Connecting -> if (english) "Connecting…" else "در حال اتصال…"
                is ConnectionState.Disconnecting -> if (english) "Disconnecting…" else "در حال قطع…"
                else -> if (english) "Off" else "قطع"
            }
        }
        tile.updateTile()
    }

    companion object {
        /** Re-reads the state so the tile repaints after a change. */
        fun requestRefresh(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, MagsinTileService::class.java),
                )
            }
        }
    }
}
