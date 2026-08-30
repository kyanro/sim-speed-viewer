package com.kyanro.sim_speed_viewer

import android.content.Context
import androidx.room.Room
import com.kyanro.sim_speed_viewer.data.local.AppDatabase
import com.kyanro.sim_speed_viewer.data.local.AppPreferences
import com.kyanro.sim_speed_viewer.data.repository.UsageRepository
import com.kyanro.sim_speed_viewer.data.system.NetworkUsageReader
import com.kyanro.sim_speed_viewer.data.system.SimReader
import com.kyanro.sim_speed_viewer.data.system.TrafficCounterReader
import com.kyanro.sim_speed_viewer.monitoring.SpeedStateStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "sim-speed-viewer.db"
    ).build()

    val preferences = AppPreferences(appContext)
    val simReader = SimReader(appContext)
    val trafficCounterReader = TrafficCounterReader(appContext)
    val speedStateStore = SpeedStateStore()
    val usageRepository = UsageRepository(
        database = database,
        networkUsageReader = NetworkUsageReader(appContext),
        simReader = simReader
    )
}
