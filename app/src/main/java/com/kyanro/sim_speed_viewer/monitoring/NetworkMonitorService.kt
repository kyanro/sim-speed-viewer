package com.kyanro.sim_speed_viewer.monitoring

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.kyanro.sim_speed_viewer.SimSpeedApplication
import com.kyanro.sim_speed_viewer.data.model.DateRange
import com.kyanro.sim_speed_viewer.data.model.SpeedSnapshot
import com.kyanro.sim_speed_viewer.data.model.TransportType
import com.kyanro.sim_speed_viewer.data.repository.UsageRepository
import com.kyanro.sim_speed_viewer.notification.MonitorNotificationFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.util.UUID

class NetworkMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var notificationFactory: MonitorNotificationFactory
    private lateinit var app: SimSpeedApplication
    private var monitorJob: Job? = null
    private val calculator = SpeedCalculator()
    private val bootSessionId = UUID.randomUUID().toString()
    private var pending: PendingInterval? = null
    private var currentSimName: String? = null
    private var dailyUsageDate: LocalDate? = null
    private var dailyUsageSubscriptionId: Int? = null
    private var activeSimTodayBytes: Long? = null
    private var activeSimUsageInitialized = false
    private var lastActiveSimUsageAttemptAt = 0L

    override fun onCreate() {
        super.onCreate()
        app = application as SimSpeedApplication
        notificationFactory = MonitorNotificationFactory(this)
        notificationFactory.createChannel()
        startInForeground(SpeedSnapshot(monitoring = true))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        startMonitoring()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val runningJob = monitorJob
        monitorJob = null
        runBlocking(Dispatchers.IO) {
            runningJob?.cancelAndJoin()
            flushPending(System.currentTimeMillis())
        }
        scope.cancel()
        app.container.speedStateStore.update(SpeedSnapshot())
        super.onDestroy()
    }

    private fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            app.container.preferences.setMonitoringEnabled(true)
            app.container.usageRepository.refreshSims()
            while (isActive) {
                sample()
                delay(SAMPLE_INTERVAL_MILLIS)
            }
        }
    }

    private suspend fun sample() {
        val repository = app.container.usageRepository
        val subscriptionId = repository.activeDataSubscriptionId()
        val counter = app.container.trafficCounterReader.read(subscriptionId)
        val sample = calculator.add(counter)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val dailyUsageRefreshed = refreshActiveSimDailyUsageIfNeeded(
            repository = repository,
            today = today,
            subscriptionId = subscriptionId,
            now = now
        )
        if (
            !dailyUsageRefreshed &&
            !sample.reset &&
            counter.transport == TransportType.MOBILE &&
            dailyUsageDate == today &&
            dailyUsageSubscriptionId == subscriptionId
        ) {
            activeSimTodayBytes = activeSimTodayBytes?.let { total ->
                total + sample.rxDeltaBytes + sample.txDeltaBytes
            }
        }

        if (sample.reset) {
            flushPending(now)
            pending = PendingInterval(now, now, counter.transport, subscriptionId)
            currentSimName = subscriptionId?.let { id ->
                repository.sims().firstOrNull { it.subscriptionId == id }?.effectiveName
            }
        } else {
            val interval = pending ?: PendingInterval(now, now, counter.transport, subscriptionId)
            interval.endTimeMillis = now
            interval.rxBytes += sample.rxDeltaBytes
            interval.txBytes += sample.txDeltaBytes
            pending = interval
            if (now - interval.startTimeMillis >= PERSIST_INTERVAL_MILLIS) {
                flushPending(now)
                pending = PendingInterval(now, now, counter.transport, subscriptionId)
            }
        }

        val snapshot = SpeedSnapshot(
            downloadBytesPerSecond = sample.downloadBytesPerSecond,
            uploadBytesPerSecond = sample.uploadBytesPerSecond,
            activeSimTodayBytes = activeSimTodayBytes,
            transport = counter.transport,
            activeSimSubscriptionId = subscriptionId,
            activeSimName = currentSimName,
            sampledAtMillis = now,
            monitoring = true
        )
        app.container.speedStateStore.update(snapshot)
        notificationFactory.notify(snapshot)
    }

    private suspend fun refreshActiveSimDailyUsageIfNeeded(
        repository: UsageRepository,
        today: LocalDate,
        subscriptionId: Int?,
        now: Long
    ): Boolean {
        if (dailyUsageDate != today || dailyUsageSubscriptionId != subscriptionId) {
            dailyUsageDate = today
            dailyUsageSubscriptionId = subscriptionId
            activeSimTodayBytes = null
            activeSimUsageInitialized = false
            lastActiveSimUsageAttemptAt = 0L
        }
        if (subscriptionId == null || activeSimUsageInitialized) return false
        if (now - lastActiveSimUsageAttemptAt < ACTIVE_SIM_USAGE_RETRY_INTERVAL_MILLIS) return false
        lastActiveSimUsageAttemptAt = now

        val total = runCatching {
            repository.recordedSimUsage(DateRange(today, today), subscriptionId).totalBytes
        }.getOrNull() ?: return false
        activeSimTodayBytes = total
        activeSimUsageInitialized = true
        return true
    }

    private fun stopMonitoring() {
        scope.launch {
            val runningJob = monitorJob
            monitorJob = null
            runningJob?.cancelAndJoin()
            app.container.preferences.setMonitoringEnabled(false)
            flushPending(System.currentTimeMillis())
            app.container.speedStateStore.update(SpeedSnapshot())
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun flushPending(endTimeMillis: Long) {
        val interval = pending ?: return
        pending = null
        app.container.usageRepository.recordInterval(
            startTimeMillis = interval.startTimeMillis,
            endTimeMillis = maxOf(interval.endTimeMillis, endTimeMillis),
            transport = interval.transport,
            rxBytes = interval.rxBytes,
            txBytes = interval.txBytes,
            subscriptionId = if (interval.transport == TransportType.MOBILE) interval.subscriptionId else null,
            bootSessionId = bootSessionId
        )
    }

    private fun startInForeground(snapshot: SpeedSnapshot) {
        val notification = notificationFactory.build(snapshot)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                MonitorNotificationFactory.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(MonitorNotificationFactory.NOTIFICATION_ID, notification)
        }
    }

    private data class PendingInterval(
        val startTimeMillis: Long,
        var endTimeMillis: Long,
        val transport: TransportType,
        val subscriptionId: Int?,
        var rxBytes: Long = 0,
        var txBytes: Long = 0
    )

    companion object {
        const val ACTION_START = "com.kyanro.sim_speed_viewer.action.START_MONITOR"
        const val ACTION_STOP = "com.kyanro.sim_speed_viewer.action.STOP_MONITOR"
        private const val SAMPLE_INTERVAL_MILLIS = 1_000L
        private const val PERSIST_INTERVAL_MILLIS = 60_000L
        private const val ACTIVE_SIM_USAGE_RETRY_INTERVAL_MILLIS = 60_000L
    }
}
