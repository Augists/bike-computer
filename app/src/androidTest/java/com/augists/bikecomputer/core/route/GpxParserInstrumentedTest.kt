package com.augists.bikecomputer.core.route

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * GPX 解析在真实 Android 运行时上的验证。
 *
 * JVM 单测用的是 JVM 自带的 XML 解析器（Xerces），
 * Android 用的是另一套实现（基于 Expat），行为可能不同——
 * 这个测试就是用来发现这种差异的。
 */
@RunWith(AndroidJUnit4::class)
class GpxParserInstrumentedTest {

    private val sample = """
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
    fun parsesTrackPoints() {
        val route = GpxParser.parse(sample)
        assertNotNull("解析返回了 null", route)
        assertEquals(3, route!!.points.size)
        assertEquals("周末山路", route.name)
        assertEquals(39.9, route.points[0].lat, 1e-6)
    }

    @Test
    fun parsesUtf8BytesWithBom() {
        // 很多编辑器/工具导出的 GPX 带 BOM，必须有同样的结果
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            sample.toByteArray(Charsets.UTF_8)
        val route = GpxParser.parseBytes(bytes)
        assertNotNull("带 BOM 时解析返回了 null", route)
        assertEquals(3, route!!.points.size)
    }

    @Test
    fun parsesRouteElement() {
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
        assertEquals(2, route!!.points.size)
    }
}
