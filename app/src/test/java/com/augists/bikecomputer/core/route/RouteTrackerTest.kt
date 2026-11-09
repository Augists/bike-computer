package com.augists.bikecomputer.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTrackerTest {

    /** 一条朝东的直线路线，长度约 854 米 */
    private fun eastWestRoute(
        elevations: List<Double> = listOf(100.0, 110.0, 120.0),
    ): Route {
        val lons = listOf(116.400, 116.405, 116.410)
        return Route(
            id = "r1",
            name = "测试路线",
            points = lons.mapIndexed { i, lon ->
                RoutePoint(39.9, lon, elevations.getOrElse(i) { Double.NaN })
            },
        )
    }

    @Test
    fun `路线总长与累计距离正确`() {
        val route = eastWestRoute()
        assertEquals(854.0, route.totalDistanceM, 10.0)
        assertEquals(0.0, route.cumulativeDistances[0], 1e-6)
        assertEquals(427.0, route.cumulativeDistances[1], 5.0)
    }

    @Test
    fun `路线中点的投影`() {
        val tracker = RouteTracker(eastWestRoute())
        val progress = tracker.onFix(39.9, 116.405)!!
        assertEquals(427.0, progress.distanceAlongM, 5.0)
        assertEquals(427.0, progress.remainingM, 5.0)
        assertEquals(0.0, progress.offRouteM, 1.0)
        assertEquals(0.5, progress.fraction, 0.02)
        assertTrue(progress.onRoute)
    }

    @Test
    fun `偏离路线时给出垂直距离`() {
        val tracker = RouteTracker(eastWestRoute())
        // 纬度偏北 0.0001 度 ≈ 11.05 米
        val progress = tracker.onFix(39.9001, 116.405)!!
        assertEquals(11.05, progress.offRouteM, 0.5)
        assertTrue(progress.onRoute)
        assertEquals(427.0, progress.distanceAlongM, 5.0)
    }

    @Test
    fun `远离路线时标记为偏航`() {
        val tracker = RouteTracker(eastWestRoute())
        val progress = tracker.onFix(39.91, 116.405)!!
        assertFalse(progress.onRoute)
        assertTrue("offRoute=${progress.offRouteM}", progress.offRouteM > 50)
    }

    @Test
    fun `起点位置`() {
        val tracker = RouteTracker(eastWestRoute())
        val progress = tracker.onFix(39.9, 116.400)!!
        assertEquals(0.0, progress.distanceAlongM, 1.0)
        assertEquals(854.0, progress.remainingM, 10.0)
        assertEquals(0.0, progress.fraction, 0.01)
    }

    @Test
    fun `终点之后不再前进`() {
        val tracker = RouteTracker(eastWestRoute())
        val progress = tracker.onFix(39.9, 116.420)!!
        assertEquals(854.0, progress.distanceAlongM, 10.0)
        assertEquals(0.0, progress.remainingM, 1.0)
        assertEquals(1.0, progress.fraction, 0.01)
    }

    @Test
    fun `剩余爬升随着前进递减`() {
        val route = eastWestRoute(elevations = listOf(100.0, 130.0, 160.0))
        val tracker = RouteTracker(route)

        val atStart = tracker.onFix(39.9, 116.400)!!
        val atEnd = tracker.onFix(39.9, 116.410)!!

        assertTrue("起点剩余爬升=${atStart.remainingAscentM}", atStart.remainingAscentM > 40)
        assertTrue("终点剩余爬升=${atEnd.remainingAscentM}", atEnd.remainingAscentM < 5)
    }

    @Test
    fun `只有一个点时返回 null`() {
        val route = Route("r", "单点", listOf(RoutePoint(39.9, 116.4)))
        val tracker = RouteTracker(route)
        assertEquals(null, tracker.onFix(39.9, 116.4))
    }

    @Test
    fun `沿路线前进时里程单调不减`() {
        val tracker = RouteTracker(eastWestRoute())
        var last = 0.0
        var lon = 116.400
        while (lon <= 116.410) {
            val progress = tracker.onFix(39.9, lon)
            assertNotNull(progress)
            assertTrue("里程回退: ${progress!!.distanceAlongM} < $last", progress.distanceAlongM >= last - 2.0)
            last = progress.distanceAlongM
            lon += 0.0005
        }
    }
}
