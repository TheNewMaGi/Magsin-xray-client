package com.magsin.vpn

import android.app.Application
import com.magsin.vpn.data.prefs.AppSettings
import com.magsin.vpn.data.repo.BuildFlags
import com.magsin.vpn.data.repo.SubscriptionRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MagsinApp : Application() {

    @Inject
    lateinit var subscriptionRepository: SubscriptionRepository

    @Inject
    lateinit var appSettings: AppSettings

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (BuildFlags.useFakeData) {
            appScope.launch { subscriptionRepository.seedFakeDataIfEmpty() }
        } else if (appSettings.consumeFakeDataMarker()) {
            // The same app id may have run a UI-development build, which seeded
            // the demo profile and servers into this database. Drop them, or the
            // demo account would still be shown as the real one until a refresh
            // succeeds.
            appScope.launch { subscriptionRepository.clearLocal() }
        }
    }
}
