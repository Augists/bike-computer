package com.augists.bikecomputer.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxParserTest {

    private val sampleTrk = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="test" xmlns="http://www.topografix.com/GPX/1/1">
          <metadata><name>元数据名字</name></metadata>
          <trk>
            <name>周末山路</name>
            <trkseg>
              <trkpt lat="39.9000" lon="116.4000"><ele>50.0</ele></trkpt>
              <trkpt lat="39.9005" lon="116.4000"><ele>60.0</ele></trkpt>
              <trkpt lat="39.9010" lon="116.4000"><ele>70.0</ele></trkpt>
            </trkseg>
          </trk>
        </gpx>
    """.trimIndent()

    @Test
    fun `解析轨迹点与名称`() {
        val route = GpxParser.parse(sampleTrk)
        assertNotNull(route)
        route!!
        assertEquals("周末山路", route.name)
        assertEquals(3, route.points.size)
        assertEquals(39.9, route.points[0].lat, 1e-6)
        assertEquals(50.0, route.points[0].elevationM, 1e-6)
        assertTrue("总距离应该大于 100 米", route.totalDistanceM > 100)
    }

    @Test
    fun `没有 trk 时回退到 rte`() {
        val xml = """
            <gpx version="1.1">
              <rte>
                <name>路线模式</name>
                <rtept lat="39.9000" lon="116.4000"/>
                <rtept lat="39.9010" lon="116.4000"/>
              </rte>
            </gpx>
        """.trimIndent()
        val route = GpxParser.parse(xml)
        assertNotNull(route)
        assertEquals("路线模式", route!!.name)
        assertEquals(2, route.points.size)
    }

    @Test
    fun `缺少海拔时用 NaN`() {
        val xml = """
            <gpx><trk><name>A</name><trkseg>
              <trkpt lat="39.9" lon="116.4"/>
              <trkpt lat="39.901" lon="116.4"/>
            </trkseg></trk></gpx>
        """.trimIndent()
        val route = GpxParser.parse(xml)!!
        assertTrue(route.points[0].elevationM.isNaN())
    }

    @Test
    fun `点太少时返回 null`() {
        val xml = """<gpx><trk><trkseg><trkpt lat="39.9" lon="116.4"/></trkseg></trk></gpx>"""
        assertNull(GpxParser.parse(xml))
    }

    @Test
    fun `非法坐标被丢弃`() {
        val xml = """
            <gpx><trk><trkseg>
              <trkpt lat="999" lon="116.4"/>
              <trkpt lat="39.9" lon="116.4"/>
              <trkpt lat="39.901" lon="116.4"/>
            </trkseg></trk></gpx>
        """.trimIndent()
        val route = GpxParser.parse(xml)!!
        assertEquals(2, route.points.size)
    }

    @Test
    fun `损坏的 XML 不抛异常`() {
        assertNull(runCatching { GpxParser.parse("<gpx><trk>") }.getOrNull())
    }
}
