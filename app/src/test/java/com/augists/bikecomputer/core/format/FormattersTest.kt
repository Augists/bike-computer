package com.augists.bikecomputer.core.format

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun `时长格式`() {
        assertEquals("0:00", Formatters.duration(0))
        assertEquals("0:05", Formatters.duration(5_000))
        assertEquals("1:05", Formatters.duration(65_000))
        assertEquals("1:00:05", Formatters.duration(3_605_000))
        assertEquals("2:00:00", Formatters.duration(7_200_000))
    }

    @Test
    fun `距离换算`() {
        assertEquals("1.00", Formatters.distance(1000.0))
        assertEquals("0.00", Formatters.distance(0.0))
        assertEquals("1.00", Formatters.distance(1609.344, imperial = true))
    }

    @Test
    fun `速度换算`() {
        assertEquals("36.0", Formatters.speed(10.0))
        assertEquals("0.0", Formatters.speed(0.0))
        assertEquals("22.4", Formatters.speed(10.0, imperial = true))
    }

    @Test
    fun `海拔取整`() {
        assertEquals("123", Formatters.elevation(123.4))
        assertEquals("--", Formatters.elevation(Double.NaN))
    }

    @Test
    fun `卡路里取整`() {
        assertEquals("0", Formatters.calories(0.0))
        assertEquals("123", Formatters.calories(123.6))
    }

    @Test
    fun `单位标签`() {
        assertEquals("km", Formatters.distanceUnit(imperial = false))
        assertEquals("mi", Formatters.distanceUnit(imperial = true))
        assertEquals("km/h", Formatters.speedUnit(imperial = false))
        assertEquals("mph", Formatters.speedUnit(imperial = true))
    }
}
