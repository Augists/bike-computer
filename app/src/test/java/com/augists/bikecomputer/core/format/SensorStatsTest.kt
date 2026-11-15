package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 心率/踏频汇总测试。 */
class SensorStatsTest {

    private fun point(seq: Int, hr: Int = 0, cad: Int = 0) = TrackPointEntity(
        rideId = "r",
        seq = seq,
        wallMs = 1_000L * seq,
        elapsedMs = 1_000L * seq,
        lat = 39.9,
        lon = 116.4,
        altitudeM = 50.0,
        speedMps = 6.0,
        bearingDeg = 0f,
        accuracyM = 5f,
        hrBpm = hr,
        cadenceRpm = cad,
    )

    @Test
    fun `没有任何传感器数据时不显示`() {
        val s = SensorStats.summarize(listOf(point(1), point(2)))
        assertFalse(s.hasHeartRate)
        assertFalse(s.hasCadence)
        assertEquals(0, s.avgHeartRate)
    }

    @Test
    fun `0 值不参与平均`() {
        // 中途才连上心率带：前两个点没有心率，不能把平均值拉低
        val s = SensorStats.summarize(
            listOf(point(1), point(2), point(3, hr = 120), point(4, hr = 140)),
        )
        assertTrue(s.hasHeartRate)
        assertEquals(130, s.avgHeartRate)
        assertEquals(140, s.maxHeartRate)
    }

    @Test
    fun `踏频单独统计`() {
        val s = SensorStats.summarize(
            listOf(point(1, cad = 80), point(2, cad = 90), point(3)),
        )
        assertTrue(s.hasCadence)
        assertEquals(85, s.avgCadence)
        assertEquals(90, s.maxCadence)
        assertFalse(s.hasHeartRate)
    }

    @Test
    fun `心率踏频同时存在`() {
        val s = SensorStats.summarize(
            listOf(point(1, hr = 100, cad = 70), point(2, hr = 120, cad = 90)),
        )
        assertEquals(110, s.avgHeartRate)
        assertEquals(80, s.avgCadence)
        assertEquals(120, s.maxHeartRate)
        assertEquals(90, s.maxCadence)
    }
}
