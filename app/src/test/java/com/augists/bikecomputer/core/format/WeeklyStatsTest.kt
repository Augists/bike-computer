package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.RideEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class WeeklyStatsTest {

    private fun rideOn(date: LocalDate, distanceM: Double, finished: Boolean = true): RideEntity =
        RideEntity(
            id = "${date}_${distanceM}",
            startedAtMs = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + 3_600_000L,
            distanceM = distanceM,
            finished = finished,
        )

    @Test
    fun `按周准确归桶并忽略未结束和超出窗口的记录`() {
        val today = LocalDate.of(2026, 12, 7) // Monday
        val rides = listOf(
            rideOn(today, 20_000.0),
            rideOn(today.plusDays(1), 5_000.0, finished = false), // 未结束忽略
            rideOn(today.minusWeeks(1).plusDays(2), 15_000.0),
            rideOn(today.minusWeeks(1).plusDays(4), 10_000.0),
            rideOn(today.minusWeeks(7), 8_000.0),
            rideOn(today.minusWeeks(8), 99_000.0), // 超出 8 周窗口忽略
        )
        val buckets = WeeklyStats.build(rides, weeks = 8, today = today, zone = ZoneOffset.UTC)

        assertEquals(8, buckets.size)
        assertTrue(buckets.last().isCurrentWeek)
        assertEquals("本周", buckets.last().label)
        assertEquals(20_000.0, buckets.last().distanceM, 0.01)
        assertEquals(25_000.0, buckets[6].distanceM, 0.01)
        assertEquals(2, buckets[6].rideCount)
        assertEquals(8_000.0, buckets[0].distanceM, 0.01)
    }
}
