package com.magsin.vpn.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {

    @Query("SELECT * FROM servers ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers ORDER BY sortOrder ASC")
    suspend fun getAll(): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getById(id: String): ServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(servers: List<ServerEntity>)

    @Query("UPDATE servers SET pingMs = :pingMs WHERE id = :id")
    suspend fun updatePing(id: String, pingMs: Int?)

    @Query("DELETE FROM servers")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM servers")
    suspend fun count(): Int

    /**
     * Replaces the whole list in one transaction so the UI never renders a
     * half-updated server list.
     */
    @Transaction
    suspend fun replaceAll(servers: List<ServerEntity>) {
        clear()
        upsertAll(servers)
    }
}

@Dao
interface UsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sample: UsageSampleEntity)

    /** Oldest first, so the newest reading is the last element. */
    @Query("SELECT * FROM usage_samples WHERE day >= :sinceDay ORDER BY day ASC")
    suspend fun since(sinceDay: Long): List<UsageSampleEntity>

    @Query("DELETE FROM usage_samples WHERE day < :beforeDay")
    suspend fun prune(beforeDay: Long)

    @Query("DELETE FROM usage_samples")
    suspend fun clear()
}

@Dao
interface SubscriptionDao {

    @Query("SELECT * FROM subscription WHERE id = 1")
    fun observe(): Flow<SubscriptionEntity?>

    @Query("SELECT * FROM subscription WHERE id = 1")
    suspend fun get(): SubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(subscription: SubscriptionEntity)

    @Query("DELETE FROM subscription")
    suspend fun clear()
}
