package com.augists.bikecomputer.core.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扫描过滤规则测试。
 *
 * 核心回归点：**Apple Watch 不广播服务 UUID 也必须能被扫到**，
 * 否则用户手表开着广播却什么也搜不到。
 */
class SensorFilterTest {

    @Test
    fun `广播里带心率服务的设备直接显示`() {
        assertTrue(SensorFilter.shouldShow("COOSPO H6", hasCsc = false, hasHr = true, includeAll = false))
    }

    @Test
    fun `广播里带速度服务的设备直接显示`() {
        assertTrue(SensorFilter.shouldShow("Magene S3", hasCsc = true, hasHr = false, includeAll = false))
    }

    @Test
    fun `Apple Watch 没有服务 UUID 也要显示`() {
        assertTrue(
            SensorFilter.shouldShow("Apple Watch", hasCsc = false, hasHr = false, includeAll = false),
        )
    }

    @Test
    fun `名字像心率带也显示`() {
        assertTrue(SensorFilter.shouldShow("Polar H10", false, false, false))
        assertTrue(SensorFilter.shouldShow("HR-1234", false, false, false))
    }

    @Test
    fun `无关设备默认不显示`() {
        assertFalse(SensorFilter.shouldShow("小米手环-FC", hasCsc = false, hasHr = false, includeAll = false))
        assertFalse(SensorFilter.shouldShow(null, hasCsc = false, hasHr = false, includeAll = false))
    }

    @Test
    fun `打开显示全部时所有设备都显示`() {
        assertTrue(SensorFilter.shouldShow("随便什么设备", false, false, includeAll = true))
    }

    @Test
    fun `能识别 Apple Watch 以给出正确指引`() {
        assertTrue(SensorFilter.isAppleWatch("Apple Watch"))
        assertTrue(SensorFilter.isAppleWatch("Apple Watch Series 9"))
        assertFalse(SensorFilter.isAppleWatch("Polar H10"))
        assertFalse(SensorFilter.isAppleWatch(null))
    }
}
