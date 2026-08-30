package com.kyanro.sim_speed_viewer.monitoring

import com.kyanro.sim_speed_viewer.data.system.CounterSnapshot
import java.util.ArrayDeque

data class SpeedSample(
    val downloadBytesPerSecond: Long,
    val uploadBytesPerSecond: Long,
    val rxDeltaBytes: Long,
    val txDeltaBytes: Long,
    val intervalNanos: Long,
    val reset: Boolean
)

class SpeedCalculator(private val smoothingWindow: Int = 4) {
    private var previous: CounterSnapshot? = null
    private val downloadHistory = ArrayDeque<Long>()
    private val uploadHistory = ArrayDeque<Long>()

    init {
        require(smoothingWindow > 0)
    }

    fun add(snapshot: CounterSnapshot): SpeedSample {
        val last = previous
        previous = snapshot
        val mustReset = last == null ||
            last.sourceKey != snapshot.sourceKey ||
            snapshot.elapsedRealtimeNanos <= last.elapsedRealtimeNanos ||
            snapshot.rxBytes < last.rxBytes ||
            snapshot.txBytes < last.txBytes

        if (mustReset) {
            downloadHistory.clear()
            uploadHistory.clear()
            return SpeedSample(0, 0, 0, 0, 0, reset = true)
        }

        val elapsed = snapshot.elapsedRealtimeNanos - last!!.elapsedRealtimeNanos
        val rxDelta = snapshot.rxBytes - last.rxBytes
        val txDelta = snapshot.txBytes - last.txBytes
        val download = bytesPerSecond(rxDelta, elapsed)
        val upload = bytesPerSecond(txDelta, elapsed)
        addBounded(downloadHistory, download)
        addBounded(uploadHistory, upload)

        return SpeedSample(
            downloadBytesPerSecond = downloadHistory.average().toLong(),
            uploadBytesPerSecond = uploadHistory.average().toLong(),
            rxDeltaBytes = rxDelta,
            txDeltaBytes = txDelta,
            intervalNanos = elapsed,
            reset = false
        )
    }

    fun reset() {
        previous = null
        downloadHistory.clear()
        uploadHistory.clear()
    }

    private fun bytesPerSecond(bytes: Long, nanos: Long): Long {
        if (bytes <= 0 || nanos <= 0) return 0
        return (bytes.toDouble() * NANOS_PER_SECOND / nanos.toDouble()).toLong().coerceAtLeast(0)
    }

    private fun addBounded(queue: ArrayDeque<Long>, value: Long) {
        queue.addLast(value)
        while (queue.size > smoothingWindow) queue.removeFirst()
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000.0
    }
}
