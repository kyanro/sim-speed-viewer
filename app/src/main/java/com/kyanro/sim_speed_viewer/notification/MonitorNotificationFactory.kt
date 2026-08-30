package com.kyanro.sim_speed_viewer.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import com.kyanro.sim_speed_viewer.MainActivity
import com.kyanro.sim_speed_viewer.R
import com.kyanro.sim_speed_viewer.data.model.SpeedSnapshot
import com.kyanro.sim_speed_viewer.monitoring.NetworkMonitorService
import com.kyanro.sim_speed_viewer.util.ByteFormatter
import java.text.DecimalFormat

class MonitorNotificationFactory(private val context: Context) {
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun build(snapshot: SpeedSnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, NetworkMonitorService::class.java).setAction(NetworkMonitorService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat_speed),
            context.getString(R.string.monitor_stop),
            stopIntent
        ).build()

        val todayUsage = snapshot.activeSimTodayBytes
        val simName = snapshot.activeSimName
        val title = todayUsage?.let { bytes ->
            "${simName ?: "データSIM"} 今日 ${ByteFormatter.bytes(bytes)}"
        } ?: simName?.let { "$it 今日の通信量を取得中" }
            ?: context.getString(R.string.monitor_notification_title)

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_speed)
            .setContentTitle(title)
            .setContentText(
                "↓ ${ByteFormatter.speed(snapshot.downloadBytesPerSecond)}  " +
                    "↑ ${ByteFormatter.speed(snapshot.uploadBytesPerSecond)}"
            )
            .setSubText(snapshot.transport.label)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT >= 37) {
            val style = Notification.MetricStyle()
            if (todayUsage != null) {
                style
                    .addMetric(usageMetric(todayUsage, "SIM今日"))
                    .addMetric(speedMetric(snapshot.downloadBytesPerSecond, "下り"))
                    .addMetric(speedMetric(snapshot.uploadBytesPerSecond, "上り"))
                    .setCriticalMetric(0)
            } else {
                style
                    .addMetric(speedMetric(snapshot.downloadBytesPerSecond, "下り"))
                    .addMetric(speedMetric(snapshot.uploadBytesPerSecond, "上り"))
                    .setCriticalMetric(0)
            }
            builder
                .setStyle(style)
                .setShortCriticalText(
                    todayUsage?.let(::shortUsage) ?: shortSpeed(snapshot.downloadBytesPerSecond)
                )
                .setRequestPromotedOngoing(true)
        }
        return builder.build()
    }

    fun notify(snapshot: SpeedSnapshot) {
        notificationManager.notify(NOTIFICATION_ID, build(snapshot))
    }

    @androidx.annotation.RequiresApi(37)
    private fun speedMetric(bytesPerSecond: Long, label: String): Notification.Metric {
        val value: Float
        val unit: String
        if (bytesPerSecond >= 1024L * 1024L) {
            value = bytesPerSecond / (1024f * 1024f)
            unit = "MB/s"
        } else {
            value = bytesPerSecond / 1024f
            unit = "KB/s"
        }
        return Notification.Metric(
            Notification.Metric.FixedFloat(value, unit, 0, 1),
            label
        )
    }

    @androidx.annotation.RequiresApi(37)
    private fun usageMetric(bytes: Long, label: String): Notification.Metric {
        val value: Float
        val unit: String
        val maximumFractionDigits: Int
        when {
            bytes >= GIBIBYTE -> {
                value = bytes / GIBIBYTE.toFloat()
                unit = "GB"
                maximumFractionDigits = 1
            }
            bytes >= MEBIBYTE -> {
                value = bytes / MEBIBYTE.toFloat()
                unit = "MB"
                maximumFractionDigits = 1
            }
            bytes >= KIBIBYTE -> {
                value = bytes / KIBIBYTE.toFloat()
                unit = "KB"
                maximumFractionDigits = 0
            }
            else -> {
                value = bytes.toFloat()
                unit = "B"
                maximumFractionDigits = 0
            }
        }
        return Notification.Metric(
            Notification.Metric.FixedFloat(value, unit, 0, maximumFractionDigits),
            label
        )
    }

    private fun shortUsage(bytes: Long): String = when {
        bytes >= 10 * GIBIBYTE -> "本日${bytes / GIBIBYTE}G"
        bytes >= GIBIBYTE -> "本日${ONE_DECIMAL.format(bytes / GIBIBYTE.toDouble())}G"
        bytes >= 10 * MEBIBYTE -> "本日${bytes / MEBIBYTE}M"
        bytes >= MEBIBYTE -> "本日${ONE_DECIMAL.format(bytes / MEBIBYTE.toDouble())}M"
        bytes >= KIBIBYTE -> "本日${bytes / KIBIBYTE}K"
        else -> "本日${bytes}B"
    }

    private fun shortSpeed(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1024L * 1024L -> "↓${ONE_DECIMAL.format(bytesPerSecond / (1024.0 * 1024.0))}M"
        bytesPerSecond >= 1024L -> "↓${(bytesPerSecond / 1024L)}K"
        else -> "↓${bytesPerSecond}B"
    }

    companion object {
        const val CHANNEL_ID = "network_speed_monitor"
        const val NOTIFICATION_ID = 1001
        private const val KIBIBYTE = 1024L
        private const val MEBIBYTE = 1024L * KIBIBYTE
        private const val GIBIBYTE = 1024L * MEBIBYTE
        private val ONE_DECIMAL = DecimalFormat("0.0")
    }
}
