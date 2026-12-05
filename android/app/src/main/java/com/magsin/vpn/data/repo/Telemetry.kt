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
import kotlinx.coroutines.withContext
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

    /** Stage a tunnel failed at (code + short detail, never a link). */
    fun handshakeFailed(detail: String) = send("handshake_failed", detail, 160)

    /** The config list could not be fetched or parsed. */
    fun configsFailed(detail: String) = send("configs_failed", detail, 160)

    /**
     * A report the user chose to send from Account. Same redacted diagnostics
     * as the share sheet; support sees it in the panel instead of a screenshot.
     */
    fun supportReport(message: String) = send("support_report", message, 500)

    /** Same as [supportReport], but the caller waits for the result. */
    suspend fun sendSupportReport(message: String): Boolean = withContext(Dispatchers.IO) {
        if (BuildFlags.useFakeData) return@withContext true
        runCatching {
            api.postEvent(
                EventRequest(
                    type = "support_report",
                    appVersion = BuildConfig.VERSION_NAME,
                    device = Build.MODEL.orEmpty().take(40),
                    detail = message.take(500),
                    message = message.take(500),
                ),
            )
        }.isSuccess
    }

    private fun send(type: String, detail: String, maxLength: Int = 40) {
        if (BuildFlags.useFakeData) return
        scope.launch {
            runCatching {
                api.postEvent(
                    EventRequest(
                        type = type,
                        appVersion = BuildConfig.VERSION_NAME,
                        device = Build.MODEL.orEmpty().take(40),
                        detail = detail.take(maxLength),
                        message = if (type == "support_report") detail.take(maxLength) else null,
                    ),
                )
            }.onFailure { Log.d(TAG, "event $type dropped: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "MagsinTelemetry"
    }
}
