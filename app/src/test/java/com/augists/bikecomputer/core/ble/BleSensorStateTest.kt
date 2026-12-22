package com.augists.bikecomputer.core.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleSensorStateTest {
    @Test
    fun `发起连接和确认订阅都不能代表已收到样本`() {
        val connecting = BleSensorState(connectedAddress = "test", phase = BleConnectionPhase.CONNECTING)
        assertFalse(connecting.connected)
        val subscribed = connecting.copy(phase = BleConnectionPhase.SUBSCRIBED, hrReady = true)
        assertTrue(subscribed.connected)
        assertFalse(subscribed.hasLiveData)
        assertFalse(subscribed.hadData)
    }

    @Test
    fun `心率继续上报也不会保留已经过期的速度和踏频`() {
        val state = BleSensorState(
            phase = BleConnectionPhase.SUBSCRIBED,
            speedMps = 8.0,
            speedUpdatedAtMs = 1_000L,
            cadenceRpm = 80,
            cadenceUpdatedAtMs = 2_000L,
            heartRateBpm = 130,
            heartRateUpdatedAtMs = 6_000L,
        )
        val afterSpeedExpires = state.freshReadings(6_000L)
        assertNull(afterSpeedExpires.speedMps)
        assertEquals(80, afterSpeedExpires.cadenceRpm)
        val afterCadenceExpires = afterSpeedExpires.freshReadings(7_000L)
        assertNull(afterCadenceExpires.cadenceRpm)
        assertEquals(130, afterCadenceExpires.heartRateBpm)
        assertEquals(18_000L, afterCadenceExpires.nextReadingExpiryMs())
        val afterHeartRateExpires = afterCadenceExpires.freshReadings(18_000L)
        assertFalse(afterHeartRateExpires.hasLiveData)
        assertTrue(afterHeartRateExpires.hadData)
    }
}
