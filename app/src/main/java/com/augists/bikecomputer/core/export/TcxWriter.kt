package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.geo.Geo
import java.time.Instant
import java.util.Locale

/**
 * Garmin Training Center XML (TCX) 序列化。
 *
 * 与 GPX 相比，TCX 原生携带 `<Lap>` 分段结构、卡路里、心率与踏频，
 * Strava / Garmin Connect / intervals.icu 等平台可直接完整导入分段数据。
 * 纯字符串拼接，零第三方依赖，便于单元测试。
 */
object TcxWriter {

    fun build(
        ride: RideEntity,
        points: List<TrackPointEntity>,
        laps: List<LapEntity>,
        name: String,
    ): String {
        val sb = StringBuilder(4096)
        val startIso = iso(ride.startedAtMs)

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<TrainingCenterDatabase\n")
        sb.append("  xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\"\n")
        sb.append("  xmlns:ns3=\"http://www.garmin.com/xmlschemas/ActivityExtension/v2\">\n")
        sb.append("  <Activities>\n")
        sb.append("    <Activity Sport=\"Biking\">\n")
        sb.append("      <Id>").append(startIso).append("</Id>\n")

        val lapSpecs = buildLapSpecs(ride, points, laps)
        var cumulativeDistM = 0.0
        var previousPoint: TrackPointEntity? = null
        for (spec in lapSpecs) {
            sb.append("      <Lap StartTime=\"").append(iso(spec.startWallMs)).append("\">\n")
            sb.append("        <TotalTimeSeconds>").append(fmt(spec.durationMs / 1000.0, 1)).append("</TotalTimeSeconds>\n")
            sb.append("        <DistanceMeters>").append(fmt(spec.distanceM, 2)).append("</DistanceMeters>\n")
            if (spec.maxSpeedMps > 0.0) {
                sb.append("        <MaximumSpeed>").append(fmt(spec.maxSpeedMps, 3)).append("</MaximumSpeed>\n")
            }
            sb.append("        <Calories>").append(spec.caloriesKcal.toInt().coerceAtLeast(0)).append("</Calories>\n")
            val hrPoints = spec.points.filter { it.hrBpm in 1..255 }
            if (hrPoints.isNotEmpty()) {
                val avgHr = hrPoints.map { it.hrBpm }.average().toInt()
                val maxHr = hrPoints.maxOf { it.hrBpm }
                sb.append("        <AverageHeartRateBpm><Value>").append(avgHr).append("</Value></AverageHeartRateBpm>\n")
                sb.append("        <MaximumHeartRateBpm><Value>").append(maxHr).append("</Value></MaximumHeartRateBpm>\n")
            }
            sb.append("        <Intensity>Active</Intensity>\n")
            sb.append("        <TriggerMethod>Manual</TriggerMethod>\n")

            if (spec.points.isNotEmpty()) {
                sb.append("        <Track>\n")
                for ((index, p) in spec.points.withIndex()) {
                    val prev = previousPoint
                    if (index > 0 && p.startsSegment) sb.append("        </Track>\n        <Track>\n")
                    if (prev != null && !p.startsSegment) {
                        val step = Geo.distanceMeters(prev.lat, prev.lon, p.lat, p.lon)
                        if (step in 0.0..500.0) cumulativeDistM += step
                    }
                    previousPoint = p
                    sb.append("          <Trackpoint>\n")
                    sb.append("            <Time>").append(iso(p.wallMs)).append("</Time>\n")
                    sb.append("            <Position>\n")
                    sb.append("              <LatitudeDegrees>").append(fmt(p.lat, 7)).append("</LatitudeDegrees>\n")
                    sb.append("              <LongitudeDegrees>").append(fmt(p.lon, 7)).append("</LongitudeDegrees>\n")
                    sb.append("            </Position>\n")
                    if (p.altitudeM != 0.0 && p.altitudeM.isFinite()) {
                        sb.append("            <AltitudeMeters>").append(fmt(p.altitudeM, 2)).append("</AltitudeMeters>\n")
                    }
                    sb.append("            <DistanceMeters>").append(fmt(cumulativeDistM, 2)).append("</DistanceMeters>\n")
                    if (p.hrBpm in 1..255) {
                        sb.append("            <HeartRateBpm><Value>").append(p.hrBpm).append("</Value></HeartRateBpm>\n")
                    }
                    if (p.cadenceRpm in 1..254) {
                        sb.append("            <Cadence>").append(p.cadenceRpm).append("</Cadence>\n")
                    }
                    if (p.speedMps.isFinite() && p.speedMps > 0.0) {
                        sb.append("            <Extensions>\n")
                        sb.append("              <ns3:TPX><ns3:Speed>").append(fmt(p.speedMps, 3)).append("</ns3:Speed></ns3:TPX>\n")
                        sb.append("            </Extensions>\n")
                    }
                    sb.append("          </Trackpoint>\n")
                }
                sb.append("        </Track>\n")
            }
            sb.append("      </Lap>\n")
        }

        sb.append("      <Notes>").append(escape(name)).append("</Notes>\n")
        sb.append("    </Activity>\n")
        sb.append("  </Activities>\n")
        sb.append("</TrainingCenterDatabase>\n")
        return sb.toString()
    }

