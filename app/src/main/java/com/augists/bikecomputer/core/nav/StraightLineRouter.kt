package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.Geo
import com.augists.bikecomputer.core.route.Route
import com.augists.bikecomputer.core.route.RoutePoint
import java.util.UUID

/**
 * 离线兜底路由：没有网络时按"直线方向"生成一条路线。
 *
 * 诚实说明它的局限：它不是沿道路的路线，只是方向指引（还剩多远、往哪边走）。
 * 但比"规划失败、导航页直接报错"有用得多——至少在没信号的地方还能继续骑、
 * 能看到剩余距离。
 *
 * 真正沿道路的离线路由需要路网数据（BRouter 的 .rd5 分片动辄上百 MB），
 * 不适合塞进安装包，所以这里先做兜底，等用户装了离线数据再加。
 */
object StraightLineRouter {

    /** 直线上每多远插一个点：点太密没意义，太疏会让"偏航检测"迟钝 */
    private const val POINT_SPACING_M = 50.0

    /**
     * 从起点到终点生成一条近似直线的路线。
     *
     * @param name 目的地名称，用于路线名与导航提示
     */
    fun plan(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        name: String,
    ): Route {
        val total = Geo.distanceMeters(fromLat, fromLon, toLat, toLon)
        val count = (total / POINT_SPACING_M).toInt().coerceIn(2, 400)
        val points = ArrayList<RoutePoint>(count + 1)
        for (i in 0..count) {
            val t = i.toDouble() / count
            points += RoutePoint(
                lat = fromLat + (toLat - fromLat) * t,
                lon = fromLon + (toLon - fromLon) * t,
            )
        }
        return Route(
            id = UUID.randomUUID().toString(),
            name = name,
            points = points,
        )
    }

    /** 路线名加个标记，导航页/路线列表里能一眼看出这是直线兜底 */
    fun fallbackName(name: String): String = "$name（直线导航）"
}
