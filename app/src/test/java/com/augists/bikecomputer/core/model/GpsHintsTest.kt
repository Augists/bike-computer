package com.augists.bikecomputer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "定位不可用会不会记不到轨迹"的提示文案测试。
 *
 * 这些文案是用户唯一的预警：一旦回退成"正在记录中"，
 * 骑完一圈才发现轨迹是空的，补救不了。
 */
class GpsHintsTest {

    private fun status(
        permissionGranted: Boolean = true,
        providerEnabled: Boolean = true,
        hasFix: Boolean = false,
        hasCoarseFix: Boolean = false,
        bestAccuracyM: Float = -1f,
        noSignalForMs: Long = 0L,
        lastFixWallMs: Long = 0L,
        nowWallMs: Long = 0L,
    ) = GpsStatus(
        permissionGranted = permissionGranted,
        providerEnabled = providerEnabled,
        hasFix = hasFix,
        hasCoarseFix = hasCoarseFix,
        bestAccuracyM = bestAccuracyM,
        noSignalForMs = noSignalForMs,
        lastFixWallMs = lastFixWallMs,
        nowWallMs = nowWallMs,
    )

    @Test
    fun `GPS 正常时没有警告`() {
        assertNull(GpsHints.ridingWarning(status(hasFix = true, lastFixWallMs = 1_000, nowWallMs = 1_000)))
    }

    @Test
    fun `没有定位权限时明确说不会记轨迹`() {
        val text = GpsHints.ridingWarning(status(permissionGranted = false))
        assertEquals("没有定位权限，本次不会记录轨迹", text)
    }

    @Test
    fun `系统定位关闭时明确说不会记轨迹`() {
        val text = GpsHints.ridingWarning(status(providerEnabled = false))
        assertEquals("系统定位已关闭，本次不会记录轨迹", text)
    }

    @Test
    fun `只有粗略定位时说明精度且轨迹不记录`() {
        val text = GpsHints.ridingWarning(status(hasCoarseFix = true, bestAccuracyM = 100f))!!
        assertTrue("要说明精度", text.contains("100 米"))
        assertTrue("要说明不会记轨迹", text.contains("轨迹不会记录"))
    }

    @Test
    fun `刚开始搜星时不吓唬用户，但要说清拿到定位才记`() {
        val text = GpsHints.ridingWarning(status(noSignalForMs = 5_000))!!
        assertTrue(text.contains("正在等 GPS"))
        assertTrue(text.contains("拿到定位才会开始记轨迹"))
    }

    @Test
    fun `长时间收不到信号时升级为收不到并说明原因`() {
        val text = GpsHints.ridingWarning(
            status(noSignalForMs = GpsHints.NO_SIGNAL_MS + 5_000),
        )!!
        assertTrue("要带上具体秒数", text.contains("65 秒"))
        assertTrue(text.contains("收不到卫星信号"))
        assertTrue(text.contains("轨迹不会记录"))
    }

    @Test
    fun `定位中断提示轨迹可能缺失`() {
        val now = 1_000_000L
        val text = GpsHints.ridingWarning(
            status(
                hasFix = true,
                lastFixWallMs = now - GpsStatus.STALE_AFTER_MS - 1,
                nowWallMs = now,
            ),
        )
        assertEquals("定位已中断，轨迹可能缺失", text)
    }

    @Test
    fun `正常骑行结束不给多余提示`() {
        assertNull(GpsHints.finishedWarning(distanceM = 5_000.0, pointCount = 300))
    }

    @Test
    fun `没有轨迹点时要解释可能一直没定位`() {
        val text = GpsHints.finishedWarning(distanceM = 0.0, pointCount = 0)!!
        assertTrue(text.contains("没有记录到轨迹点"))
        assertTrue(text.contains("GPS"))
    }

    @Test
    fun `轨迹点太少且距离极短时提示数据不完整`() {
        val text = GpsHints.finishedWarning(distanceM = 12.0, pointCount = 3)!!
        assertTrue(text.contains("12 米"))
        assertTrue(text.contains("不完整"))
    }
}
