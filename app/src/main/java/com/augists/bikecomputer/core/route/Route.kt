package com.augists.bikecomputer.core.route

/** 路线上的一个点。海拔缺失时用 NaN 表示。 */
data class RoutePoint(
    val lat: Double,
    val lon: Double,
    val elevationM: Double = Double.NaN,
)

/**
 * 一条已导入的路线。
 *
 * 只保存原始点，累计距离等信息按需算一次并缓存，
 * 这样解析 GPX 时不需要额外字段，也方便序列化。
 */
class Route(
    val id: String,
    val name: String,
    val points: List<RoutePoint>,
) {
    /** 每个点到起点的累计距离（米），长度与 [points] 相同。 */
    val cumulativeDistances: DoubleArray by lazy {
        val result = DoubleArray(points.size)
        var acc = 0.0
        for (i in 1 until points.size) {
            acc += com.augists.bikecomputer.core.geo.Geo.distanceMeters(
                points[i - 1].lat, points[i - 1].lon,
                points[i].lat, points[i].lon,
            )
            result[i] = acc
        }
        result
    }

    val totalDistanceM: Double
        get() = if (points.isEmpty()) 0.0 else cumulativeDistances.last()

    /** 累计爬升：只统计超过 3 米的高差，避免海拔噪声。 */
    val totalAscentM: Double by lazy {
        var ascent = 0.0
        var lastCounted = Double.NaN
        for (p in points) {
            if (!p.elevationM.isFinite()) continue
            if (lastCounted.isNaN()) {
                lastCounted = p.elevationM
                continue
            }
            val delta = p.elevationM - lastCounted
            if (delta >= 3.0) {
                ascent += delta
                lastCounted = p.elevationM
            } else if (delta <= -3.0) {
                lastCounted = p.elevationM
            }
        }
        ascent
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is Route && other.id == id)

    override fun hashCode(): Int = id.hashCode()
}

/** 骑行过程中相对路线的位置。 */
data class RouteProgress(
    /** 沿路线已走过的距离 */
    val distanceAlongM: Double,
    /** 距离终点还有多远 */
    val remainingM: Double,
    /** 剩余爬升 */
    val remainingAscentM: Double,
    /** 偏离路线的垂直距离 */
    val offRouteM: Double,
    /** 完成比例 0..1 */
    val fraction: Double,
    /** 前方最近的转向点，没有则为 null */
    val nextManeuver: Maneuver? = null,
    /** 距离下一个转向点还有多远 */
    val distanceToNextM: Double = 0.0,
) {
    val onRoute: Boolean get() = offRouteM <= 50.0
    val remainingKm: Double get() = remainingM / 1000.0
}
