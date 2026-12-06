package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class GpxWriterTest {

    private val ride = RideEntity(
        id = "ride-1",
        startedAtMs = 1_700_000_000_000L,
        endedAtMs = 1_700_000_600_000L,
        distanceM = 1000.0,
        elapsedMs = 600_000L,
        movingMs = 550_000L,
        ascentM = 40.0,
        name = "测试骑行",
        finished = true,
    )

    private val points = listOf(
        TrackPointEntity("ride-1", 0, 1_700_000_000_000L, 0L, 39.9000, 116.4000, 50.0, 5.0, 0f, 5f),
        TrackPointEntity("ride-1", 1, 1_700_000_001_000L, 1000L, 39.9001, 116.4000, 51.0, 5.5, 0f, 5f),
        TrackPointEntity("ride-1", 2, 1_700_000_002_000L, 2000L, 39.9002, 116.4000, 52.0, 6.0, 0f, 5f),
    )

    @Test
    fun `生成结构正确且可被 XML 解析器解析`() {
        val gpx = GpxWriter.build(ride, points, "测试骑行")

        assertTrue(gpx.startsWith("<?xml"))
        assertTrue(gpx.contains("<gpx version=\"1.1\""))
        assertTrue(gpx.contains("<trkpt lat=\"39.9000000\" lon=\"116.4000000\">"))
        assertTrue(gpx.contains("<ele>50.00</ele>"))
        assertTrue(gpx.contains("<name>测试骑行</name>"))
        assertTrue(gpx.contains("</gpx>"))

        // 必须能被标准 XML 解析器解析，否则 Strava 之类会拒收
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(gpx.toByteArray(Charsets.UTF_8)))
        val trackPoints = doc.getElementsByTagName("trkpt")
        assertEquals(points.size, trackPoints.length)
    }

    @Test
    fun `名称中的特殊字符被转义`() {
        val gpx = GpxWriter.build(ride, points, "A & B <C>")
        assertTrue(gpx.contains("A &amp; B &lt;C&gt;"))
    }

    @Test
    fun `中断后续骑的点写入新的轨迹段`() {
        val resumed = points.toMutableList()
        resumed[2] = resumed[2].copy(startsSegment = true)
        val gpx = GpxWriter.build(ride, resumed, "继续骑行")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(gpx.toByteArray(Charsets.UTF_8)))

        val segments = doc.getElementsByTagName("trkseg")
        assertEquals(2, segments.length)
        assertEquals(2, (segments.item(0) as org.w3c.dom.Element).getElementsByTagName("trkpt").length)
        assertEquals(1, (segments.item(1) as org.w3c.dom.Element).getElementsByTagName("trkpt").length)
    }

    @Test
    fun `没有轨迹点时仍然是合法 GPX`() {
        val gpx = GpxWriter.build(ride, emptyList(), "空")
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(gpx.toByteArray(Charsets.UTF_8)))
        assertEquals(0, doc.getElementsByTagName("trkpt").length)
    }

    @Test
    fun `心率踏频写进 Garmin 扩展且可被解析`() {
        val withSensors = listOf(
            TrackPointEntity(
                "ride-1", 0, 1_700_000_000_000L, 0L, 39.9000, 116.4000,
                50.0, 5.0, 0f, 5f, hrBpm = 128, cadenceRpm = 84,
            ),
            TrackPointEntity(
                "ride-1", 1, 1_700_000_001_000L, 1000L, 39.9001, 116.4000,
                51.0, 5.5, 0f, 5f, hrBpm = 131, cadenceRpm = 86,
            ),
        )
        val gpx = GpxWriter.build(ride, withSensors, "带心率")

        assertTrue("心率扩展存在", gpx.contains("<gpxtpx:hr>128</gpxtpx:hr>"))
        assertTrue("踏频扩展存在", gpx.contains("<gpxtpx:cad>84</gpxtpx:cad>"))

        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(gpx.toByteArray(Charsets.UTF_8)))
        assertEquals(2, doc.getElementsByTagNameNS(GPXTpx_NS, "hr").length)
        assertEquals(2, doc.getElementsByTagNameNS(GPXTpx_NS, "cad").length)
    }

    @Test
    fun `没有传感器数据时不写空的扩展块`() {
        val gpx = GpxWriter.build(ride, points, "无传感器")
        assertFalse("不应该出现空的心率扩展", gpx.contains("<gpxtpx:hr>"))
        assertFalse(gpx.contains("gpxtpx:TrackPointExtension"))
    }

    private companion object {
        const val GPXTpx_NS = "http://www.garmin.com/xmlschemas/TrackPointExtension/v1"
    }
}
