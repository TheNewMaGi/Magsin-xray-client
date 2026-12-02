package com.magsin.vpn.vpn

import android.content.Context
import android.util.Log
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

/**
 * Thin wrapper around the prebuilt Xray core (libv2ray.aar from
 * 2dust/AndroidLibXrayLite). We do not implement any VPN protocol ourselves.
 *
 * Verified against libv2ray.aar v26.11.26, whose Java surface is:
 *   CoreController(CoreCallbackHandler)
 *   startLoop(String configContent, int tunFd) throws Exception
 *   stopLoop() throws Exception
 *   CoreCallbackHandler.startup()/shutdown()/onEmitStatus(long, String)
 */
class XrayCore {

    private var controller: CoreController? = null
    private var envReady = false

    val isRunning: Boolean
        get() = controller?.isRunning == true

    /**
     * Sets xray.location.asset / xray.location.cert so the core can read the
     * bundled geoip/geosite data straight from the APK assets. Must run before
     * the first [start]; calling it again is a no-op.
     */
    fun initEnv(context: Context) {
        if (envReady) return
        envReady = true
        runCatching { Libv2ray.initCoreEnv(context.filesDir.absolutePath, "") }
            .onFailure { Log.e(TAG, "initCoreEnv failed", it) }
    }

    /**
     * Starts the core on an already-established TUN file descriptor.
     *
     * @param configContent Xray JSON, see [XrayConfigBuilder].
     * @param tunFd detached fd owned by the core from this point on.
     */
    fun start(configContent: String, tunFd: Int) {
        if (controller != null) stop()

        val handler = object : CoreCallbackHandler {
            override fun startup(): Long {
                Log.i(TAG, "core started")
                return 0
            }

            override fun shutdown(): Long {
                Log.i(TAG, "core stopped")
                return 0
            }

            override fun onEmitStatus(code: Long, message: String?): Long {
                Log.i(TAG, "core status [$code]: $message")
                return 0
            }
        }

        val instance = CoreController(handler)
        try {
            instance.startLoop(configContent, tunFd)
            // startLoop can return without throwing while the core failed to
            // start; treat that as a failure instead of reporting "connected".
            if (!instance.isRunning) {
                runCatching { instance.stopLoop() }
                throw IllegalStateException("core not running after start")
            }
            controller = instance
        } catch (t: Throwable) {
            Log.e(TAG, "failed to start core", t)
            runCatching { instance.stopLoop() }
            throw t
        }
    }

    fun stop() {
        detachStop()?.invoke()
    }

    /**
     * Detaches the running core and returns a stopper for that exact instance.
     *
     * Callers stop the core on a background thread, so an already-detached
     * handle matters: stopping via [stop] later could otherwise pick up a
     * freshly started controller and kill the new tunnel.
     */
    fun detachStop(): (() -> Unit)? {
        val current = controller ?: return null
        controller = null
        return {
            runCatching { current.stopLoop() }
                .onFailure { Log.w(TAG, "stopLoop failed", it) }
        }
    }

    private companion object {
        const val TAG = "MagsinXray"
    }
}