    private data class LapSpec(
        val startWallMs: Long,
        val durationMs: Long,
        val distanceM: Double,
        val maxSpeedMps: Double,
        val caloriesKcal: Double,
        val points: List<TrackPointEntity>,
    )

    private fun buildLapSpecs(
        ride: RideEntity,
        points: List<TrackPointEntity>,
        laps: List<LapEntity>,
    ): List<LapSpec> {
        if (laps.isEmpty()) {
            return listOf(
                LapSpec(
                    startWallMs = ride.startedAtMs,
                    durationMs = ride.movingMs.coerceAtLeast(ride.elapsedMs),
                    distanceM = ride.distanceM,
                    maxSpeedMps = ride.maxSpeedMps,
                    caloriesKcal = ride.caloriesKcal,
                    points = points,
                ),
            )
        }
        val totalDuration = laps.sumOf { it.durationMs }.coerceAtLeast(1L)
        // 老版存的是开机时长。没有续骑断点时，以首点的墙钟时间对齐骑行计时。
        // 有续骑断点的轨迹已经用骑行相对时间存储，其中不包含中断时间。
        val elapsedOffset = if (points.any { it.startsSegment }) 0L else points.firstOrNull()?.let {
            it.elapsedMs - (it.wallMs - ride.startedAtMs).coerceIn(0L, ride.elapsedMs)
        } ?: 0L
        var cursorElapsedMs = 0L
        var ptIndex = 0
        return laps.mapIndexed { idx, lap ->
            val lapStartMs = cursorElapsedMs
            cursorElapsedMs += lap.durationMs
            val slice = mutableListOf<TrackPointEntity>()
            if (idx == laps.lastIndex) {
                while (ptIndex < points.size) {
                    slice += points[ptIndex++]
                }
            } else {
                while (ptIndex < points.size && points[ptIndex].elapsedMs - elapsedOffset <= cursorElapsedMs) {
                    slice += points[ptIndex++]
                }
            }
            val calShare = ride.caloriesKcal * (lap.durationMs.toDouble() / totalDuration)
            LapSpec(
                startWallMs = slice.firstOrNull()?.let {
                    val offsetInLap = (it.elapsedMs - elapsedOffset - lapStartMs).coerceAtLeast(0L)
                    it.wallMs - offsetInLap
                } ?: (ride.startedAtMs + lapStartMs),
                durationMs = lap.durationMs,
                distanceM = lap.distanceM,
                maxSpeedMps = lap.maxSpeedMps,
                caloriesKcal = calShare,
                points = slice,
            )
        }
    }

    private fun iso(epochMs: Long): String = Instant.ofEpochMilli(epochMs).toString()

    private fun fmt(value: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
