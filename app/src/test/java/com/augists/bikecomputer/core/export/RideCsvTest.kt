package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.RideEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份汇总 CSV 测试。 */
class RideCsvTest {

    private fun ride(
        id: String = "r1",
        name: String = "周末环线",
        startedAtMs: Long = 1_700_000_000_000L,
        distanceM: Double = 12_480.0,
        movingMs: Long = 28 * 60_000L,
        elapsedMs: Long = 31 * 60_000L,
        ascentM: Double = 186.0,
        avgSpeedMps: Double = 7.4,
        maxSpeedMps: Double = 12.4,
        caloriesKcal: Double = 312.0,
    ) = RideEntity(
        id = id,
        startedAtMs = startedAtMs,
        distanceM = distanceM,
        movingMs = movingMs,
        elapsedMs = elapsedMs,
        ascentM = ascentM,
        avgMovingSpeedMps = avgSpeedMps,
        maxSpeedMps = maxSpeedMps,
        caloriesKcal = caloriesKcal,
        name = name,
        finished = true,
    )

    @Test
    fun `表头和数据行都在`() {
        val csv = RideCsv.build(listOf(RideCsv.Row(ride(), pointCount = 300)))
        val lines = csv.trim().split("\r\n")
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("开始时间,名称,距离"))
        assertTrue("距离应换算成公里", lines[1].contains(",12.5,"))
        assertTrue("均速应换算成 km/h", lines[1].contains(",26.6,"))
        assertTrue(lines[1].endsWith(",300"))
    }

    @Test
    fun `空列表只有表头`() {
        val csv = RideCsv.build(emptyList())
        assertEquals(1, csv.trim().split("\r\n").size)
    }

    @Test
    fun `名称里的逗号和引号会被转义`() {
        val csv = RideCsv.build(
            listOf(RideCsv.Row(ride(name = "带,逗号\"引号"), pointCount = 1)),
        )
        assertTrue("含逗号的字段要加引号", csv.contains("\"带,逗号\"\"引号\""))
    }

    @Test
    fun `没有名称时用时间兜底`() {
        val csv = RideCsv.build(listOf(RideCsv.Row(ride(name = ""), pointCount = 0)))
        // 不应出现连续两个逗号（空名称字段）
        assertTrue(csv.lines()[1].split(",")[1].isNotBlank())
    }
}
