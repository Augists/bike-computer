package com.augists.bikecomputer.core.nav

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RerouteDeciderTest {

    @Test
    fun `持续偏航十秒才触发`() {
        val decider = RerouteDecider()
        assertFalse(decider.shouldReroute(100.0, 0))
        assertFalse(decider.shouldReroute(100.0, 5_000))
        assertFalse(decider.shouldReroute(100.0, 9_999))
        assertTrue(decider.shouldReroute(100.0, 10_000))
    }

    @Test
    fun `短暂偏航不触发`() {
        val decider = RerouteDecider()
        assertFalse(decider.shouldReroute(100.0, 0))
        assertFalse(decider.shouldReroute(100.0, 3_000))
        assertFalse(decider.shouldReroute(10.0, 4_000))
        assertFalse(decider.shouldReroute(100.0, 5_000))
        assertFalse(decider.shouldReroute(100.0, 12_000))
        assertTrue(decider.shouldReroute(100.0, 15_000))
    }

    @Test
    fun `触发后有冷却期不会连续触发`() {
        val decider = RerouteDecider()
        assertFalse(decider.shouldReroute(100.0, 0))
        assertTrue(decider.shouldReroute(100.0, 10_000))
        assertFalse(decider.shouldReroute(100.0, 20_000))
        assertFalse(decider.shouldReroute(100.0, 35_000))
        assertTrue(decider.shouldReroute(100.0, 45_000))
    }

    @Test
    fun `在路线上时始终不触发`() {
        val decider = RerouteDecider()
        var t = 0L
        while (t <= 60_000L) {
            assertFalse(decider.shouldReroute(5.0, t))
            t += 5_000L
        }
    }

    @Test
    fun `重置之后再偏航需要重新计时`() {
        val decider = RerouteDecider()
        assertFalse(decider.shouldReroute(100.0, 0))
        decider.reset()
        assertFalse(decider.shouldReroute(100.0, 5_000))
        assertTrue(decider.shouldReroute(100.0, 15_000))
    }
}
