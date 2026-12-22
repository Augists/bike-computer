package com.augists.bikecomputer.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteReverserTest {

    @Test
    fun `返程翻转逆序航点重算爬升并二次翻转还原命名`() {
        // 一条持续上坡路线（10m -> 60m -> 110m）
        val uphill = Route(
            id = "r1",
            name = "妙峰山爬坡",
            points = listOf(
                RoutePoint(40.00, 116.00, 10.0),
                RoutePoint(40.01, 116.00, 60.0),
                RoutePoint(40.02, 116.00, 110.0),
            ),
        )
        val downhill = RouteReverser.reverse(uphill)
        assertEquals("妙峰山爬坡（返程）", downhill.name)
        assertEquals(40.02, downhill.points.first().lat, 0.0001)
        assertEquals(40.00, downhill.points.last().lat, 0.0001)
        assertTrue("上坡原路线应有明显爬升", uphill.totalAscentM >= 95.0)
        assertEquals(0.0, downhill.totalAscentM, 0.01)

        val restored = RouteReverser.reverse(downhill)
        assertEquals("妙峰山爬坡", restored.name)
        assertTrue("二次翻转后恢复爬升", restored.totalAscentM >= 95.0)
    }
}
