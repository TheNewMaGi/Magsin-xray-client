package com.magsin.vpn.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Cached server list, so Servers/Home work offline. */
@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int?,
    val transport: String,
    val security: String,
    val countryCode: String,
    val rawLink: String,
    val pingMs: Int?,
    val sortOrder: Int,
)

/** One usage reading per day, for the burn-down estimate on Home. */
@Entity(tableName = "usage_samples")
data class UsageSampleEntity(
    /** Days since 1970-01-01 (UTC), the natural key of a daily sample. */
    @PrimaryKey val day: Long,
    val usedBytes: Long,
)

/** Cached subscription snapshot (single row, id = 1). */
@Entity(tableName = "subscription")
data class SubscriptionEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val username: String,
    val planNote: String?,
    val status: String,
    val usedBytes: Long,
    val limitBytes: Long?,
    val expireAtMillis: Long?,
    val daysLeft: Int?,
    val canConnect: Boolean,
    val blockReason: String?,
    val updatedAtMillis: Long,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
