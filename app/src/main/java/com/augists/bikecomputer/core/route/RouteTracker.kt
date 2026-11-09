package com.augists.bikecomputer.core.route

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 把当前位置投影到路线上，算出：沿路线走了多远、偏航多少、还剩多远、还剩多少爬升。
 *
 * 只做纯计算：把经纬度按局部等距投影换成米，再做逐段最近点投影。
 * 城市/省道级别的路线（< 200 km）用局部平面近似误差可以忽略。
 */
class RouteTracker(private val route: Route) {

    private val pointCount = route.points.size
    private val originLat = route.points.firstOrNull()?.lat ?: 0.0
    private val originLon = route.points.firstOrNull()?.lon ?: 0.0
    private val lonScale = 111_320.0 * cos(Math.toRadians(originLat))
    private val latScale = 110_540.0

    private val xs = DoubleArray(pointCount) { i ->
        (route.points[i].lon - originLon) * lonScale
    }
    private val ys = DoubleArray(pointCount) { i ->
        (route.points[i].lat - originLat) * latScale
    }
    private val cumulative = route.cumulativeDistances

    /** 出发前一次性算好所有转向点，骑行中只做查找。 */
    private val maneuvers = ManeuverDetector.detect(route)

    /** 最近一次投影落在第几段，用于给 UI 指示方向。 */
    var lastSegmentIndex: Int = 0
        private set

    fun onFix(lat: Double, lon: Double): RouteProgress? {
        if (pointCount < 2) return null

        val px = (lon - originLon) * lonScale
        val py = (lat - originLat) * latScale

        var bestDist2 = Double.MAX_VALUE
        var bestSegment = 0
        var bestT = 0.0

        for (i in 0 until pointCount - 1) {
            val ax = xs[i]
            val ay = ys[i]
            val bx = xs[i + 1]
            val by = ys[i + 1]
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy

            val t = if (len2 <= 1e-9) 0.0
            else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)

            val projX = ax + t * dx
            val projY = ay + t * dy
            val ddx = px - projX
            val ddy = py - projY
            val dist2 = ddx * ddx + ddy * ddy

            if (dist2 < bestDist2) {
                bestDist2 = dist2
                bestSegment = i
                bestT = t
            }
        }

        lastSegmentIndex = bestSegment
        val segmentLength = cumulative[bestSegment + 1] - cumulative[bestSegment]
        val distanceAlong = (cumulative[bestSegment] + bestT * segmentLength)
            .coerceIn(0.0, route.totalDistanceM)

        val next = maneuvers.firstOrNull { it.distanceFromStartM > distanceAlong + 3.0 }

        return RouteProgress(
            distanceAlongM = distanceAlong,
            remainingM = (route.totalDistanceM - distanceAlong).coerceAtLeast(0.0),
            remainingAscentM = remainingAscent(bestSegment, bestT),
            offRouteM = sqrt(bestDist2),
            fraction = if (route.totalDistanceM > 0) {
                (distanceAlong / route.totalDistanceM).coerceIn(0.0, 1.0)
            } else 0.0,
            nextManeuver = next,
            distanceToNextM = next?.let { (it.distanceFromStartM - distanceAlong).coerceAtLeast(0.0) }
                ?: 0.0,
        )
    }

    /**
     * 从"当前所在位置"往后的爬升。
     *
     * 起点取投影点的插值海拔，而不是整段起点——否则快到终点时
     * 会把已经骑过的那一段又算进剩余爬升里。
     */
    private fun remainingAscent(segmentIndex: Int, t: Double): Double {
        val segStart = route.points[segmentIndex]
        val segEnd = route.points[segmentIndex + 1]
        var lastCounted = when {
            segStart.elevationM.isFinite() && segEnd.elevationM.isFinite() ->
                segStart.elevationM + (segEnd.elevationM - segStart.elevationM) * t
            segEnd.elevationM.isFinite() -> segEnd.elevationM
            else -> segStart.elevationM
        }
        if (!lastCounted.isFinite()) {
            lastCounted = route.points
                .subList(segmentIndex, pointCount)
                .firstOrNull { it.elevationM.isFinite() }?.elevationM ?: return 0.0
        }

        var ascent = 0.0
        for (i in segmentIndex + 1 until pointCount) {
            val ele = route.points[i].elevationM
            if (!ele.isFinite()) continue
            val delta = ele - lastCounted
            if (delta >= 3.0) {
                ascent += delta
                lastCounted = ele
            } else if (delta <= -3.0) {
                lastCounted = ele
            }
        }
        return ascent
    }
}
