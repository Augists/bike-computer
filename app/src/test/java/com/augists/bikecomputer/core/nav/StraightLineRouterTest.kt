package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.Geo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 离线直线兜底路由测试。 */
class StraightLineRouterTest {

    @Test
    fun `直线长度等于两点球面距离`() {
        val route = StraightLineRouter.plan(39.90, 116.40, 39.91, 116.42, "测试")
        val expected = Geo.distanceMeters(39.90, 116.40, 39.91, 116.42)
        assertEquals(expected, route.totalDistanceM, expected * 0.01)
        assertTrue("点数应该足够画出线", route.points.size >= 2)
    }

    @Test
    fun `起点终点准确`() {
        val route = StraightLineRouter.plan(39.90, 116.40, 39.91, 116.42, "测试")
        assertEquals(39.90, route.points.first().lat, 1e-9)
        assertEquals(116.40, route.points.first().lon, 1e-9)
        assertEquals(39.91, route.points.last().lat, 1e-6)
        assertEquals(116.42, route.points.last().lon, 1e-6)
    }

    @Test
    fun `很近的距离也不会退化成单点`() {
        // 20 米：点数下限是 2 段 3 个点，RouteTracker 才能正常工作
        val route = StraightLineRouter.plan(39.90, 116.40, 39.90018, 116.40, "很近")
        assertTrue("至少 3 个点", route.points.size >= 3)
        assertEquals(0.0, route.totalDistanceM, 100.0)
    }

    @Test
    fun `路线名带直线标记`() {
        assertEquals("天安门（直线导航）", StraightLineRouter.fallbackName("天安门"))
    }
}
