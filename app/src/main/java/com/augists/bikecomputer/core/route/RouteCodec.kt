package com.augists.bikecomputer.core.route

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 路线点序列化。
 *
 * 直接用二进制而不是 JSON/CSV：一个 100 km 的路线大约 5000 个点，
 * 二进制只要 120 KB，解析也更快，且不用引第三方 JSON 库。
 */
object RouteCodec {

    private const val MAGIC = 0x42434B52
    private const val VERSION = 1
    private const val HEADER_BYTES = 12
    private const val POINT_BYTES = 24

    fun encode(points: List<RoutePoint>): ByteArray {
        val buffer = ByteBuffer.allocate(HEADER_BYTES + points.size * POINT_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(MAGIC)
        buffer.putInt(VERSION)
        buffer.putInt(points.size)
        for (p in points) {
            buffer.putDouble(p.lat)
            buffer.putDouble(p.lon)
            buffer.putDouble(p.elevationM)
        }
        return buffer.array()
    }

    fun decode(bytes: ByteArray): List<RoutePoint> {
        if (bytes.size < HEADER_BYTES) return emptyList()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.int != MAGIC) return emptyList()
        if (buffer.int != VERSION) return emptyList()
        val count = buffer.int
        if (count < 0 || count > (bytes.size - HEADER_BYTES) / POINT_BYTES) return emptyList()

        val points = ArrayList<RoutePoint>(count)
        repeat(count) {
            val lat = buffer.double
            val lon = buffer.double
            val ele = buffer.double
            points += RoutePoint(lat, lon, ele)
        }
        return points
    }
}
