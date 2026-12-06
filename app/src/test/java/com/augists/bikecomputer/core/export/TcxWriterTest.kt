package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class TcxWriterTest {

    private val baseRide = RideEntity(
        id = "r1",
        name = "A & B <Ride>",
        startedAtMs = 1_700_000_000_000L,
        endedAtMs = 1_700_001_200_000L,
        distanceM = 10_000.0,
        movingMs = 1_200_000L,
        elapsedMs = 1_200_000L,
        ascentM = 120.0,
        descentM = 115.0,
        avgSpeedMps = 8.33,
        avgMovingSpeedMps = 8.33,
        maxSpeedMps = 12.5,
        caloriesKcal = 350.0,
        finished = true,
    )

    private fun point(seq: Int, elapsedMs: Long, lat: Double, lon: Double, hr: Int = 0, cad: Int = 0) =
        TrackPointEntity(
            rideId = "r1",
            seq = seq,
            wallMs = baseRide.startedAtMs + elapsedMs,
            elapsedMs = elapsedMs,
            lat = lat,
            lon = lon,
            altitudeM = 50.0 + seq,
            speedMps = 8.0,
            bearingDeg = 90f,
            accuracyM = 4f,
            hrBpm = hr,
            cadenceRpm = cad,
        )

    @Test
    fun `无分段时生成单个 Lap 并正确转义 XML 与写入心率踏频`() {
        val points = listOf(
            point(0, 0L, 31.1000, 121.4000, hr = 142, cad = 84),
            point(1, 10_000L, 31.1005, 121.4005, hr = 158, cad = 88),
        )
        val xml = TcxWriter.build(baseRide, points, emptyList(), baseRide.name)

        assertTrue(xml.contains("<Activity Sport=\"Biking\">"))
        assertTrue(xml.contains("<Notes>A &amp; B &lt;Ride&gt;</Notes>"))
        assertEquals(1, Regex("<Lap ").findAll(xml).count())
        assertTrue(xml.contains("<AverageHeartRateBpm><Value>150</Value></AverageHeartRateBpm>"))
        assertTrue(xml.contains("<MaximumHeartRateBpm><Value>158</Value></MaximumHeartRateBpm>"))
        assertTrue(xml.contains("<HeartRateBpm><Value>142</Value></HeartRateBpm>"))
        assertTrue(xml.contains("<Cadence>88</Cadence>"))
        assertTrue(xml.contains("<ns3:Speed>8.000</ns3:Speed>"))
        assertTrue(xml.indexOf("</Lap>") < xml.indexOf("<Notes>"))
    }

    @Test
    fun `旧版开机时间按骑行起点对齐后仍能正确分圈`() {
        val laps = listOf(
            LapEntity("r1", 1, 5_000.0, 600_000L, 8.3, 11.0),
            LapEntity("r1", 2, 5_000.0, 600_000L, 8.3, 12.5),
        )
        val points = listOf(
            point(0, 100_000L, 31.10, 121.40),
            point(1, 700_000L, 31.11, 121.41),
        ).map { it.copy(elapsedMs = 36_000_000L + it.elapsedMs) }
        val lapElements = parse(TcxWriter.build(baseRide, points, laps, "旧记录")).getElementsByTagName("Lap")

        assertEquals(1, (lapElements.item(0) as Element).getElementsByTagName("Trackpoint").length)
        assertEquals(1, (lapElements.item(1) as Element).getElementsByTagName("Trackpoint").length)
    }

    @Test
    fun `同一圈中的续骑断点分成两个 Track`() {
        val points = listOf(
            point(0, 2_000L, 31.10, 121.40),
            point(1, 3_000L, 31.11, 121.41).copy(startsSegment = true, wallMs = baseRide.startedAtMs + 30_000L),
        )
        val document = parse(TcxWriter.build(baseRide, points, emptyList(), "续骑"))

        assertEquals(1, document.getElementsByTagName("Lap").length)
        assertEquals(2, document.getElementsByTagName("Track").length)
    }

    private fun parse(tcx: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(ByteArrayInputStream(tcx.toByteArray()))

    @Test
    fun `多分段时按圈切分轨迹点并保留全部 Lap 节点`() {
        val laps = listOf(
            LapEntity("r1", 1, 5_000.0, 600_000L, 8.3, 11.0),
            LapEntity("r1", 2, 5_000.0, 600_000L, 8.3, 12.5),
        )
        val points = listOf(
            point(0, 100_000L, 31.1000, 121.4000),
            point(1, 500_000L, 31.1020, 121.4020),
            point(2, 700_000L, 31.1040, 121.4040),
            point(3, 1_100_000L, 31.1060, 121.4060),
        )
        val xml = TcxWriter.build(baseRide, points, laps, "两圈测试")

        assertEquals(2, Regex("<Lap ").findAll(xml).count())
        assertEquals(4, Regex("<Trackpoint>").findAll(xml).count())
        assertTrue(xml.contains("<DistanceMeters>5000.00</DistanceMeters>"))
    }

    @Test
    fun `无轨迹点时仍输出合法 TCX 文档`() {
        val xml = TcxWriter.build(baseRide, emptyList(), emptyList(), "室内无GPS")
        assertTrue(xml.contains("</TrainingCenterDatabase>"))
        assertEquals(1, Regex("<Lap ").findAll(xml).count())
        assertEquals(0, Regex("<Track>").findAll(xml).count())
    }
}
