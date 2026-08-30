package com.kyanro.sim_speed_viewer.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "usage_intervals",
    indices = [
        Index("startTimeMillis"),
        Index(value = ["transport", "subscriptionId", "startTimeMillis"])
    ]
)
data class UsageIntervalEntity(
    @androidx.room.PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val transport: String,
    val rxBytes: Long,
    val txBytes: Long,
    val subscriptionId: Int?,
    val attribution: String,
    val source: String,
    val bootSessionId: String
)

@Entity(
    tableName = "daily_usage",
    primaryKeys = ["localDate", "transport"]
)
data class DailyUsageEntity(
    val localDate: String,
    val zoneId: String,
    val transport: String,
    val rxBytes: Long,
    val txBytes: Long,
    val lastUpdatedAt: Long
)

@Entity(tableName = "sim_profiles")
data class SimProfileEntity(
    @androidx.room.PrimaryKey
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val displayName: String,
    val userName: String?,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val active: Boolean
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @androidx.room.PrimaryKey
    val key: String,
    val lastSuccessAt: Long?,
    val lastAttemptAt: Long,
    val status: String,
    val message: String?
)

data class SimUsageRow(
    val subscriptionId: Int?,
    val attribution: String,
    val rxBytes: Long,
    val txBytes: Long
)
