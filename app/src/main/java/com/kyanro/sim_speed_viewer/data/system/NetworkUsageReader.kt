package com.kyanro.sim_speed_viewer.data.system

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import com.kyanro.sim_speed_viewer.data.model.DailyUsage
import com.kyanro.sim_speed_viewer.data.model.DateRange
import com.kyanro.sim_speed_viewer.data.model.TransportType
import com.kyanro.sim_speed_viewer.data.model.UsageTotals
import java.time.ZoneId

class NetworkUsageReader(private val context: Context) {
    private val networkStatsManager = context.getSystemService(NetworkStatsManager::class.java)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        return appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun queryTotals(
        transport: TransportType,
        startMillis: Long,
        endExclusiveMillis: Long
    ): UsageTotals {
        val networkType = when (transport) {
            TransportType.MOBILE -> ConnectivityManager.TYPE_MOBILE
            TransportType.WIFI -> ConnectivityManager.TYPE_WIFI
            else -> return UsageTotals()
        }
        val bucket = networkStatsManager.querySummaryForDevice(
            networkType,
            null,
            startMillis,
            endExclusiveMillis
        ) ?: return UsageTotals()
        return UsageTotals(
            rxBytes = bucket.rxBytes.coerceAtLeast(0),
            txBytes = bucket.txBytes.coerceAtLeast(0)
        )
    }

    fun queryDaily(range: DateRange, zoneId: ZoneId = ZoneId.systemDefault()): List<DailyUsage> {
        val result = mutableListOf<DailyUsage>()
        var date = range.start
        while (!date.isAfter(range.endInclusive)) {
            val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            result += DailyUsage(
                date = date,
                mobile = queryTotals(TransportType.MOBILE, start, end),
                wifi = queryTotals(TransportType.WIFI, start, end)
            )
            date = date.plusDays(1)
        }
        return result
    }
}
