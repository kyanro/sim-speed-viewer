package com.kyanro.sim_speed_viewer.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ByteFormatterTest {
    @Test
    fun formatsBytesUsingBinaryUnits() {
        assertEquals("0 B", ByteFormatter.bytes(0))
        assertEquals("1.0 KB", ByteFormatter.bytes(1_024))
        assertEquals("1.5 MB", ByteFormatter.bytes(1_572_864))
        assertEquals("2.0 GB", ByteFormatter.bytes(2_147_483_648))
    }

    @Test
    fun formatsSpeedAndClampsNegativeValues() {
        assertEquals("2.0 KB/s", ByteFormatter.speed(2_048))
        assertEquals("0 B/s", ByteFormatter.speed(-1))
    }
}
