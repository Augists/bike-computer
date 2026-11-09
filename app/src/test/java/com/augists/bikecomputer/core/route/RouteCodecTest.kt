package com.augists.bikecomputer.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteCodecTest {

    private val points = listOf(
        RoutePoint(39.9000001, 116.4000001, 50.5),
        RoutePoint(39.9005000, 116.4005000, 61.25),
        RoutePoint(39.9010000, 116.4010000, Double.NaN),
    )

    @Test
    fun `序列化后能原样解析`() {
        val encoded = RouteCodec.encode(points)
        assertEquals(3 * 24 + 12, encoded.size)

        val decoded = RouteCodec.decode(encoded)
        assertEquals(points.size, decoded.size)
        for (i in points.indices) {
            assertEquals(points[i].lat, decoded[i].lat, 1e-9)
            assertEquals(points[i].lon, decoded[i].lon, 1e-9)
            if (points[i].elevationM.isNaN()) {
                assertTrue(decoded[i].elevationM.isNaN())
            } else {
                assertEquals(points[i].elevationM, decoded[i].elevationM, 1e-9)
            }
        }
    }

    @Test
    fun `空列表可以往返`() {
        val decoded = RouteCodec.decode(RouteCodec.encode(emptyList()))
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun `垃圾数据返回空列表`() {
        assertTrue(RouteCodec.decode(ByteArray(0)).isEmpty())
        assertTrue(RouteCodec.decode(byteArrayOf(1, 2, 3)).isEmpty())
        assertTrue(RouteCodec.decode(ByteArray(64) { 0x7F }).isEmpty())
    }

    @Test
    fun `长度不足时不会越界`() {
        val encoded = RouteCodec.encode(points)
        val truncated = encoded.copyOf(encoded.size - 10)
        val decoded = RouteCodec.decode(truncated)
        // 头部声明的数量与实际数据不符，应当返回空而不是崩溃
        assertTrue(decoded.isEmpty())
    }
}
