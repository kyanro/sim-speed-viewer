package com.kyanro.sim_speed_viewer.data.model

import java.time.LocalDate

enum class TransportType(val label: String) {
    MOBILE("モバイル"),
    WIFI("Wi-Fi"),
    OTHER("その他"),
    NONE("未接続")
}

enum class Attribution {
    CONFIRMED,
    ESTIMATED,
    UNATTRIBUTED
}

enum class UsageSource {
    REALTIME,
    OS_HISTORY
}

data class UsageTotals(
    val rxBytes: Long = 0,
    val txBytes: Long = 0
) {
    val totalBytes: Long get() = rxBytes + txBytes

    operator fun plus(other: UsageTotals) = UsageTotals(
        rxBytes = rxBytes + other.rxBytes,
        txBytes = txBytes + other.txBytes
    )

    fun minusClamped(other: UsageTotals) = UsageTotals(
        rxBytes = (rxBytes - other.rxBytes).coerceAtLeast(0),
        txBytes = (txBytes - other.txBytes).coerceAtLeast(0)
    )
}

data class DailyUsage(
    val date: LocalDate,
    val mobile: UsageTotals,
    val wifi: UsageTotals
) {
    val total: UsageTotals get() = mobile + wifi
}

data class DateRange(
    val start: LocalDate,
    val endInclusive: LocalDate
) {
    init {
        require(!endInclusive.isBefore(start))
    }
}

data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val userName: String? = null,
    val isActiveData: Boolean = false
) {
    val effectiveName: String
        get() = userName?.takeIf { it.isNotBlank() } ?: displayName.ifBlank {
            carrierName.ifBlank { "SIM ${slotIndex + 1}" }
        }
}

data class SimUsage(
    val subscriptionId: Int?,
    val name: String,
    val totals: UsageTotals,
    val attribution: Attribution
)

data class PeriodUsage(
    val range: DateRange,
    val mobile: UsageTotals = UsageTotals(),
    val wifi: UsageTotals = UsageTotals(),
    val daily: List<DailyUsage> = emptyList(),
    val simUsage: List<SimUsage> = emptyList(),
    val fromCache: Boolean = false
) {
    val total: UsageTotals get() = mobile + wifi

    fun totalsForSim(subscriptionId: Int): UsageTotals = simUsage
        .asSequence()
        .filter { it.subscriptionId == subscriptionId }
        .fold(UsageTotals()) { total, item -> total + item.totals }

    fun unattributedSimTotals(): UsageTotals = simUsage
        .asSequence()
        .filter { it.subscriptionId == null }
        .fold(UsageTotals()) { total, item -> total + item.totals }
}

data class SpeedSnapshot(
    val downloadBytesPerSecond: Long = 0,
    val uploadBytesPerSecond: Long = 0,
    val activeSimTodayBytes: Long? = null,
    val transport: TransportType = TransportType.NONE,
    val activeSimSubscriptionId: Int? = null,
    val activeSimName: String? = null,
    val sampledAtMillis: Long = 0,
    val monitoring: Boolean = false
)
