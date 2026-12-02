package com.magsin.vpn.data.repo

import com.magsin.vpn.BuildConfig

/** Compile-time switches surfaced by the Gradle build. */
object BuildFlags {
    val useFakeData: Boolean get() = BuildConfig.USE_FAKE_DATA
}
