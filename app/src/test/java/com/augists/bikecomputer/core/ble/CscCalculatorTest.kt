package com.augists.bikecomputer.core.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * CSC（速度/踏频）解析测试。
 *
 * 这些数值直接决定码表上的速度和距离，算错比算不出来更糟，
 * 所以墙体测试覆盖：正常差分、计数器回绕、异常数据丢弃。
 */
class CscCalculatorTest {

    /** 轮周长 2.096m（700x25c） */
    private val circumference = CscCalculator.DEFAULT_WHEEL_CIRCUMFERENCE_M

    @Before
    fun setUp() {
        CscCalculator.reset()
    }

    /** 构造一帧：只带轮速数据 */
    private fun wheelFrame(revs: Long, eventTime: Int): ByteArray {
        val out = ByteArray(7)
        out[0] = 0x01 // bit0 = 轮圈数据存在
        out[1] = (revs and 0xFF).toByte()
        out[2] = ((revs shr 8) and 0xFF).toByte()
        out[3] = ((revs shr 16) and 0xFF).toByte()
        out[4] = ((revs shr 24) and 0xFF).toByte()
        out[5] = (eventTime and 0xFF).toByte()
        out[6] = ((eventTime shr 8) and 0xFF).toByte()
        return out
    }

    /** 构造一帧：带轮速 + 踏频数据 */
    private fun wheelAndCrankFrame(
        wheelRevs: Long,
        wheelTime: Int,
        crankRevs: Int,
        crankTime: Int,
    ): ByteArray {
        val out = ByteArray(11)
        out[0] = 0x03 // bit0 + bit1
        out[1] = (wheelRevs and 0xFF).toByte()
        out[2] = ((wheelRevs shr 8) and 0xFF).toByte()
        out[3] = ((wheelRevs shr 16) and 0xFF).toByte()
        out[4] = ((wheelRevs shr 24) and 0xFF).toByte()
        out[5] = (wheelTime and 0xFF).toByte()
        out[6] = ((wheelTime shr 8) and 0xFF).toByte()
        out[7] = (crankRevs and 0xFF).toByte()
        out[8] = ((crankRevs shr 8) and 0xFF).toByte()
        out[9] = (crankTime and 0xFF).toByte()
        out[10] = ((crankTime shr 8) and 0xFF).toByte()
        return out
    }

    @Test
    fun `第一帧只记录基线，不产生速度`() {
        val sample = CscCalculator.onMeasurement(wheelFrame(100, 1024), circumference)
        assertNull(sample.speedMps)
        assertNull(sample.cadenceRpm)
    }

    @Test
    fun `两帧之间转一圈用两秒，速度约 1 米每秒`() {
        CscCalculator.onMeasurement(wheelFrame(100, 0), circumference)
        // 2 秒 = 2048 tick，转 1 圈 = 2.096 米 / 2 秒 = 1.048 m/s
        val sample = CscCalculator.onMeasurement(wheelFrame(101, 2048), circumference)
        assertNotNull(sample.speedMps)
        assertEquals(1.048, sample.speedMps!!, 0.01)
    }

    @Test
    fun `时间戳回绕也能算出正确速度`() {
        // 事件时间 16 位，每 64 秒回绕
        CscCalculator.onMeasurement(wheelFrame(500, 65536 - 512), circumference)
        val sample = CscCalculator.onMeasurement(wheelFrame(501, 512), circumference)
        assertNotNull("回绕后应该仍能算出速度", sample.speedMps)
        // 1024 tick = 1 秒，转 1 圈 2.096 米
        assertEquals(2.096, sample.speedMps!!, 0.01)
    }

    @Test
    fun `间隔过长不产生速度`() {
        CscCalculator.onMeasurement(wheelFrame(0, 0), circumference)
        // 相差 20 秒（超过允许上限），说明中间没数据，不该算出很慢但"有效"的速度
        val sample = CscCalculator.onMeasurement(wheelFrame(1, 20 * 1024), circumference)
        assertNull(sample.speedMps)
    }

    @Test
    fun `单帧跳变过多圈视为异常数据`() {
        CscCalculator.onMeasurement(wheelFrame(0, 0), circumference)
        val sample = CscCalculator.onMeasurement(wheelFrame(9999, 1024), circumference)
        assertNull("异常跳变不应被当成 20000km/h", sample.speedMps)
    }

    @Test
    fun `踏频按圈数换算成每分钟转数`() {
        CscCalculator.onMeasurement(wheelAndCrankFrame(0, 0, 0, 0), circumference)
        // 1 秒转 1 圈 = 60 rpm
        val sample = CscCalculator.onMeasurement(wheelAndCrankFrame(2, 2048, 1, 1024), circumference)
        assertEquals(60, sample.cadenceRpm)
    }

    @Test
    fun `踏频计数器回绕`() {
        CscCalculator.onMeasurement(wheelAndCrankFrame(0, 0, 65535, 65536 - 512), circumference)
        val sample = CscCalculator.onMeasurement(wheelAndCrankFrame(1, 1024, 0, 512), circumference)
        // 65535 → 0 算 1 圈，1024 tick = 1 秒，所以 60 rpm
        assertEquals("踏频圈数 65535 → 0 应该算作转了 1 圈", 60, sample.cadenceRpm)
    }

    @Test
    fun `空数据或字段缺失不崩溃`() {
        assertNull(CscCalculator.onMeasurement(ByteArray(0), circumference).speedMps)
        // flags 说有两段数据，但内容不够
        assertNull(CscCalculator.onMeasurement(byteArrayOf(0x03, 1, 0), circumference).speedMps)
    }
}
