package com.augists.bikecomputer.core.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 心率测量值解析测试（0x2A37）。 */
class HeartRateParserTest {

    @Test
    fun `单字节心率`() {
        // flags=0x00（UINT8），心率 72
        assertEquals(72, HeartRateParser.parse(byteArrayOf(0x00, 72)))
    }

    @Test
    fun `双字节心率`() {
        // flags=0x01（UINT16），心率 180 = 0x00B4
        assertEquals(180, HeartRateParser.parse(byteArrayOf(0x01, 0xB4.toByte(), 0x00)))
    }

    @Test
    fun `带额外字段时仍能取到心率`() {
        // flags: UINT8 + 能量消耗字段
        val value = byteArrayOf(0x08, 65, 0x10, 0x00)
        assertEquals(65, HeartRateParser.parse(value))
    }

    @Test
    fun `不合理读数返回 null`() {
        assertNull(HeartRateParser.parse(byteArrayOf(0x00, 0)))
        assertNull(HeartRateParser.parse(byteArrayOf(0x00, 251.toByte())))
        assertNull(HeartRateParser.parse(byteArrayOf()))
        assertNull(HeartRateParser.parse(byteArrayOf(0x01, 0x2C))) // 声称 16 位但只有 1 字节
    }
}
