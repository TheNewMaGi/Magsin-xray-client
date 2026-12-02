package com.magsin.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.magsin.vpn.MainActivity
import com.magsin.vpn.R
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.ui.util.Formats
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Persistent notification shown while the tunnel is up. */
@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettings: AppSettings,
) {
    private val english: Boolean
        get() = appSettings.language.value == AppLanguage.EN

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            if (english) "Connection status" else context.getString(R.string.vpn_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = if (english) {
                "Persistent notification while the VPN is connected"
            } else {
                context.getString(R.string.vpn_channel_desc)
            }
            setShowBadge(false)
        }

        context.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    fun build(serverName: String): Notification {
        return build(serverName, com.magsin.vpn.vpn.TrafficSnapshot.Empty, null)
    }

    /**
     * Ongoing notification with live throughput, refreshed by the service once
     * a second. [elapsedSeconds] is null before the tunnel is up.
     */
    fun build(
        serverName: String,
        traffic: com.magsin.vpn.vpn.TrafficSnapshot,
        elapsedSeconds: Long?,
    ): Notification {
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        // Disconnecting must never require opening the app (and works even if
        // the UI is stuck): the action talks to the service directly.
        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, MagsinVpnService::class.java).apply {
                action = MagsinVpnService.ACTION_STOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = if (english) "Magsin is connected" else context.getString(R.string.vpn_notification_title)
        val disconnectLabel = if (english) "Disconnect" else "قطع اتصال"
        val connectingLabel = if (english) "Connecting…" else "در حال اتصال…"

        val body = if (elapsedSeconds == null) {
            connectingLabel
        } else {
            val down = Formats.speedCompact(traffic.downloadBytesPerSecond)
            val up = Formats.speedCompact(traffic.uploadBytesPerSecond)
            "↓ $down    ↑ $up"
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(if (elapsedSeconds == null) serverName else "$serverName · ${Formats.duration(elapsedSeconds)}")
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)
            .addAction(R.drawable.ic_stat_vpn, disconnectLabel, stopIntent)
            .build()
    }

    /** Re-posts the ongoing notification (same id, so it replaces it in place). */
    fun update(serverName: String, traffic: com.magsin.vpn.vpn.TrafficSnapshot, elapsedSeconds: Long) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, build(serverName, traffic, elapsedSeconds))
        }
    }

    companion object {
        const val CHANNEL_ID = "magsin_vpn_status"
        const val NOTIFICATION_ID = 1042
    }
}
