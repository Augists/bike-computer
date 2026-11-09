package com.augists.bikecomputer.core.route

import com.augists.bikecomputer.core.geo.Geo
import kotlin.math.abs

enum class TurnDirection { LEFT, RIGHT }

/** 路线上的一个转向点。 */
data class Maneuver(
    /** 距路线起点的距离 */
    val distanceFromStartM: Double,
    val direction: TurnDirection,
    /** 转向角度（绝对值） */
    val turnAngleDeg: Double,
)

/**
 * 从路线几何推导转向点。
 *
 * 没有路由服务（不像 OSRM 会返回 maneuver），只能自己算：
 * 在路线上滑动一个窗口，比较"进弯前的航向"和"出弯后的航向"，
 * 夹角超过阈值就认为是一次转弯。连续多个点命中会合并成一次。
 */
object ManeuverDetector {

    /** 比较航向用的前后窗口，单位米 */
    private const val WINDOW_M = 35.0

    /** 小于这个角度不算转弯（路口小扰动） */
    private const val MIN_TURN_DEG = 25.0

    /** 相隔这么近的两次命中视为同一个路口 */
    private const val MERGE_M = 45.0

    fun detect(route: Route): List<Maneuver> {
        val points = route.points
        if (points.size < 3) return emptyList()
        val cumulative = route.cumulativeDistances
        val total = route.totalDistanceM
        if (total < WINDOW_M * 3) return emptyList()

        val raw = mutableListOf<Maneuver>()
        for (i in 1 until points.size - 1) {
            val along = cumulative[i]
            if (along < WINDOW_M || along > total - WINDOW_M) continue

            val before = interpolate(route, along - WINDOW_M) ?: continue
            val after = interpolate(route, along + WINDOW_M) ?: continue
            val here = points[i]

            val headingIn = Geo.bearingDegrees(before.first, before.second, here.lat, here.lon)
            val headingOut = Geo.bearingDegrees(here.lat, here.lon, after.first, after.second)
            val delta = normalizeDelta(headingOut - headingIn)

            if (abs(delta) >= MIN_TURN_DEG) {
                raw += Maneuver(
                    distanceFromStartM = along,
                    direction = if (delta > 0) TurnDirection.RIGHT else TurnDirection.LEFT,
                    turnAngleDeg = abs(delta),
                )
            }
        }
        return merge(raw)
    }

    /** 把 -180..180 之外的角度折回区间内。 */
    private fun normalizeDelta(degrees: Double): Double {
        var d = degrees % 360.0
        if (d > 180.0) d -= 360.0
        if (d < -180.0) d += 360.0
        return d
    }

    private fun merge(raw: List<Maneuver>): List<Maneuver> {
        if (raw.size <= 1) return raw
        val merged = mutableListOf<Maneuver>()
        var current = raw.first()
        for (i in 1 until raw.size) {
            val next = raw[i]
            val gap = next.distanceFromStartM - current.distanceFromStartM
            if (gap <= MERGE_M) {
                // 同一路口：保留角度更大的那次判断
                current = if (next.turnAngleDeg > current.turnAngleDeg) next else current
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    /** 在路线上按累计距离插值出一个坐标。 */
    private fun interpolate(route: Route, targetM: Double): Pair<Double, Double>? {
        if (targetM <= 0) {
            val p = route.points.first()
            return p.lat to p.lon
        }
        if (targetM >= route.totalDistanceM) {
            val p = route.points.last()
            return p.lat to p.lon
        }
        val cumulative = route.cumulativeDistances
        var low = 0
        var high = cumulative.size - 1
        while (low < high - 1) {
            val mid = (low + high) / 2
            if (cumulative[mid] <= targetM) low = mid else high = mid
        }
        val segStart = cumulative[low]
        val segEnd = cumulative[high]
        val span = segEnd - segStart
        val t = if (span <= 1e-6) 0.0 else (targetM - segStart) / span
        val a = route.points[low]
        val b = route.points[high]
        return (a.lat + (b.lat - a.lat) * t) to (a.lon + (b.lon - a.lon) * t)
    }
}
