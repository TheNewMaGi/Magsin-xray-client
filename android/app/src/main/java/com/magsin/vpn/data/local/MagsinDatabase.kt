package com.magsin.vpn.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ServerEntity::class, SubscriptionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class MagsinDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun subscriptionDao(): SubscriptionDao
}
