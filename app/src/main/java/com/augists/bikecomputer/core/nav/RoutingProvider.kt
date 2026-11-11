package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.route.Route

/** 搜索出来的地点。坐标已经转成 WGS-84，可以直接和 GPS 对齐。 */
data class Place(
    val id: String,
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
    val distanceM: Int,
)

sealed class NavException(message: String) : Exception(message) {
    class Network(message: String) : NavException(message)
    class Api(message: String) : NavException(message)
    class NotFound(message: String) : NavException(message)
}

/**
 * 路径规划服务。
 *
 * 抽象成接口是因为国内可选的实现不止一家（高德 / 腾讯 / 自建 OSRM），
 * 而且现在的实现依赖网络，将来要支持离线规划时可以直接换一个实现。
 */
interface RoutingProvider {

    suspend fun searchPlaces(
        keywords: String,
        nearLat: Double? = null,
        nearLon: Double? = null,
    ): List<Place>

    /**
     * 规划自行车路线。
     *
     * 入参是 WGS-84（来自 GPS），返回值也是 WGS-84，
     * 中间的 GCJ-02 转换在实现内部消化掉。
     */
    suspend fun planBikeRoute(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        routeName: String,
    ): Route
}
