package com.kyanro.sim_speed_viewer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.kyanro.sim_speed_viewer.SimSpeedApplication
import com.kyanro.sim_speed_viewer.monitoring.NetworkMonitorService
import com.kyanro.sim_speed_viewer.worker.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        WorkScheduler.schedulePeriodic(context)
        WorkScheduler.syncNow(context)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as SimSpeedApplication
                if (app.container.preferences.isMonitoringEnabled()) {
                    runCatching {
                        ContextCompat.startForegroundService(
                            context,
                            Intent(context, NetworkMonitorService::class.java)
                                .setAction(NetworkMonitorService.ACTION_START)
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
