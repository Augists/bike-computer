package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.RideEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** 单周骑行汇总桶，用于渲染近 N 周里程趋势柱状图。 */
data class WeekBucket(
    val weekStart: LocalDate,
    val label: String,
    val distanceM: Double,
    val rideCount: Int,
    val isCurrentWeek: Boolean,
)

/** 纯函数计算近 N 周每周骑行里程趋势，便于单元测试。 */
object WeeklyStats {

    private val LABEL_FMT = DateTimeFormatter.ofPattern("M/d")

    fun build(
        rides: List<RideEntity>,
        weeks: Int = 8,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<WeekBucket> {
        val count = weeks.coerceAtLeast(1)
        val currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val firstMonday = currentMonday.minusWeeks((count - 1).toLong())

        val distByWeek = DoubleArray(count)
        val ridesByWeek = IntArray(count)

        for (ride in rides) {
            if (!ride.finished) continue
            val rideDate = Instant.ofEpochMilli(ride.startedAtMs).atZone(zone).toLocalDate()
            val rideMonday = rideDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekOffset = java.time.temporal.ChronoUnit.WEEKS.between(firstMonday, rideMonday).toInt()
            if (weekOffset in 0 until count) {
                distByWeek[weekOffset] += ride.distanceM.coerceAtLeast(0.0)
                ridesByWeek[weekOffset] += 1
            }
        }

        return (0 until count).map { idx ->
            val monday = firstMonday.plusWeeks(idx.toLong())
            val isCurrent = idx == count - 1
            WeekBucket(
                weekStart = monday,
                label = if (isCurrent) "本周" else monday.format(LABEL_FMT),
                distanceM = distByWeek[idx],
                rideCount = ridesByWeek[idx],
                isCurrentWeek = isCurrent,
            )
        }
    }

    fun startOfYearMillis(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Long =
        today.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
