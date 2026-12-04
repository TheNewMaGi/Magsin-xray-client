package com.magsin.vpn.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ServerEntity::class, SubscriptionEntity::class, UsageSampleEntity::class],
    // 2: added usage_samples (daily usage history for the burn-down estimate).
    version = 2,
    exportSchema = false,
)
abstract class MagsinDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun usageDao(): UsageDao
}
