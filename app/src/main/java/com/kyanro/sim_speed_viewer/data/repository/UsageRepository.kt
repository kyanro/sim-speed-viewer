package com.kyanro.sim_speed_viewer.data.repository

import androidx.room.withTransaction
import com.kyanro.sim_speed_viewer.data.local.AppDatabase
import com.kyanro.sim_speed_viewer.data.local.DailyUsageEntity
import com.kyanro.sim_speed_viewer.data.local.SimProfileEntity
import com.kyanro.sim_speed_viewer.data.local.SyncStateEntity
import com.kyanro.sim_speed_viewer.data.local.UsageIntervalEntity
import com.kyanro.sim_speed_viewer.data.model.Attribution
import com.kyanro.sim_speed_viewer.data.model.DailyUsage
import com.kyanro.sim_speed_viewer.data.model.DateRange
import com.kyanro.sim_speed_viewer.data.model.PeriodUsage
import com.kyanro.sim_speed_viewer.data.model.SimInfo
import com.kyanro.sim_speed_viewer.data.model.SimUsage
import com.kyanro.sim_speed_viewer.data.model.TransportType
import com.kyanro.sim_speed_viewer.data.model.UsageSource
import com.kyanro.sim_speed_viewer.data.model.UsageTotals
import com.kyanro.sim_speed_viewer.data.system.NetworkUsageReader
import com.kyanro.sim_speed_viewer.data.system.SimReader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class UsageRepository(
    private val database: AppDatabase,
    private val networkUsageReader: NetworkUsageReader,
    private val simReader: SimReader
) {
    val hasUsageAccess: Boolean get() = networkUsageReader.hasUsageAccess()
    val hasPhonePermission: Boolean get() = simReader.hasPhonePermission()

    suspend fun loadPeriod(range: DateRange): PeriodUsage {
        val zoneId = ZoneId.systemDefault()
        val direct = if (hasUsageAccess) {
            runCatching { networkUsageReader.queryDaily(range, zoneId) }.getOrNull()
        } else {
            null
        }

        val cachedEntities = if (direct != null) {
            val entities = direct.flatMap { it.toEntities(zoneId) }
            database.usageDao().upsertDaily(entities)
            updateSyncState("SUCCESS", null)
            entities
        } else {
            database.usageDao().dailyBetween(range.start.toString(), range.endInclusive.toString())
        }

        val daily = direct ?: cachedEntities.toDaily(range)
        val rows = database.usageDao().simUsage(
            startMillis = range.start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endExclusiveMillis = range.endInclusive.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        )
        val profiles = database.simProfileDao().all().associateBy { it.subscriptionId }
        val localSimUsage = rows.map { row ->
            val profile = row.subscriptionId?.let(profiles::get)
            SimUsage(
                subscriptionId = row.subscriptionId,
                name = profile?.effectiveName() ?: if (row.subscriptionId == null) "SIM未分類" else "SIM ${row.subscriptionId}",
                totals = UsageTotals(row.rxBytes, row.txBytes),
                attribution = runCatching { Attribution.valueOf(row.attribution) }.getOrDefault(Attribution.UNATTRIBUTED)
            )
        }

        val osMobile = daily.fold(UsageTotals()) { total, item -> total + item.mobile }
        val wifi = daily.fold(UsageTotals()) { total, item -> total + item.wifi }
        val recordedMobile = localSimUsage.fold(UsageTotals()) { total, item -> total + item.totals }
        val missing = osMobile.minusClamped(recordedMobile)
        val mergedSimUsage = mergeUnattributed(localSimUsage, missing)
        val mobile = if (direct != null || cachedEntities.isNotEmpty()) osMobile else recordedMobile

        return PeriodUsage(
            range = range,
            mobile = mobile,
            wifi = wifi,
            daily = daily,
            simUsage = mergedSimUsage.filter { it.totals.totalBytes > 0 },
            fromCache = direct == null
        )
    }

    suspend fun syncRecent(days: Long = 8) {
        if (!hasUsageAccess) {
            updateSyncState("PERMISSION_REQUIRED", "使用状況へのアクセスが必要です")
            return
        }
        val today = LocalDate.now()
        loadPeriod(DateRange(today.minusDays(days - 1), today))
        database.usageDao().deleteIntervalsOlderThan(
            Instant.now().minusSeconds(DETAIL_RETENTION_DAYS * 24 * 60 * 60).toEpochMilli()
        )
    }

    suspend fun recordInterval(
        startTimeMillis: Long,
        endTimeMillis: Long,
        transport: TransportType,
        rxBytes: Long,
        txBytes: Long,
        subscriptionId: Int?,
        bootSessionId: String
    ) {
        if (endTimeMillis <= startTimeMillis || rxBytes <= 0 && txBytes <= 0) return
        val attribution = if (transport == TransportType.MOBILE && subscriptionId != null) {
            Attribution.CONFIRMED
        } else {
            Attribution.UNATTRIBUTED
        }
        database.usageDao().insertInterval(
            UsageIntervalEntity(
                startTimeMillis = startTimeMillis,
                endTimeMillis = endTimeMillis,
                transport = transport.name,
                rxBytes = rxBytes.coerceAtLeast(0),
                txBytes = txBytes.coerceAtLeast(0),
                subscriptionId = subscriptionId,
                attribution = attribution.name,
                source = UsageSource.REALTIME.name,
                bootSessionId = bootSessionId
            )
        )
    }

    suspend fun recordedSimUsage(range: DateRange, subscriptionId: Int): UsageTotals {
        val zoneId = ZoneId.systemDefault()
        return database.usageDao().simUsage(
            startMillis = range.start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endExclusiveMillis = range.endInclusive.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        ).asSequence()
            .filter { it.subscriptionId == subscriptionId }
            .fold(UsageTotals()) { total, row ->
                total + UsageTotals(row.rxBytes, row.txBytes)
            }
    }

    suspend fun refreshSims(): List<SimInfo> {
        val now = System.currentTimeMillis()
        val current = simReader.activeSims()
        val dao = database.simProfileDao()
        database.withTransaction {
            dao.markAllInactive()
            current.forEach { sim ->
                dao.insertIfNew(
                    SimProfileEntity(
                        subscriptionId = sim.subscriptionId,
                        slotIndex = sim.slotIndex,
                        carrierName = sim.carrierName,
                        displayName = sim.displayName,
                        userName = null,
                        firstSeenAt = now,
                        lastSeenAt = now,
                        active = true
                    )
                )
                dao.updateSeen(
                    subscriptionId = sim.subscriptionId,
                    slotIndex = sim.slotIndex,
                    carrierName = sim.carrierName,
                    displayName = sim.displayName,
                    lastSeenAt = now
                )
            }
        }
        return sims()
    }

    suspend fun sims(): List<SimInfo> {
        val activeId = simReader.activeDataSubscriptionId()
        return database.simProfileDao().all().map { profile ->
            SimInfo(
                subscriptionId = profile.subscriptionId,
                slotIndex = profile.slotIndex,
                displayName = profile.displayName,
                carrierName = profile.carrierName,
                userName = profile.userName,
                isActiveData = profile.subscriptionId == activeId && profile.active
            )
        }
    }

    fun activeDataSubscriptionId(): Int? = simReader.activeDataSubscriptionId()

    suspend fun renameSim(subscriptionId: Int, name: String?) {
        database.simProfileDao().rename(subscriptionId, name?.trim()?.takeIf(String::isNotEmpty))
    }

    suspend fun lastSyncAt(): Long? = database.syncStateDao().get(SYNC_KEY)?.lastSuccessAt

    suspend fun clearAll() {
        database.withTransaction {
            database.usageDao().clearIntervals()
            database.usageDao().clearDaily()
            database.usageDao().clearSyncState()
            database.simProfileDao().clear()
        }
    }

    private suspend fun updateSyncState(status: String, message: String?) {
        val now = System.currentTimeMillis()
        val previous = database.syncStateDao().get(SYNC_KEY)
        database.syncStateDao().upsert(
            SyncStateEntity(
                key = SYNC_KEY,
                lastSuccessAt = if (status == "SUCCESS") now else previous?.lastSuccessAt,
                lastAttemptAt = now,
                status = status,
                message = message
            )
        )
    }

    private fun DailyUsage.toEntities(zoneId: ZoneId): List<DailyUsageEntity> {
        val now = System.currentTimeMillis()
        return listOf(
            DailyUsageEntity(date.toString(), zoneId.id, TransportType.MOBILE.name, mobile.rxBytes, mobile.txBytes, now),
            DailyUsageEntity(date.toString(), zoneId.id, TransportType.WIFI.name, wifi.rxBytes, wifi.txBytes, now)
        )
    }

    private fun List<DailyUsageEntity>.toDaily(range: DateRange): List<DailyUsage> {
        val byDate = groupBy { it.localDate }
        val result = mutableListOf<DailyUsage>()
        var date = range.start
        while (!date.isAfter(range.endInclusive)) {
            val items = byDate[date.toString()].orEmpty()
            fun totals(type: TransportType): UsageTotals {
                val entity = items.firstOrNull { it.transport == type.name }
                return UsageTotals(entity?.rxBytes ?: 0, entity?.txBytes ?: 0)
            }
            result += DailyUsage(date, totals(TransportType.MOBILE), totals(TransportType.WIFI))
            date = date.plusDays(1)
        }
        return result
    }

    private fun mergeUnattributed(items: List<SimUsage>, missing: UsageTotals): List<SimUsage> {
        if (missing.totalBytes == 0L) return items
        val existing = items.indexOfFirst { it.subscriptionId == null }
        if (existing < 0) {
            return items + SimUsage(null, "SIM未分類", missing, Attribution.UNATTRIBUTED)
        }
        return items.toMutableList().also { result ->
            val item = result[existing]
            result[existing] = item.copy(totals = item.totals + missing)
        }
    }

    private fun SimProfileEntity.effectiveName(): String = userName?.takeIf { it.isNotBlank() }
        ?: displayName.ifBlank { carrierName.ifBlank { "SIM ${slotIndex + 1}" } }

    private companion object {
        const val SYNC_KEY = "network_history"
        const val DETAIL_RETENTION_DAYS = 30L
    }
}
