package com.augists.bikecomputer.core.nav

import com.augists.bikecomputer.core.geo.CoordTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 客户端行为测试：用假的 fetcher 捕获请求 URL，不联网。
 *
 * 重点验证「发出去的坐标是不是 GCJ-02」——这是国内地图最容易错的地方：
 * GPS 给的是 WGS-84，高德要 GCJ-02，发错了路线会整体偏几百米。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AmapRoutingProviderTest {

    private val routeJson = """
        {"status":"1","info":"OK","route":{"steps":[
          {"instruction":"向北","polyline":"116.481028,39.989643;116.481100,39.989700"}
        ]}}
    """.trimIndent()

    private val placesJson = """
        {"status":"1","info":"OK","pois":[
          {"id":"1","name":"天安门","address":"东长安街","location":"116.397477,39.908692","distance":"120"}
        ]}
    """.trimIndent()

    private fun param(url: String, name: String): String {
        val match = Regex("[?&]${Regex.escape(name)}=([^&]+)").find(url)
            ?: error("URL 里没有 $name 参数: $url")
        return match.groupValues[1]
    }

    @Test
    fun `规划路线时把 WGS84 转成 GCJ02 发出去`() {
        var captured = ""
        val provider = AmapRoutingProvider("KEY", fetcher = { url ->
            captured = url
            routeJson
        })

        runBlockingTest {
            provider.planBikeRoute(
                fromLat = 39.908, fromLon = 116.397,
                toLat = 39.920, toLon = 116.410,
                routeName = "测试",
            )
        }

        val origin = param(captured, "origin").split(",")
        val (wgsLat, wgsLon) = CoordTransform.gcj02ToWgs84(
            origin[1].toDouble(),
            origin[0].toDouble(),
        )
        // 转回来的 WGS-84 应该等于传入的起点
        assertEquals(39.908, wgsLat, 1e-4)
        assertEquals(116.397, wgsLon, 1e-4)

        // 而且确实和高德要求的 GCJ-02 不同
        assertTrue(kotlin.math.abs(origin[1].toDouble() - 39.908) > 1e-4)
    }

    @Test
    fun `规划路线时带上 key 和 show_fields`() {
        var captured = ""
        val provider = AmapRoutingProvider("MY_KEY", fetcher = { url ->
            captured = url
            routeJson
        })

        runBlockingTest {
            provider.planBikeRoute(39.9, 116.4, 39.91, 116.41, "x")
        }

        assertEquals("MY_KEY", param(captured, "key"))
        assertEquals("polyline", param(captured, "show_fields"))
        assertTrue(captured.contains("/v5/direction/bicycling"))
    }

    @Test
    fun `搜索地点时带关键词和当前位置`() {
        var captured = ""
        val provider = AmapRoutingProvider("MY_KEY", fetcher = { url ->
            captured = url
            placesJson
        })

        val places = runBlockingTest {
            provider.searchPlaces("天安门", 39.908, 116.397)
        }

        assertEquals(1, places.size)
        assertEquals("天安门", places[0].name)
        assertEquals("天安门", java.net.URLDecoder.decode(param(captured, "keywords"), "UTF-8"))
        assertTrue(captured.contains("/v5/place/text"))
        assertTrue(captured.contains("location="))
    }

    @Test
    fun `没有 key 时直接报错`() {
        val provider = AmapRoutingProvider("", fetcher = { routeJson })
        var thrown = false
        try {
            runBlockingTest { provider.planBikeRoute(39.9, 116.4, 39.91, 116.41, "x") }
        } catch (e: NavException.Api) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun `网络异常被包装成 NavException`() {
        val provider = AmapRoutingProvider("KEY", fetcher = {
            throw NavException.Network("断网了")
        })
        var thrown = false
        try {
            runBlockingTest { provider.searchPlaces("x") }
        } catch (e: NavException.Network) {
            thrown = true
        }
        assertTrue(thrown)
    }

    private fun <T> runBlockingTest(block: suspend () -> T): T =
        kotlinx.coroutines.runBlocking { block() }
}
