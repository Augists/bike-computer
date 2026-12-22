package com.augists.bikecomputer.core.model

import com.augists.bikecomputer.core.ble.BleSensorState
import org.junit.Assert.assertEquals
import org.junit.Test

class HudFieldTest {

    @Test
    fun `编码与解码往返一致且残缺输入自动补齐 4 格`() {
        val custom = listOf(HudField.GRADE, HudField.HEART_RATE, HudField.LAP_DISTANCE, HudField.ALTITUDE)
        assertEquals(custom, HudField.decode(HudField.encode(custom)))
        assertEquals(HudField.DEFAULTS, HudField.decode(null))
        assertEquals(HudField.DEFAULTS, HudField.decode(""))

        val partial = HudField.decode("grade,unknown_key")
        assertEquals(4, partial.size)
        assertEquals(HudField.GRADE, partial[0])
    }

    @Test
    fun `支持公制与英制格式化及传感器缺省显示`() {
        val snapshot = RideSnapshot(
            distanceM = 16_093.44,
            elapsedMs = 3_600_000L,
            movingMs = 3_000_000L,
            avgMovingSpeedMps = 5.0,
            ascentM = 100.0,
            gradePercent = 4.5,
            lapDistanceM = 1_000.0,
            lapCount = 2,
        )
        val noSensor = BleSensorState()
        val withSensor = BleSensorState(heartRateBpm = 152, cadenceRpm = 88)

        assertEquals("16.09", HudField.DISTANCE.format(snapshot, noSensor, imperial = false).value)
        assertEquals("km", HudField.DISTANCE.format(snapshot, noSensor, imperial = false).unit)
        assertEquals("10.00", HudField.DISTANCE.format(snapshot, noSensor, imperial = true).value)
        assertEquals("mi", HudField.DISTANCE.format(snapshot, noSensor, imperial = true).unit)

        assertEquals("—", HudField.HEART_RATE.format(snapshot, noSensor, imperial = false).value)
        assertEquals("152", HudField.HEART_RATE.format(snapshot, withSensor, imperial = false).value)
        assertEquals("88", HudField.CADENCE.format(snapshot, withSensor, imperial = false).value)
    }
}
