package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.CoordTransform
import com.augists.bikecomputer.core.route.Route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * 高德 Web 服务 API 实现。
 *
 * 只用它的两个纯数据接口：
 *  - /v5/place/text（POI 搜索）
 *  - /v5/direction/bicycling（骑行路径规划，含 Web 服务免费额度）
 *
 * 不引高德 SDK：渲染用天地图 + MapLibre，导航提示是我们自己算的，
 * 高德在这里只是一个"云端路径规划器"。
 */
class AmapRoutingProvider(
    private val apiKey: String,
    private val baseUrl: String = "https://restapi.amap.com",
    private val fetcher: (String) -> String = ::httpGet,
) : RoutingProvider {

    override suspend fun searchPlaces(
        keywords: String,
        nearLat: Double?,
        nearLon: Double?,
    ): List<Place> = withContext(Dispatchers.IO) {
        requireKey()
        val url = StringBuilder("$baseUrl/v5/place/text")
            .append("?key=").append(apiKey)
            .append("&keywords=").append(encode(keywords))
            .append("&page_size=20")
        if (nearLat != null && nearLon != null) {
            val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(nearLat, nearLon)
            url.append("&location=").append(formatCoord(gcjLon, gcjLat))
            url.append("&radius=50000")
            url.append("&sortrule=distance")
        }
        AmapParser.parsePlaces(fetcher(url.toString()))
    }

    override suspend fun planBikeRoute(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        routeName: String,
    ): Route = withContext(Dispatchers.IO) {
        requireKey()
        // 高德要的是 GCJ-02 坐标，先把 GPS 的 WGS-84 转过去
        val (fromGcjLat, fromGcjLon) = CoordTransform.wgs84ToGcj02(fromLat, fromLon)
        val (toGcjLat, toGcjLon) = CoordTransform.wgs84ToGcj02(toLat, toLon)

        val url = "$baseUrl/v5/direction/bicycling" +
            "?key=$apiKey" +
            "&origin=${formatCoord(fromGcjLon, fromGcjLat)}" +
            "&destination=${formatCoord(toGcjLon, toGcjLat)}" +
            "&show_fields=polyline"

        AmapParser.parseBikeRoute(fetcher(url), routeName)
    }

    private fun requireKey() {
        if (apiKey.isBlank()) {
            throw NavException.Api("没有配置高德 Web 服务 key")
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** 高德要求经度在前、保留 6 位小数 */
    private fun formatCoord(lon: Double, lat: Double): String =
        String.format(Locale.US, "%.6f,%.6f", lon, lat)
}

/** 默认的 HTTP 拉取实现。 */
private fun httpGet(url: String): String {
    var connection: HttpURLConnection? = null
    try {
        connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            throw NavException.Network("服务器返回 HTTP $code")
        }
        return connection.inputStream.bufferedReader().use { it.readText() }
    } catch (e: NavException) {
        throw e
    } catch (e: Exception) {
        throw NavException.Network("网络请求失败，请检查网络连接")
    } finally {
        connection?.disconnect()
    }
}
