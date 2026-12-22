package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateZonesTest {

    private fun pt(seq: Int, hr: Int) = TrackPointEntity(
        rideId = "r1",
        seq = seq,
        wallMs = seq * 1000L,
        elapsedMs = seq * 1000L,
        lat = 31.0,
        lon = 121.0,
        altitudeM = 10.0,
        speedMps = 6.0,
        bearingDeg = 0f,
        accuracyM = 5f,
        hrBpm = hr,
    )

    @Test
    fun `按最大心率准确划分 5 个区间并过滤 0 值`() {
        // maxHr = 200 -> Z1 <120, Z2 120..139, Z3 140..159, Z4 160..179, Z5 >=180
        val points = listOf(
            pt(0, 0),    // 无心率忽略
            pt(1, 110),  // Z1
            pt(2, 130),  // Z2
            pt(3, 150),  // Z3
            pt(4, 170),  // Z4
            pt(5, 185),  // Z5
        )
        val zones = HeartRateZones.analyze(points, maxHrBpm = 200)
        assertEquals(5, zones.size)
        zones.forEach { z ->
            assertEquals(1, z.count)
            assertEquals(0.2f, z.fraction, 0.001f)
        }
    }

    @Test
    fun `无有效心率时返回空列表`() {
        assertTrue(HeartRateZones.analyze(listOf(pt(0, 0), pt(1, 0))).isEmpty())
    }
}
