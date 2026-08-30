package com.kyanro.sim_speed_viewer.data.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.SystemClock
import com.kyanro.sim_speed_viewer.data.model.TransportType

data class CounterSnapshot(
    val rxBytes: Long,
    val txBytes: Long,
    val elapsedRealtimeNanos: Long,
    val transport: TransportType,
    val sourceKey: String
)

class TrafficCounterReader(context: Context) {
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    fun read(activeSubscriptionId: Int?): CounterSnapshot {
        val network = connectivityManager.activeNetwork
        val capabilities = network?.let(connectivityManager::getNetworkCapabilities)
        val linkProperties = network?.let(connectivityManager::getLinkProperties)
        val transport = when {
            capabilities == null -> TransportType.NONE
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransportType.MOBILE
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportType.WIFI
            else -> TransportType.OTHER
        }

        val interfaceName = linkProperties?.interfaceName
        val (rx, tx) = when (transport) {
            TransportType.MOBILE -> TrafficStats.getMobileRxBytes() to TrafficStats.getMobileTxBytes()
            TransportType.WIFI -> readWifi(interfaceName)
            TransportType.OTHER -> TrafficStats.getTotalRxBytes() to TrafficStats.getTotalTxBytes()
            TransportType.NONE -> 0L to 0L
        }

        val subscriptionPart = if (transport == TransportType.MOBILE) activeSubscriptionId else null
        return CounterSnapshot(
            rxBytes = normalize(rx),
            txBytes = normalize(tx),
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(),
            transport = transport,
            sourceKey = "${transport.name}:${interfaceName.orEmpty()}:${subscriptionPart ?: "unknown"}"
        )
    }

    private fun readWifi(interfaceName: String?): Pair<Long, Long> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !interfaceName.isNullOrBlank()) {
            val rx = TrafficStats.getRxBytes(interfaceName)
            val tx = TrafficStats.getTxBytes(interfaceName)
            if (rx != TrafficStats.UNSUPPORTED.toLong() && tx != TrafficStats.UNSUPPORTED.toLong()) {
                return rx to tx
            }
        }
        val rx = TrafficStats.getTotalRxBytes() - TrafficStats.getMobileRxBytes()
        val tx = TrafficStats.getTotalTxBytes() - TrafficStats.getMobileTxBytes()
        return rx.coerceAtLeast(0) to tx.coerceAtLeast(0)
    }

    private fun normalize(value: Long): Long = if (value == TrafficStats.UNSUPPORTED.toLong()) 0 else value.coerceAtLeast(0)
}
