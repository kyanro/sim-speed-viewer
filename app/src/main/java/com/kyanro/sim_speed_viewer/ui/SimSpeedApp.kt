package com.kyanro.sim_speed_viewer.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kyanro.sim_speed_viewer.data.model.Attribution
import com.kyanro.sim_speed_viewer.data.model.DailyUsage
import com.kyanro.sim_speed_viewer.data.model.DateRange
import com.kyanro.sim_speed_viewer.data.model.PeriodUsage
import com.kyanro.sim_speed_viewer.data.model.SimInfo
import com.kyanro.sim_speed_viewer.data.model.UsageTotals
import com.kyanro.sim_speed_viewer.media.AppBgmPlayer
import com.kyanro.sim_speed_viewer.util.ByteFormatter
import com.kyanro.sim_speed_viewer.util.DateFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private enum class AppPage(val label: String, val shortLabel: String) {
    DASHBOARD("現在", "速"),
    HISTORY("履歴", "歴"),
    SETTINGS("設定", "設")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimSpeedApp(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var page by remember { mutableStateOf(AppPage.DASHBOARD) }
    var startAfterPermission by remember { mutableStateOf(false) }
    var bgmEnabled by rememberSaveable { mutableStateOf(false) }
    val currentBgmEnabled by rememberUpdatedState(bgmEnabled)
    val bgmPlayer = remember(context.applicationContext) {
        AppBgmPlayer(context.applicationContext)
    }

    DisposableEffect(lifecycleOwner, bgmPlayer) {
        bgmPlayer.onPermanentlyStopped = { bgmEnabled = false }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    bgmPlayer.setHostActive(true)
                    if (currentBgmEnabled) bgmPlayer.play()
                }

                Lifecycle.Event.ON_STOP -> bgmPlayer.setHostActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            bgmPlayer.setHostActive(true)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            bgmPlayer.release()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            result[Manifest.permission.POST_NOTIFICATIONS] == true
        if (startAfterPermission && notificationGranted) viewModel.startMonitoring()
        startAfterPermission = false
        viewModel.refresh()
    }

    fun requestPhonePermission() {
        permissionLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE))
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    fun openUsageAccess() {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = "package:${context.packageName}".toUri()
            }
        )
    }

    fun openSimSettings() {
        launchSimManagementSettings(context)
    }

    fun openTetheringSettings() {
        launchTetheringSettings(context)
    }

    fun toggleBgm() {
        if (bgmEnabled) {
            bgmPlayer.stop()
            bgmEnabled = false
        } else if (bgmPlayer.play()) {
            bgmEnabled = true
        } else {
            Toast.makeText(context, "BGMを再生できませんでした", Toast.LENGTH_LONG).show()
        }
    }

    fun startMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.hasNotificationPermission) {
            startAfterPermission = true
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else {
            viewModel.startMonitoring()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        when (page) {
                            AppPage.DASHBOARD -> "通信量・速度モニター"
                            AppPage.HISTORY -> "通信量の履歴"
                            AppPage.SETTINGS -> "設定と診断"
                        }
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                AppPage.entries.forEach { item ->
                    NavigationBarItem(
                        selected = page == item,
                        onClick = { page = item },
                        icon = { Text(item.shortLabel, fontWeight = FontWeight.Bold) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { contentPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            when (page) {
                AppPage.DASHBOARD -> DashboardScreen(
                    state = state,
                    onStart = ::startMonitor,
                    onStop = viewModel::stopMonitoring,
                    onOpenUsageAccess = ::openUsageAccess,
                    onRequestPhonePermission = ::requestPhonePermission,
                    onOpenSimSettings = ::openSimSettings,
                    onOpenTetheringSettings = ::openTetheringSettings,
                    bgmEnabled = bgmEnabled,
                    onToggleBgm = ::toggleBgm,
                    onOpenHistory = { preset ->
                        viewModel.selectPreset(preset)
                        page = AppPage.HISTORY
                    }
                )

                AppPage.HISTORY -> HistoryScreen(
                    state = state,
                    onSelectPreset = viewModel::selectPreset,
                    onSelectRange = viewModel::selectCustomRange,
                    onOpenUsageAccess = ::openUsageAccess
                )

                AppPage.SETTINGS -> SettingsScreen(
                    state = state,
                    onOpenUsageAccess = ::openUsageAccess,
                    onRequestPhonePermission = ::requestPhonePermission,
                    onRequestNotificationPermission = ::requestNotificationPermission,
                    onSync = viewModel::syncNow,
                    onRenameSim = viewModel::renameSim,
                    onClearData = viewModel::clearData
                )
            }
            if (state.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    state: MainUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onRequestPhonePermission: () -> Unit,
    onOpenSimSettings: () -> Unit,
    onOpenTetheringSettings: () -> Unit,
    bgmEnabled: Boolean,
    onToggleBgm: () -> Unit,
    onOpenHistory: (PeriodPreset) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.hasUsageAccess) {
            item {
                SetupCard(
                    title = "通信量の読み取り設定",
                    body = "今日や月別の端末全体の通信量を表示するために必要です。通信内容は読み取りません。",
                    button = "設定を開く",
                    onClick = onOpenUsageAccess
                )
            }
        }
        if (!state.hasPhonePermission) {
            item {
                SetupCard(
                    title = "SIMの識別",
                    body = "監視中のモバイル通信を、現在使っているSIMへ割り当てるために必要です。",
                    button = "SIM情報を許可",
                    onClick = onRequestPhonePermission
                )
            }
        }
        state.errorMessage?.let { message ->
            item { ErrorCard(message) }
        }
        item { SectionTitle("現在のデータSIMの通信量") }
        item {
            CurrentDataSimUsageCard(
                state = state,
                onOpenHistory = { onOpenHistory(PeriodPreset.THIS_MONTH) }
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenSimSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("SIM切り替え設定を開く")
                }
                OutlinedButton(
                    onClick = onOpenTetheringSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("テザリング設定を開く")
                }
                Text(
                    text = "SIMの切り替えとテザリングは、Androidの設定画面で行います。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            SectionTitle("現在の通信速度")
        }
        item {
            SpeedCard(state)
        }
        item {
            Button(
                onClick = if (state.isMonitoring) onStop else onStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isMonitoring) "速度監視を停止" else "速度監視を開始")
            }
        }
        item {
            Text(
                text = "SIM別は監視中に識別できた分です。監視前や停止中など、SIMを特定できなかったモバイル通信はSIM未分類として分けて表示します。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item { SectionTitle("BGM") }
        item {
            BgmCard(
                enabled = bgmEnabled,
                onToggle = onToggleBgm
            )
        }
    }
}

@Composable
private fun BgmCard(enabled: Boolean, onToggle: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("にゃーにゃーにゃー", fontWeight = FontWeight.Bold)
            Text(
                text = "Wabigashi Fumi / OTOGI SHIFT",
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedButton(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (enabled) "BGMを停止" else "BGMを再生")
            }
            Text(
                text = "初期状態はオフです。アプリ画面を表示している間だけ小さめの音量で繰り返し再生し、通話や他の音声を優先します。端末のメディア音量でも調整できます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SpeedCard(state: MainUiState) {
    val transportLabel = when {
        !state.isMonitoring -> "計測停止"
        !state.speed.monitoring -> "接続確認中"
        else -> state.speed.transport.label
    }
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SpeedValue(
                    label = "ダウンロード",
                    arrow = "↓",
                    value = state.speed.downloadBytesPerSecond,
                    modifier = Modifier.weight(1f)
                )
                SpeedValue(
                    label = "アップロード",
                    arrow = "↑",
                    value = state.speed.uploadBytesPerSecond,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(transportLabel) })
                AssistChip(
                    onClick = {},
                    label = { Text(if (state.isMonitoring) "監視中" else "停止中") }
                )
            }
            state.speed.activeSimName?.let {
                Text("現在のデータSIM: $it", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SpeedValue(label: String, arrow: String, value: Long, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(
            text = "$arrow ${ByteFormatter.speed(value)}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SetupCard(title: String, body: String, button: String, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
private fun CurrentDataSimUsageCard(state: MainUiState, onOpenHistory: () -> Unit) {
    val activeSubscriptionId = state.speed.activeSimSubscriptionId
        ?: state.sims.firstOrNull { it.isActiveData }?.subscriptionId
    val activeSim = activeSubscriptionId?.let { id ->
        state.sims.firstOrNull { it.subscriptionId == id }
    }
    val recordedTodayUsage = activeSim?.let { sim -> state.todayUsage?.totalsForSim(sim.subscriptionId) }
    val recordedMonthUsage = activeSim?.let { sim -> state.monthUsage?.totalsForSim(sim.subscriptionId) }
    val liveTodayBytes = state.speed.activeSimTodayBytes
        ?.takeIf { state.speed.activeSimSubscriptionId == activeSubscriptionId }
    val todayBytes = liveTodayBytes ?: recordedTodayUsage?.totalBytes
    val unpersistedTodayBytes = if (liveTodayBytes != null && recordedTodayUsage != null) {
        (liveTodayBytes - recordedTodayUsage.totalBytes).coerceAtLeast(0)
    } else {
        0L
    }
    val monthBytes = recordedMonthUsage?.totalBytes?.plus(unpersistedTodayBytes)
    val todayUnattributed = state.todayUsage?.unattributedSimTotals()
    val monthUnattributed = state.monthUsage?.unattributedSimTotals()

    Card(Modifier.fillMaxWidth()) {
        if (activeSim == null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("現在のデータSIMを確認できません", fontWeight = FontWeight.Bold)
                Text(
                    "SIM情報の許可後、監視を開始するとSIM別の通信量を表示できます。",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else if (todayBytes == null || monthBytes == null) {
            Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(activeSim.effectiveName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "スロット ${activeSim.slotIndex + 1} · データ通信に使用中",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                Text("今日", style = MaterialTheme.typography.labelLarge)
                Text(
                    ByteFormatter.bytes(todayBytes),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                HorizontalDivider()
                Text("今月（1日〜今日）", style = MaterialTheme.typography.labelLarge)
                Text(
                    ByteFormatter.bytes(monthBytes),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "このSIMと確認できた監視中の通信量です。導入前や監視停止中の分は含みません。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (
                    todayUnattributed != null && monthUnattributed != null &&
                    (todayUnattributed.totalBytes > 0 || monthUnattributed.totalBytes > 0)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SIM未分類（参考）", fontWeight = FontWeight.Medium)
                            Text(
                                "今日 ${ByteFormatter.bytes(todayUnattributed.totalBytes)} / " +
                                    "今月 ${ByteFormatter.bytes(monthUnattributed.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "どのSIMの通信かAndroidから判定できなかった分です。",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                TextButton(onClick = onOpenHistory, modifier = Modifier.align(Alignment.End)) {
                    Text("今月のSIM別履歴を見る")
                }
            }
        }
    }
}

@Composable
private fun UsageRow(label: String, totals: UsageTotals, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Column(horizontalAlignment = Alignment.End) {
            Text(ByteFormatter.bytes(totals.totalBytes), fontWeight = FontWeight.Bold)
            Text(
                "受信 ${ByteFormatter.bytes(totals.rxBytes)} / 送信 ${ByteFormatter.bytes(totals.txBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HistoryScreen(
    state: MainUiState,
    onSelectPreset: (PeriodPreset) -> Unit,
    onSelectRange: (DateRange) -> Unit,
    onOpenUsageAccess: () -> Unit
) {
    var dateTarget by remember { mutableStateOf<DateTarget?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.hasUsageAccess) {
            item {
                SetupCard(
                    "履歴は制限されています",
                    "Androidの通信履歴へのアクセスを許可すると、アプリ停止中のモバイル・Wi-Fi通信も確認できます。",
                    "設定を開く",
                    onOpenUsageAccess
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PeriodPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = state.periodPreset == preset,
                        onClick = {
                            if (preset == PeriodPreset.CUSTOM) dateTarget = DateTarget.START
                            else onSelectPreset(preset)
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { dateTarget = DateTarget.START }, modifier = Modifier.weight(1f)) {
                    Text("開始 ${DateFormatter.short(state.selectedRange.start)}")
                }
                OutlinedButton(onClick = { dateTarget = DateTarget.END }, modifier = Modifier.weight(1f)) {
                    Text("終了 ${DateFormatter.short(state.selectedRange.endInclusive)}")
                }
            }
        }
        state.errorMessage?.let { message -> item { ErrorCard(message) } }
        state.historyUsage?.let { usage ->
            item { PeriodSummaryCard(usage) }
            item { SectionTitle("日別") }
            item { DailyBarChart(usage.daily) }
            item { SectionTitle("SIM別（モバイル）") }
            if (usage.simUsage.isEmpty()) {
                item {
                    Text(
                        "この期間のSIM別記録はありません。速度監視を開始すると、以後のモバイル通信をSIMへ割り当てます。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                usage.simUsage.forEach { sim ->
                    item {
                        SimUsageCard(sim.name, sim.totals, sim.attribution)
                    }
                }
            }
            if (usage.fromCache) {
                item {
                    Text(
                        "保存済みの履歴を表示しています。最新値には使用状況へのアクセスが必要です。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    dateTarget?.let { target ->
        DateSelectionDialog(
            initialDate = if (target == DateTarget.START) state.selectedRange.start else state.selectedRange.endInclusive,
            onDismiss = { dateTarget = null },
            onSelected = { selected ->
                val old = state.selectedRange
                val range = when (target) {
                    DateTarget.START -> DateRange(selected, maxOf(selected, old.endInclusive))
                    DateTarget.END -> DateRange(minOf(old.start, selected), selected)
                }
                dateTarget = null
                onSelectRange(range)
            }
        )
    }
}

@Composable
private fun PeriodSummaryCard(usage: PeriodUsage) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "${DateFormatter.full(usage.range.start)} ～ ${DateFormatter.full(usage.range.endInclusive)}",
                style = MaterialTheme.typography.labelLarge
            )
            Text(ByteFormatter.bytes(usage.total.totalBytes), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            UsageRow("モバイル", usage.mobile, MaterialTheme.colorScheme.primary)
            UsageRow("Wi-Fi", usage.wifi, MaterialTheme.colorScheme.tertiary)
        }
    }
}

@Composable
private fun DailyBarChart(daily: List<DailyUsage>) {
    val mobileColor = MaterialTheme.colorScheme.primary
    val wifiColor = MaterialTheme.colorScheme.tertiary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend("モバイル", mobileColor)
                Legend("Wi-Fi", wifiColor)
            }
            val maximum = daily.maxOfOrNull { it.total.totalBytes }?.coerceAtLeast(1) ?: 1
            Canvas(Modifier.fillMaxWidth().height(170.dp)) {
                if (daily.isEmpty()) return@Canvas
                val slotWidth = size.width / daily.size
                val barWidth = (slotWidth * 0.62f).coerceAtLeast(2.dp.toPx())
                daily.forEachIndexed { index, item ->
                    val mobileHeight = size.height * item.mobile.totalBytes.toFloat() / maximum.toFloat()
                    val wifiHeight = size.height * item.wifi.totalBytes.toFloat() / maximum.toFloat()
                    val x = index * slotWidth + (slotWidth - barWidth) / 2
                    if (mobileHeight > 0) {
                        drawRoundRect(
                            color = mobileColor,
                            topLeft = Offset(x, size.height - mobileHeight),
                            size = Size(barWidth, mobileHeight),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                    }
                    if (wifiHeight > 0) {
                        drawRoundRect(
                            color = wifiColor,
                            topLeft = Offset(x, size.height - mobileHeight - wifiHeight),
                            size = Size(barWidth, wifiHeight),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                    }
                }
            }
            if (daily.isNotEmpty()) {
                Row(Modifier.fillMaxWidth()) {
                    Text(DateFormatter.short(daily.first().date), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    if (daily.size > 1) Text(DateFormatter.short(daily.last().date), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SimUsageCard(name: String, totals: UsageTotals, attribution: Attribution) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Text(ByteFormatter.bytes(totals.totalBytes), fontWeight = FontWeight.Bold)
            }
            Text(
                when (attribution) {
                    Attribution.CONFIRMED -> "監視中にSIMを確認できた通信"
                    Attribution.ESTIMATED -> "SIMを推定した通信"
                    Attribution.UNATTRIBUTED -> "アプリ停止中など、SIMを特定できなかった通信"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateSelectionDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onSelected: (LocalDate) -> Unit
) {
    val initialMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val pickerState = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onSelected(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                }
            ) { Text("決定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } }
    ) {
        DatePicker(state = pickerState)
    }
}

private enum class DateTarget { START, END }

@Composable
private fun SettingsScreen(
    state: MainUiState,
    onOpenUsageAccess: () -> Unit,
    onRequestPhonePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSync: () -> Unit,
    onRenameSim: (Int, String?) -> Unit,
    onClearData: () -> Unit
) {
    var editingSim by remember { mutableStateOf<SimInfo?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SectionTitle("権限と設定") }
        item {
            StatusCard(
                "使用状況へのアクセス",
                state.hasUsageAccess,
                "モバイル・Wi-Fiの端末全体履歴",
                onOpenUsageAccess
            )
        }
        item {
            StatusCard(
                "SIM情報",
                state.hasPhonePermission,
                "現在のデータSIMとSIM別記録",
                onRequestPhonePermission
            )
        }
        item {
            StatusCard(
                "通知",
                state.hasNotificationPermission,
                "画面外での速度表示",
                onRequestNotificationPermission
            )
        }
        item { SectionTitle("同期") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("最終同期: ${formatSyncTime(state.lastSyncAt)}")
                    Text(
                        "Androidの履歴は起動時と約6時間ごとに同期します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onSync) { Text("今すぐ同期") }
                }
            }
        }
        item { SectionTitle("SIMの名前") }
        if (state.sims.isEmpty()) {
            item { Text("SIM情報の許可後に表示されます。") }
        } else {
            state.sims.forEach { sim ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sim.effectiveName, fontWeight = FontWeight.Bold)
                                Text(
                                    "スロット ${sim.slotIndex + 1} · ${sim.carrierName}" + if (sim.isActiveData) " · 使用中" else "",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            TextButton(onClick = { editingSim = sim }) { Text("名前変更") }
                        }
                    }
                }
            }
        }
        item { SectionTitle("データと精度") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("保存先はこの端末内だけです。通信内容やアクセス先は保存しません。")
                    Text(
                        "Androidの制約により、監視が止まっていた間のモバイル通信はSIM別に復元できません。その分はSIM未分類になります。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { confirmClear = true }) { Text("保存データを消去") }
                }
            }
        }
    }

    editingSim?.let { sim ->
        var name by remember(sim.subscriptionId) { mutableStateOf(sim.userName ?: sim.effectiveName) }
        AlertDialog(
            onDismissRequest = { editingSim = null },
            title = { Text("SIMの名前") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("表示名") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenameSim(sim.subscriptionId, name); editingSim = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingSim = null }) { Text("キャンセル") } }
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("保存データを消去しますか？") },
            text = { Text("記録したSIM別通信量、同期済み履歴、SIMの名前が削除されます。") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearData() }) { Text("消去") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("キャンセル") } }
        )
    }
}

@Composable
private fun StatusCard(
    title: String,
    granted: Boolean,
    description: String,
    onClick: (() -> Unit)?
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(description, style = MaterialTheme.typography.bodySmall)
            }
            Surface(
                color = if (granted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    if (granted) "許可済み" else "未設定",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            if (!granted && onClick != null) {
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onClick) { Text("設定") }
            }
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Text(message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

private fun formatSyncTime(millis: Long?): String {
    if (millis == null) return "まだ同期していません"
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"))
}

private fun launchSimManagementSettings(context: Context) {
    val actions = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Settings.ACTION_MANAGE_ALL_SIM_PROFILES_SETTINGS)
        }
        add(Settings.ACTION_WIRELESS_SETTINGS)
        add(Settings.ACTION_SETTINGS)
    }

    launchSettingsScreen(context, actions, "SIM設定画面を開けませんでした")
}

private fun launchTetheringSettings(context: Context) {
    launchSettingsScreen(
        context = context,
        actions = listOf(
            ACTION_TETHER_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_SETTINGS
        ),
        failureMessage = "テザリング設定画面を開けませんでした"
    )
}

private fun launchSettingsScreen(
    context: Context,
    actions: List<String>,
    failureMessage: String
) {
    actions.forEach { action ->
        try {
            context.startActivity(
                Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        } catch (_: ActivityNotFoundException) {
            // Try the next, more general Android settings screen.
        } catch (_: SecurityException) {
            // Some manufacturers restrict individual settings activities.
        }
    }

    Toast.makeText(context, failureMessage, Toast.LENGTH_LONG).show()
}

private const val ACTION_TETHER_SETTINGS = "android.settings.TETHER_SETTINGS"
