package com.kyanro.sim_speed_viewer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        UsageIntervalEntity::class,
        DailyUsageEntity::class,
        SimProfileEntity::class,
        SyncStateEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao
    abstract fun simProfileDao(): SimProfileDao
    abstract fun syncStateDao(): SyncStateDao
}
