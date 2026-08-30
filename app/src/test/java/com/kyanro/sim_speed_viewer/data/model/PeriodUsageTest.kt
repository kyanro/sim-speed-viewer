package com.kyanro.sim_speed_viewer.data.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodUsageTest {
    @Test
    fun totalsOnlyTheRequestedSim() {
        val usage = periodUsage(
            SimUsage(10, "SIM 1", UsageTotals(100, 20), Attribution.CONFIRMED),
            SimUsage(10, "SIM 1", UsageTotals(30, 5), Attribution.ESTIMATED),
            SimUsage(20, "SIM 2", UsageTotals(500, 50), Attribution.CONFIRMED),
            SimUsage(null, "SIM未分類", UsageTotals(1_000, 100), Attribution.UNATTRIBUTED)
        )

        assertEquals(UsageTotals(130, 25), usage.totalsForSim(10))
        assertEquals(UsageTotals(500, 50), usage.totalsForSim(20))
        assertEquals(UsageTotals(), usage.totalsForSim(30))
    }

    @Test
    fun totalsUnattributedUsageSeparately() {
        val usage = periodUsage(
            SimUsage(10, "SIM 1", UsageTotals(100, 20), Attribution.CONFIRMED),
            SimUsage(null, "SIM未分類", UsageTotals(1_000, 100), Attribution.UNATTRIBUTED)
        )

        assertEquals(UsageTotals(1_000, 100), usage.unattributedSimTotals())
    }

    private fun periodUsage(vararg simUsage: SimUsage) = PeriodUsage(
        range = DateRange(LocalDate.of(2026, 8, 30), LocalDate.of(2026, 8, 30)),
        simUsage = simUsage.toList()
    )
}
