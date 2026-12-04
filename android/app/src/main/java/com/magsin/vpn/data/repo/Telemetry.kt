package com.magsin.vpn.data.repo

import android.os.Build
import android.util.Log
import com.magsin.vpn.BuildConfig
import com.magsin.vpn.data.remote.PocketBaseApi
import com.magsin.vpn.data.remote.dto.EventRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only telemetry the app sends: "this account connected successfully"
 * (with the protocol, not the address) plus the app version.
 *
 * It exists so support can answer "does this user reach the panel / does the
 * tunnel come up" without asking for screenshots. Every call is fire-and-forget
 * and swallow-all: a failed event must never affect the tunnel.
 */
@Singleton
class Telemetry @Inject constructor(
    private val api: PocketBaseApi,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun connected(protocol: String) = send("connected", protocol)

    private fun send(type: String, detail: String) {
        if (BuildFlags.useFakeData) return
        scope.launch {
            runCatching {
                api.postEvent(
                    EventRequest(
                        type = type,
                        appVersion = BuildConfig.VERSION_NAME,
                        device = Build.MODEL.orEmpty().take(40),
                        detail = detail.take(40),
                    ),
                )
            }.onFailure { Log.d(TAG, "event $type dropped: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "MagsinTelemetry"
    }
}
