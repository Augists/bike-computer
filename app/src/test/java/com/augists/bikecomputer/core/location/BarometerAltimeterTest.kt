package com.augists.bikecomputer.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarometerAltimeterTest {

    @Test
    fun `无气压读数时原样返回 GPS 海拔`() {
        val alt = BarometerAltimeter()
        assertFalse(alt.hasPressure)
        assertEquals(123.4, alt.fuseWithGps(123.4, 8f), 0.001)
    }

    @Test
    fun `气压计校准后能过滤 GPS 尖刺并精准反映真实爬升`() {
        val alt = BarometerAltimeter(calibrationAlpha = 0.05)
        // 海平面基准气压 1013.25 hPa，GPS 给出可靠初始海拔 50m
        alt.onPressureHpa(1013.25)
        val initial = alt.fuseWithGps(50.0, 6f)
        assertTrue(alt.isCalibrated)
        assertEquals(50.0, initial, 0.01)

        // 气压下降约 1.2 hPa（实际约上升 10 米），同时 GPS 精度很差且乱跳到 120m
        repeat(20) { alt.onPressureHpa(1012.05) }
        val climbed = alt.fuseWithGps(120.0, 35f)
        assertTrue("应在 58~62m 附近，实际=$climbed", climbed in 58.0..62.0)
    }

    @Test
    fun `异常气压读数被安全忽略`() {
        val alt = BarometerAltimeter()
        alt.onPressureHpa(Double.NaN)
        alt.onPressureHpa(-5.0)
        alt.onPressureHpa(1500.0)
        assertFalse(alt.hasPressure)
    }
}
