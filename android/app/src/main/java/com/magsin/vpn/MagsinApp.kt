package com.magsin.vpn

import android.app.Application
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Avoid touching the database at all on a real build: this used to run
        // two queries on every cold start for nothing.
        if (BuildFlags.useFakeData) {
            appScope.launch { subscriptionRepository.seedFakeDataIfEmpty() }
        }
    }
}
