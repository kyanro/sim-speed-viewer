package com.kyanro.sim_speed_viewer.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kyanro.sim_speed_viewer.SimSpeedApplication
import com.kyanro.sim_speed_viewer.data.model.DateRange
import com.kyanro.sim_speed_viewer.data.model.PeriodUsage
import com.kyanro.sim_speed_viewer.data.model.SimInfo
import com.kyanro.sim_speed_viewer.data.model.SpeedSnapshot
import com.kyanro.sim_speed_viewer.monitoring.NetworkMonitorService
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PeriodPreset(val label: String) {
    TODAY("今日"),
    YESTERDAY("昨日"),
    THIS_MONTH("今月"),
    CUSTOM("期間指定")
}

data class MainUiState(
    val speed: SpeedSnapshot = SpeedSnapshot(),
    val isMonitoring: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val hasPhonePermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val todayUsage: PeriodUsage? = null,
    val monthUsage: PeriodUsage? = null,
    val historyUsage: PeriodUsage? = null,
    val periodPreset: PeriodPreset = PeriodPreset.TODAY,
    val selectedRange: DateRange = DateRange(LocalDate.now(), LocalDate.now()),
    val sims: List<SimInfo> = emptyList(),
    val lastSyncAt: Long? = null,
    val loading: Boolean = true,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SimSpeedApplication
    private val container = app.container
    private val repository = container.usageRepository
    private val mutableState = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            container.speedStateStore.state.collect { speed ->
                mutableState.update { it.copy(speed = speed) }
            }
        }
        viewModelScope.launch {
            container.preferences.monitoringEnabled.collect { enabled ->
                mutableState.update { it.copy(isMonitoring = enabled) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val shouldResumeMonitor = withContext(Dispatchers.IO) {
                container.preferences.isMonitoringEnabled()
            }
            if (shouldResumeMonitor && !container.speedStateStore.state.value.monitoring) {
                runCatching { startMonitoring() }
            }
            mutableState.update {
                it.copy(
                    hasUsageAccess = repository.hasUsageAccess,
                    hasPhonePermission = repository.hasPhonePermission,
                    hasNotificationPermission = hasNotificationPermission(),
                    loading = true,
                    errorMessage = null
                )
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    if (repository.hasPhonePermission) repository.refreshSims()
                    val range = mutableState.value.selectedRange
                    val today = LocalDate.now()
                    val todayRange = DateRange(today, today)
                    val monthRange = DateRange(today.withDayOfMonth(1), today)
                    coroutineScope {
                        val todayDeferred = async { repository.loadPeriod(todayRange) }
                        val monthDeferred = if (monthRange == todayRange) todayDeferred else async {
                            repository.loadPeriod(monthRange)
                        }
                        val historyDeferred = when (range) {
                            todayRange -> todayDeferred
                            monthRange -> monthDeferred
                            else -> async { repository.loadPeriod(range) }
                        }
                        RefreshResult(
                            todayUsage = todayDeferred.await(),
                            monthUsage = monthDeferred.await(),
                            historyUsage = historyDeferred.await(),
                            sims = repository.sims(),
                            lastSyncAt = repository.lastSyncAt()
                        )
                    }
                }
            }.onSuccess { result ->
                mutableState.update {
                    it.copy(
                        todayUsage = result.todayUsage,
                        monthUsage = result.monthUsage,
                        historyUsage = result.historyUsage,
                        sims = result.sims,
                        lastSyncAt = result.lastSyncAt,
                        loading = false
                    )
                }
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        loading = false,
                        errorMessage = error.message ?: "通信量を読み込めませんでした"
                    )
                }
            }
        }
    }

    fun selectPreset(preset: PeriodPreset) {
        val today = LocalDate.now()
        val range = when (preset) {
            PeriodPreset.TODAY -> DateRange(today, today)
            PeriodPreset.YESTERDAY -> DateRange(today.minusDays(1), today.minusDays(1))
            PeriodPreset.THIS_MONTH -> DateRange(today.withDayOfMonth(1), today)
            PeriodPreset.CUSTOM -> mutableState.value.selectedRange
        }
        mutableState.update { it.copy(periodPreset = preset, selectedRange = range) }
        refreshHistory()
    }

    fun selectCustomRange(range: DateRange) {
        mutableState.update {
            it.copy(periodPreset = PeriodPreset.CUSTOM, selectedRange = range)
        }
        refreshHistory()
    }

    fun startMonitoring() {
        ContextCompat.startForegroundService(
            app,
            Intent(app, NetworkMonitorService::class.java)
                .setAction(NetworkMonitorService.ACTION_START)
        )
    }

    fun stopMonitoring() {
        app.startService(
            Intent(app, NetworkMonitorService::class.java)
                .setAction(NetworkMonitorService.ACTION_STOP)
        )
    }

    fun renameSim(subscriptionId: Int, name: String?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.renameSim(subscriptionId, name) }
            val sims = withContext(Dispatchers.IO) { repository.sims() }
            mutableState.update { it.copy(sims = sims) }
        }
    }

    fun clearData() {
        viewModelScope.launch {
            app.stopService(Intent(app, NetworkMonitorService::class.java))
            withContext(Dispatchers.IO) {
                container.preferences.setMonitoringEnabled(false)
                repository.clearAll()
            }
            container.speedStateStore.update(SpeedSnapshot())
            refresh()
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true, errorMessage = null) }
            runCatching {
                withContext(Dispatchers.IO) { repository.syncRecent() }
            }.onSuccess {
                refresh()
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        loading = false,
                        errorMessage = error.message ?: "通信量を同期できませんでした"
                    )
                }
            }
        }
    }

    fun clearError() {
        mutableState.update { it.copy(errorMessage = null) }
    }

    private fun refreshHistory() {
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true, errorMessage = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.loadPeriod(mutableState.value.selectedRange)
                }
            }.onSuccess { usage ->
                mutableState.update { it.copy(historyUsage = usage, loading = false) }
            }.onFailure { error ->
                mutableState.update {
                    it.copy(loading = false, errorMessage = error.message ?: "履歴を読み込めませんでした")
                }
            }
        }
    }

    private fun hasNotificationPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private data class RefreshResult(
        val todayUsage: PeriodUsage,
        val monthUsage: PeriodUsage,
        val historyUsage: PeriodUsage,
        val sims: List<SimInfo>,
        val lastSyncAt: Long?
    )
}
