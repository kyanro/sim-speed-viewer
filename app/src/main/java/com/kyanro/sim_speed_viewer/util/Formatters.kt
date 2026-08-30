package com.kyanro.sim_speed_viewer.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object ByteFormatter {
    fun bytes(value: Long): String = format(value.coerceAtLeast(0), false)

    fun speed(value: Long): String = "${format(value.coerceAtLeast(0), true)}/s"

    private fun format(value: Long, speed: Boolean): String {
        val suffix = if (speed) "" else ""
        return when {
            value >= GIB -> "${oneDecimal(value.toDouble() / GIB)} GB$suffix"
            value >= MIB -> "${oneDecimal(value.toDouble() / MIB)} MB$suffix"
            value >= KIB -> "${oneDecimal(value.toDouble() / KIB)} KB$suffix"
            else -> "$value B$suffix"
        }
    }

    private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private const val KIB = 1024L
    private const val MIB = KIB * 1024L
    private const val GIB = MIB * 1024L
}

object DateFormatter {
    private val full = DateTimeFormatter.ofPattern("yyyy年M月d日")
    private val short = DateTimeFormatter.ofPattern("M/d")

    fun full(date: LocalDate): String = date.format(full)
    fun short(date: LocalDate): String = date.format(short)
}
