package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.CoordTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 高德响应解析测试：用固定 JSON 样本，不联网。
 * org.json 是 Android 自带实现，JVM 单测里只有桩，所以跑在 Robolectric 下。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AmapParserTest {

    private val placeJson = """
        {
          "status": "1",
          "info": "OK",
          "infocode": "10000",
          "count": "2",
          "pois": [
            {
              "id": "B000A8UIN8",
              "name": "天安门",
              "address": "东城区东长安街",
              "location": "116.397477,39.908692",
              "distance": "120"
            },
            {
              "id": "B000A8UIN9",
              "name": "国家博物馆",
              "address": "东城区东长安街16号",
              "location": "116.401000,39.905000",
              "distance": "450"
            }
          ]
        }
    """.trimIndent()

    private val routeJson = """
        {
          "status": "1",
          "info": "OK",
          "infocode": "10000",
          "route": {
            "origin": "116.481028,39.989643",
            "destination": "116.481500,39.989700",
            "paths": [
              {
                "distance": "300",
                "duration": "90",
                "steps": [
                  {
                    "instruction": "向北骑行100米",
                    "road_name": "长安街",
                    "step_distance": 100,
                    "polyline": "116.481028,39.989643;116.481100,39.989700"
                  },
                  {
                    "instruction": "向东骑行200米",
                    "road_name": "某路",
                    "step_distance": 200,
                    "polyline": "116.481100,39.989700;116.481500,39.989700"
                  }
                ]
              }
            ]
          }
        }
    """.trimIndent()

    /** v3 老结构：steps 直接在 route 下面 */
    private val legacyRouteJson = """
        {
          "status": "1",
          "info": "OK",
          "route": {
            "steps": [
              {"instruction": "向北", "polyline": "116.481028,39.989643;116.481100,39.989700"}
            ]
          }
        }
    """.trimIndent()

    @Test
    fun `搜索结果缺少或重复地点编号时列表键仍唯一`() {
        val results = AmapParser.parsePlaces("""{"status":"1","pois":[
            {"name":"A","location":"120,31"},{"name":"A","location":"121,31"},
            {"id":"dup","name":"B","location":"120,31"},{"id":"dup","name":"B","location":"120,31"}
        ]}""")
        assertEquals(3, results.size)
        assertTrue(results.all { it.id.isNotBlank() })
        assertEquals(3, results.map { it.id }.distinct().size)
    }

    @Test
    fun `POI 搜索解析出名称地址和距离`() {
        val places = AmapParser.parsePlaces(placeJson)
        assertEquals(2, places.size)
        assertEquals("天安门", places[0].name)
        assertEquals("东城区东长安街", places[0].address)
        assertEquals(120, places[0].distanceM)
    }

    @Test
    fun `POI 坐标已从 GCJ-02 转成 WGS-84`() {
        val places = AmapParser.parsePlaces(placeJson)
        val first = places[0]
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(first.lat, first.lon)
        assertEquals(39.908692, gcjLat, 1e-5)
        assertEquals(116.397477, gcjLon, 1e-5)
        assertTrue(kotlin.math.abs(first.lat - 39.908692) > 1e-4)
    }

    @Test
    fun `POI 搜索失败时抛出异常`() {
        val errorJson = """{"status":"0","info":"INVALID_USER_KEY","infocode":"10001"}"""
        var thrown = false
        try {
            AmapParser.parsePlaces(errorJson)
        } catch (e: NavException.Api) {
            thrown = true
            assertTrue(e.message!!.contains("INVALID_USER_KEY"))
        }
        assertTrue(thrown)
    }

    @Test
    fun `骑行路线把各段拼成完整路线`() {
        val route = AmapParser.parseBikeRoute(routeJson, "回家")
        assertEquals("回家", route.name)
        assertEquals(3, route.points.size)
        // 这段样本路线实际只有 40 多米
        assertTrue("总长=${route.totalDistanceM}", route.totalDistanceM > 30)
    }

    @Test
    fun `路线坐标已转成 WGS-84`() {
        val route = AmapParser.parseBikeRoute(routeJson, "回家")
        val first = route.points.first()
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(first.lat, first.lon)
        assertEquals(39.989643, gcjLat, 1e-5)
        assertEquals(116.481028, gcjLon, 1e-5)
    }

    @Test
    fun `路线为空时抛异常`() {
        val emptyJson = """{"status":"1","info":"OK","route":{"steps":[]}}"""
        var thrown = false
        try {
            AmapParser.parseBikeRoute(emptyJson, "x")
        } catch (e: NavException.NotFound) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun `缺少 route 字段时抛异常`() {
        val noRoute = """{"status":"1","info":"OK"}"""
        var thrown = false
        try {
            AmapParser.parseBikeRoute(noRoute, "x")
        } catch (e: NavException.NotFound) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun `兼容 v3 的 route_steps 结构`() {
        val route = AmapParser.parseBikeRoute(legacyRouteJson, "旧结构")
        assertEquals(2, route.points.size)
        assertEquals("旧结构", route.name)
    }
}
