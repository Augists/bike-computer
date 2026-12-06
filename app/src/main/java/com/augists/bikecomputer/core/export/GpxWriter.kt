package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import java.time.Instant
import java.util.Locale

/**
 * GPX 1.1 序列化。纯字符串拼接，不依赖 Android，便于单元测试。
 * Strava / RideWithGPS 等都能直接导入。
 */
object GpxWriter {

    fun build(
        ride: RideEntity,
        points: List<TrackPointEntity>,
        name: String,
    ): String {
        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"BikeComputer\"\n")
        sb.append("     xmlns=\"http://www.topografix.com/GPX/1/1\"\n")
        sb.append("     xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n")
        sb.append("  <metadata>\n")
        sb.append("    <name>").append(escape(name)).append("</name>\n")
        sb.append("    <time>").append(iso(ride.startedAtMs)).append("</time>\n")
        sb.append("  </metadata>\n")

        sb.append("  <trk>\n")
        sb.append("    <name>").append(escape(name)).append("</name>\n")
        sb.append("    <type>cycling</type>\n")
        sb.append("    <trkseg>\n")
        for ((index, p) in points.withIndex()) {
            if (index > 0 && p.startsSegment) {
                sb.append("    </trkseg>\n    <trkseg>\n")
            }
            sb.append("      <trkpt lat=\"").append(fmt(p.lat, 7))
                .append("\" lon=\"").append(fmt(p.lon, 7)).append("\">\n")
            if (p.altitudeM != 0.0 && p.altitudeM.isFinite()) {
                sb.append("        <ele>").append(fmt(p.altitudeM, 2)).append("</ele>\n")
            }
            sb.append("        <time>").append(iso(p.wallMs)).append("</time>\n")
            val hasSpeed = p.speedMps.isFinite() && p.speedMps > 0
            val hasHr = p.hrBpm > 0
            val hasCad = p.cadenceRpm > 0
            if (hasSpeed || hasHr || hasCad) {
                sb.append("        <extensions>\n")
                if (hasSpeed) {
                    sb.append("          <speed>").append(fmt(p.speedMps, 3)).append("</speed>\n")
                }
                // Garmin TrackPointExtension：Strava / Garmin Connect 都能读心率与踏频
                if (hasHr || hasCad) {
                    sb.append("          <gpxtpx:TrackPointExtension>\n")
                    if (hasHr) {
                        sb.append("            <gpxtpx:hr>").append(p.hrBpm).append("</gpxtpx:hr>\n")
                    }
                    if (hasCad) {
                        sb.append("            <gpxtpx:cad>").append(p.cadenceRpm)
                            .append("</gpxtpx:cad>\n")
                    }
                    sb.append("          </gpxtpx:TrackPointExtension>\n")
                }
                sb.append("        </extensions>\n")
            }
            sb.append("      </trkpt>\n")
        }
        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    private fun iso(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).toString()

    private fun fmt(value: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
