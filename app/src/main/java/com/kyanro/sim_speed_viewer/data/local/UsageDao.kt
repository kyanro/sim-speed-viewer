package com.kyanro.sim_speed_viewer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface UsageDao {
    @Insert
    suspend fun insertInterval(interval: UsageIntervalEntity)

    @Upsert
    suspend fun upsertDaily(items: List<DailyUsageEntity>)

    @Query(
        """
        SELECT subscriptionId, attribution,
               COALESCE(SUM(rxBytes), 0) AS rxBytes,
               COALESCE(SUM(txBytes), 0) AS txBytes
        FROM usage_intervals
        WHERE transport = 'MOBILE'
          AND startTimeMillis < :endExclusiveMillis
          AND endTimeMillis > :startMillis
        GROUP BY subscriptionId, attribution
        """
    )
    suspend fun simUsage(
        startMillis: Long,
        endExclusiveMillis: Long
    ): List<SimUsageRow>

    @Query(
        """
        SELECT * FROM daily_usage
        WHERE localDate BETWEEN :startDate AND :endDate
        ORDER BY localDate, transport
        """
    )
    suspend fun dailyBetween(startDate: String, endDate: String): List<DailyUsageEntity>

    @Query("DELETE FROM usage_intervals WHERE endTimeMillis < :cutoffMillis")
    suspend fun deleteIntervalsOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM usage_intervals")
    suspend fun clearIntervals()

    @Query("DELETE FROM daily_usage")
    suspend fun clearDaily()

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncState()
}

@Dao
interface SimProfileDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(profile: SimProfileEntity): Long

    @Query(
        """
        UPDATE sim_profiles
        SET slotIndex = :slotIndex,
            carrierName = :carrierName,
            displayName = :displayName,
            lastSeenAt = :lastSeenAt,
            active = 1
        WHERE subscriptionId = :subscriptionId
        """
    )
    suspend fun updateSeen(
        subscriptionId: Int,
        slotIndex: Int,
        carrierName: String,
        displayName: String,
        lastSeenAt: Long
    )

    @Query("UPDATE sim_profiles SET active = 0")
    suspend fun markAllInactive()

    @Query("UPDATE sim_profiles SET userName = :name WHERE subscriptionId = :subscriptionId")
    suspend fun rename(subscriptionId: Int, name: String?)

    @Query("SELECT * FROM sim_profiles ORDER BY active DESC, slotIndex, lastSeenAt DESC")
    suspend fun all(): List<SimProfileEntity>

    @Query("DELETE FROM sim_profiles")
    suspend fun clear()
}

@Dao
interface SyncStateDao {
    @Upsert
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE `key` = :key")
    suspend fun get(key: String): SyncStateEntity?
}
