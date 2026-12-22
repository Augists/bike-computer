package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.CoordTransform
import com.augists.bikecomputer.core.route.Route
import com.augists.bikecomputer.core.route.RoutePoint
import org.json.JSONObject

/**
 * 高德 Web 服务 API 的响应解析。
 *
 * 单独拆出来是为了能拿固定的 JSON 做单元测试——
 * 不联网也能验证字段名、坐标系转换和异常分支。
 */
object AmapParser {

    /**
     * 解析 POI 搜索（/v5/place/text）。
     * 返回的坐标已从 GCJ-02 转成 WGS-84。
     */
    fun parsePlaces(json: String): List<Place> {
        val root = JSONObject(json)
        requireOk(root, "POI 搜索")
        val pois = root.optJSONArray("pois") ?: return emptyList()
        val result = ArrayList<Place>(pois.length())
        for (i in 0 until pois.length()) {
            val poi = pois.optJSONObject(i) ?: continue
            val location = poi.optString("location")
            val (gcjLon, gcjLat) = parseLocation(location) ?: continue
            val (lat, lon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
            result += Place(
                id = poi.optString("id").ifBlank { "poi-$location-${poi.optString("name")}" },
                name = poi.optString("name"),
                address = poi.optString("address"),
                lat = lat,
                lon = lon,
                distanceM = poi.optString("distance").toIntOrNull() ?: -1,
            )
        }
        return result.distinctBy { it.id }
    }

    /**
     * 解析骑行路径规划。
     *
     * 注意高德有两套响应结构：
     *  - v5：route.paths[0].steps（现在用的就是这套）
     *  - v3：route.steps
     * 两种都兼容，免得哪天接口回退。
     *
     * steps[].polyline 是 "lon,lat;lon,lat;..."，把各段拼起来就是整条路线。
     */
    fun parseBikeRoute(json: String, routeName: String): Route {
        val root = JSONObject(json)
        requireOk(root, "骑行路径规划")
        val routeObj = root.optJSONObject("route")
            ?: throw NavException.NotFound("没有返回路线")

        val steps = extractSteps(routeObj)
            ?: throw NavException.NotFound("路线没有分段")

        val points = ArrayList<RoutePoint>(256)
        for (i in 0 until steps.length()) {
            val step = steps.optJSONObject(i) ?: continue
            val polyline = step.optString("polyline")
            if (polyline.isNullOrEmpty()) continue
            for (pair in polyline.split(';')) {
                val parsed = parseLocation(pair) ?: continue
                val (gcjLon, gcjLat) = parsed
                val (lat, lon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
                val last = points.lastOrNull()
                if (last != null && last.lat == lat && last.lon == lon) continue
                points += RoutePoint(lat = lat, lon = lon)
            }
        }
        if (points.size < 2) throw NavException.NotFound("规划出的路线太短")

        return Route(
            id = "amap-${System.currentTimeMillis()}",
            name = routeName,
            points = points,
        )
    }

    /** v5 的 steps 藏在 route.paths[0] 里，v3 直接在 route.steps。 */
    private fun extractSteps(routeObj: JSONObject): org.json.JSONArray? {
        val paths = routeObj.optJSONArray("paths")
        if (paths != null && paths.length() > 0) {
            val steps = paths.optJSONObject(0)?.optJSONArray("steps")
            if (steps != null && steps.length() > 0) return steps
        }
        val direct = routeObj.optJSONArray("steps")
        if (direct != null && direct.length() > 0) return direct
        return null
    }

    /** 解析 "lon,lat" 形式的坐标串。 */
    private fun parseLocation(raw: String): Pair<Double, Double>? {
        if (raw.isBlank()) return null
        val parts = raw.split(',')
        if (parts.size < 2) return null
        val lon = parts[0].trim().toDoubleOrNull() ?: return null
        val lat = parts[1].trim().toDoubleOrNull() ?: return null
        return lon to lat
    }

    private fun requireOk(root: JSONObject, what: String) {
        val status = root.optString("status")
        if (status != "1") {
            val info = root.optString("info")
            val code = root.optString("infocode")
            throw NavException.Api("$what 失败：$info（$code）")
        }
    }
}
