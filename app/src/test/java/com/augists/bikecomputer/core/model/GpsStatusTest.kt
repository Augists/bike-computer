package com.augists.bikecomputer.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 定位状态机的单元测试。
 *
 * 这段逻辑决定界面上到底显示"定位中"还是"没权限"，
 * 之前只有 hasFix 一个布尔值，导致没权限/定位关闭都被显示成"定位中"，
 * 用户完全不知道该怎么办。
 */
class GpsStatusTest {

    private fun status(
        permissionGranted: Boolean = true,
        providerEnabled: Boolean = true,
        hasFix: Boolean = false,
        lastFixWallMs: Long = 0L,
        nowWallMs: Long = 0L,
    ) = GpsStatus(
        permissionGranted = permissionGranted,
        providerEnabled = providerEnabled,
        hasFix = hasFix,
        lastFixWallMs = lastFixWallMs,
        nowWallMs = nowWallMs,
    )

    @Test
    fun `没有权限时状态是 NO_PERMISSION`() {
        val s = status(permissionGranted = false)
        assertEquals(GpsUiState.NO_PERMISSION, s.state)
        assertEquals("需要定位权限", s.label)
    }

    @Test
    fun `系统定位关闭时状态是 LOCATION_DISABLED`() {
        val s = status(providerEnabled = false)
        assertEquals(GpsUiState.LOCATION_DISABLED, s.state)
        assertEquals("系统定位已关闭", s.label)
    }

    @Test
    fun `有权限但还没定位时是搜星中`() {
        val s = status()
        assertEquals(GpsUiState.SEARCHING, s.state)
        assertEquals("正在搜星…", s.label)
    }

    @Test
    fun `拿到定位后是 FIXED`() {
        val now = 1_000_000L
        val s = status(hasFix = true, lastFixWallMs = now - 1_000, nowWallMs = now)
        assertEquals(GpsUiState.FIXED, s.state)
        assertEquals("GPS 已就绪", s.label)
    }

    @Test
    fun `长时间没有新定位变成 STALE`() {
        val now = 1_000_000L
        val s = status(
            hasFix = true,
            lastFixWallMs = now - GpsStatus.STALE_AFTER_MS - 1,
            nowWallMs = now,
        )
        assertEquals(GpsUiState.STALE, s.state)
        assertEquals("信号丢失", s.label)
    }

    @Test
    fun `刚好在阈值内不算丢失`() {
        val now = 1_000_000L
        val s = status(
            hasFix = true,
            lastFixWallMs = now - GpsStatus.STALE_AFTER_MS,
            nowWallMs = now,
        )
        assertEquals(GpsUiState.FIXED, s.state)
    }

    @Test
    fun `没有权限时优先级高于定位关闭`() {
        val s = status(permissionGranted = false, providerEnabled = false)
        assertEquals(GpsUiState.NO_PERMISSION, s.state)
    }

    @Test
    fun `没定位时信号格是零`() {
        assertEquals(0, status().bars)
    }

    @Test
    fun `信号格随参与定位的卫星数增加`() {
        val base = status(hasFix = true, lastFixWallMs = 1_000, nowWallMs = 1_000)
        assertEquals(1, base.copy(usedInFix = 3).bars)
        assertEquals(2, base.copy(usedInFix = 4).bars)
        assertEquals(3, base.copy(usedInFix = 6).bars)
        assertEquals(4, base.copy(usedInFix = 8).bars)
    }

    @Test
    fun `卫星数抖动不会把已定位状态打回去`() {
        val now = 1_000_000L
        val fixed = status(hasFix = true, lastFixWallMs = now, nowWallMs = now)
        // 模拟 GNSS 回调把 usedInFix 更新成 0（真实设备上会抖动）
        val jittered = fixed.copy(usedInFix = 0, satellites = 5)
        assertEquals(GpsUiState.FIXED, jittered.state)
    }

    @Test
    fun `长时间收不到信号仍然是搜星中，由界面补充排障提示`() {
        // 状态机只负责"没定位"，"已经 70 秒 0 信号"这种细节由 UI 根据
        // noSignalForMs 决定要不要升级成排障文案，不要混进状态机。
        val s = status().copy(
            satellites = 41,
            usedInFix = 0,
            bestCn0DbHz = 0f,
            noSignalForMs = 70_000L,
        )
        assertEquals(GpsUiState.SEARCHING, s.state)
        assertEquals(70_000L, s.noSignalForMs)
        assertEquals(0f, s.bestCn0DbHz, 0f)
    }

    @Test
    fun `有信号时记录最强信噪比`() {
        val s = status().copy(satellites = 12, bestCn0DbHz = 28.5f)
        assertEquals(28.5f, s.bestCn0DbHz, 0.01f)
        assertEquals(GpsUiState.SEARCHING, s.state)
    }

    @Test
    fun `只有融合定位时状态是 COARSE，不能当成 GPS 已就绪`() {
        // 高德这类导航在室内靠的就是融合定位：能标出大致位置，
        // 但用来算轨迹和速度不行，必须说清楚"还在等 GPS"。
        val s = status().copy(hasCoarseFix = true, bestAccuracyM = 100f)
        assertEquals(GpsUiState.COARSE, s.state)
        assertEquals("粗略定位（等 GPS）", s.label)
    }

    @Test
    fun `拿到真实 GPS 定位后优先显示 FIXED`() {
        val now = 1_000_000L
        val s = status(hasFix = true, lastFixWallMs = now, nowWallMs = now)
            .copy(hasCoarseFix = true)
        assertEquals(GpsUiState.FIXED, s.state)
    }
}
