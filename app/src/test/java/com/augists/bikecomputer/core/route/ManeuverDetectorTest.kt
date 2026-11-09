package com.augists.bikecomputer.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManeuverDetectorTest {

    /** 先向北约 500 米，再向东约 500 米 —— 一个 90 度右转 */
    private fun rightTurnRoute(): Route {
        val points = mutableListOf<RoutePoint>()
        var lat = 39.9
        var lon = 116.4
        repeat(51) {
            points += RoutePoint(lat, lon, 50.0)
            lat += 0.00009
        }
        repeat(50) {
            lon += 0.000117
            points += RoutePoint(lat, lon, 50.0)
        }
        return Route("r", "右转", points)
    }

    /** 先向北再向西 —— 一个左转 */
    private fun leftTurnRoute(): Route {
        val points = mutableListOf<RoutePoint>()
        var lat = 39.9
        var lon = 116.4
        repeat(51) {
            points += RoutePoint(lat, lon, 50.0)
            lat += 0.00009
        }
        repeat(50) {
            lon -= 0.000117
            points += RoutePoint(lat, lon, 50.0)
        }
        return Route("r", "左转", points)
    }

    private fun straightRoute(): Route {
        val points = mutableListOf<RoutePoint>()
        var lat = 39.9
        repeat(100) {
            points += RoutePoint(lat, 116.4, 50.0)
            lat += 0.00009
        }
        return Route("r", "直路", points)
    }

    @Test
    fun `直角右转被识别`() {
        val maneuvers = ManeuverDetector.detect(rightTurnRoute())
        assertEquals(1, maneuvers.size)
        assertEquals(TurnDirection.RIGHT, maneuvers.first().direction)
        assertEquals(500.0, maneuvers.first().distanceFromStartM, 40.0)
    }

    @Test
    fun `直角左转被识别`() {
        val maneuvers = ManeuverDetector.detect(leftTurnRoute())
        assertEquals(1, maneuvers.size)
        assertEquals(TurnDirection.LEFT, maneuvers.first().direction)
    }

    @Test
    fun `直路没有转向点`() {
        assertTrue(ManeuverDetector.detect(straightRoute()).isEmpty())
    }

    @Test
    fun `同一路口的多段检测被合并`() {
        val maneuvers = ManeuverDetector.detect(rightTurnRoute())
        // 密集点会让拐角附近多个点同时命中，必须合并成一次
        assertTrue("maneuvers=${maneuvers.size}", maneuvers.size <= 2)
    }

    @Test
    fun `转向角度约为九十度`() {
        val maneuver = ManeuverDetector.detect(rightTurnRoute()).first()
        assertEquals(90.0, maneuver.turnAngleDeg, 20.0)
    }
}
