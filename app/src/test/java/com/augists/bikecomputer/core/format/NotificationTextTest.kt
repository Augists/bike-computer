package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知栏文案测试。
 *
 * 骑行时手机息屏挂在车把上，通知是唯一能看到"其实没在记轨迹"的地方，
 * 所以这层文案必须有测试兜住。
 */
class NotificationTextTest {

    private val snapshot = RideSnapshot(
        speedMps = 5.0,
        distanceM = 1_234.0,
        elapsedMs = 10 * 60_000L,
    )

    private fun fixed() = GpsStatus(
        hasFix = true,
        permissionGranted = true,
        providerEnabled = true,
        lastFixWallMs = 1_000,
        nowWallMs = 1_000,
    )

    private fun searching() = GpsStatus(permissionGranted = true, providerEnabled = true)

    @Test
    fun `GPS 正常时标题是正在骑行且不啰嗦`() {
        assertEquals("正在骑行", NotificationText.title(RidePhase.RECORDING, fixed()))
        val text = NotificationText.text(snapshot, fixed())
        assertEquals("18.0 km/h · 1.23 km · 10:00", text)
    }

    @Test
    fun `暂停时标题是已暂停`() {
        assertEquals("已暂停", NotificationText.title(RidePhase.PAUSED, fixed()))
    }

    @Test
    fun `没有 GPS 时标题要直接点出来`() {
        assertEquals("正在骑行（无 GPS）", NotificationText.title(RidePhase.RECORDING, searching()))
        assertTrue(NotificationText.text(snapshot, searching()).contains("轨迹未记录"))
    }

    @Test
    fun `各种定位异常都说明轨迹不会记录`() {
        val cases = listOf(
            GpsStatus(permissionGranted = false) to "无定位权限",
            GpsStatus(permissionGranted = true, providerEnabled = false) to "系统定位已关闭",
            GpsStatus(permissionGranted = true, providerEnabled = true, hasCoarseFix = true) to "粗略定位",
        )
        for ((gps, keyword) in cases) {
            val text = NotificationText.text(snapshot, gps)
            assertTrue("应该包含 $keyword：$text", text.contains(keyword))
            assertTrue("应该说明轨迹未记录：$text", text.contains("轨迹未记录"))
        }
    }

    @Test
    fun `定位中断时提示轨迹可能缺失`() {
        val now = 1_000_000L
        val stale = GpsStatus(
            hasFix = true,
            permissionGranted = true,
            providerEnabled = true,
            lastFixWallMs = now - GpsStatus.STALE_AFTER_MS - 1,
            nowWallMs = now,
        )
        assertEquals("正在骑行（信号中断）", NotificationText.title(RidePhase.RECORDING, stale))
        assertTrue(NotificationText.text(snapshot, stale).contains("轨迹可能缺失"))
    }

    @Test
    fun `英制单位下通知栏使用 mph 与 mi`() {
        val text = NotificationText.text(snapshot, fixed(), imperial = true)
        assertTrue("应包含 mph：$text", text.contains("mph"))
        assertTrue("应包含 mi：$text", text.contains(" mi "))
    }
}
