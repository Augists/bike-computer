package com.augists.bikecomputer.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordTransformTest {

    private val beijingLat = 39.908
    private val beijingLon = 116.397

    @Test
    fun `中国境内坐标会被偏移`() {
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(beijingLat, beijingLon)
        val offset = CoordTransform.approxDistanceMeters(beijingLat, beijingLon, gcjLat, gcjLon)
        assertTrue("offset=$offset", offset in 100.0..800.0)
        assertFalse(gcjLat == beijingLat)
    }

    @Test
    fun `境外坐标不做偏移`() {
        val (lat, lon) = CoordTransform.wgs84ToGcj02(48.8566, 2.3522)
        assertEquals(48.8566, lat, 1e-9)
        assertEquals(2.3522, lon, 1e-9)
        assertTrue(CoordTransform.outOfChina(48.8566, 2.3522))
    }

    @Test
    fun `往返转换回到原点`() {
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(beijingLat, beijingLon)
        val (wgsLat, wgsLon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
        assertEquals(beijingLat, wgsLat, 1e-6)
        assertEquals(beijingLon, wgsLon, 1e-6)
    }

    @Test
    fun `多次往返不会漂移`() {
        var lat = 30.2741
        var lon = 120.1551
        repeat(20) {
            val (gLat, gLon) = CoordTransform.wgs84ToGcj02(lat, lon)
            val (wLat, wLon) = CoordTransform.gcj02ToWgs84(gLat, gLon)
            lat = wLat
            lon = wLon
        }
        assertEquals(30.2741, lat, 1e-5)
        assertEquals(120.1551, lon, 1e-5)
    }

    @Test
    fun `上海地区的往返精度`() {
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(31.2304, 121.4737)
        val (wgsLat, wgsLon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
        val error = CoordTransform.approxDistanceMeters(31.2304, 121.4737, wgsLat, wgsLon)
        assertTrue("error=${error}m", error < 1.0)
    }
}
