package com.kyanro.sim_speed_viewer.monitoring

import com.kyanro.sim_speed_viewer.data.model.TransportType
import com.kyanro.sim_speed_viewer.data.system.CounterSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedCalculatorTest {
    @Test
    fun calculatesBytesPerSecondFromCounterDelta() {
        val calculator = SpeedCalculator(smoothingWindow = 1)
        assertTrue(calculator.add(snapshot(1_000, 500, 1_000_000_000)).reset)

        val result = calculator.add(snapshot(3_048, 1_524, 2_000_000_000))

        assertEquals(2_048, result.downloadBytesPerSecond)
        assertEquals(1_024, result.uploadBytesPerSecond)
        assertEquals(2_048, result.rxDeltaBytes)
        assertEquals(1_024, result.txDeltaBytes)
    }

    @Test
    fun smoothsRecentSamples() {
        val calculator = SpeedCalculator(smoothingWindow = 2)
        calculator.add(snapshot(0, 0, 1_000_000_000))
        calculator.add(snapshot(1_000, 500, 2_000_000_000))

        val result = calculator.add(snapshot(4_000, 1_500, 3_000_000_000))

        assertEquals(2_000, result.downloadBytesPerSecond)
        assertEquals(750, result.uploadBytesPerSecond)
    }

    @Test
    fun resetsWhenNetworkSourceChanges() {
        val calculator = SpeedCalculator()
        calculator.add(snapshot(100, 100, 1_000_000_000, "WIFI:wlan0"))

        val result = calculator.add(snapshot(5_000, 5_000, 2_000_000_000, "MOBILE:1"))

        assertTrue(result.reset)
        assertEquals(0, result.rxDeltaBytes)
        assertEquals(0, result.downloadBytesPerSecond)
    }

    @Test
    fun resetsWhenCountersGoBackwards() {
        val calculator = SpeedCalculator()
        calculator.add(snapshot(1_000, 1_000, 1_000_000_000))

        val result = calculator.add(snapshot(100, 100, 2_000_000_000))

        assertTrue(result.reset)
        assertEquals(0, result.downloadBytesPerSecond)
    }

    private fun snapshot(
        rx: Long,
        tx: Long,
        nanos: Long,
        source: String = "WIFI:wlan0"
    ) = CounterSnapshot(
        rxBytes = rx,
        txBytes = tx,
        elapsedRealtimeNanos = nanos,
        transport = if (source.startsWith("WIFI")) TransportType.WIFI else TransportType.MOBILE,
        sourceKey = source
    )
}
