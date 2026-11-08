package com.augists.bikecomputer.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {

    @Test
    fun `赤道上一度经度约等于 111 公里`() {
        val d = Geo.distanceMeters(0.0, 0.0, 0.0, 1.0)
        assertEquals(111_194.9, d, 100.0)
    }

    @Test
    fun `同一点距离为零`() {
        assertEquals(0.0, Geo.distanceMeters(39.9, 116.4, 39.9, 116.4), 0.0)
    }

    @Test
    fun `正北方向方位角为零`() {
        val bearing = Geo.bearingDegrees(39.9, 116.4, 40.0, 116.4)
        assertTrue("bearing=$bearing", bearing < 0.5 || bearing > 359.5)
    }

    @Test
    fun `正东方向方位角约为 90`() {
        val bearing = Geo.bearingDegrees(39.9, 116.4, 39.9, 116.5)
        assertEquals(90.0, bearing, 1.0)
    }

    @Test
    fun `角度差取最小夹角`() {
        assertEquals(10.0, Geo.angleDeltaDegrees(355.0, 5.0), 0.001)
        assertEquals(180.0, Geo.angleDeltaDegrees(0.0, 180.0), 0.001)
    }

    @Test
    fun `MET 随速度单调上升`() {
        val slow = Geo.metForSpeed(2.0)   // 7.2 km/h
        val fast = Geo.metForSpeed(8.0)   // 28.8 km/h
        assertTrue("slow=$slow fast=$fast", fast > slow)
    }

    @Test
    fun `短距离估算合理`() {
        // 纬度方向 0.0001 度 ≈ 11.1 米
        val d = Geo.distanceMeters(39.9, 116.4, 39.9001, 116.4)
        assertEquals(11.1, d, 0.5)
    }
}
