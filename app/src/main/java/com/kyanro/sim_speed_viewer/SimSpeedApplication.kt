package com.kyanro.sim_speed_viewer

import android.app.Application
import com.kyanro.sim_speed_viewer.worker.WorkScheduler

class SimSpeedApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        WorkScheduler.schedulePeriodic(this)
        WorkScheduler.syncNow(this)
    }
}
