package com.augists.bikecomputer.core.recorder

import com.augists.bikecomputer.core.model.RidePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 速度传感器积分测试。
 *
 * 这是"手机 GPS 收不到信号也能记录距离"的核心逻辑：
 * 有轮速计时靠轮速累加距离，GPS 正常时绝不重复累加。
 */
class SensorSpeedTest {

    private lateinit var recorder: RideRecorder

    @Before
    fun setUp() {
        recorder = RideRecorder()
        recorder.start(wallMs = 1_000L, elapsedMs = 0L)
    }

    @Test
    fun `没有 GPS 时按传感器速度累加距离`() {
        // 第一次只建立基线（dt=0），之后 3 段 × 0.5 秒 × 10 m/s = 15 米
        recorder.onSensorSpeed(10.0, 500L)
        recorder.onSensorSpeed(10.0, 1_000L)
        recorder.onSensorSpeed(10.0, 1_500L)
        recorder.onSensorSpeed(10.0, 2_000L)
        assertEquals(15.0, recorder.snapshot(2_000L).distanceM, 0.01)
    }

    @Test
    fun `传感器速度也更新表盘速度和最大速度`() {
        recorder.onSensorSpeed(8.0, 500L)
        val snap = recorder.snapshot(500L)
        assertEquals(8.0, snap.speedMps, 0.5)
        recorder.onSensorSpeed(12.0, 1_000L)
        assertTrue(recorder.snapshot(1_000L).maxSpeedMps >= 8.0)
    }

    @Test
    fun `轮速中断清除旧速度且重连不补算中断期间距离`() {
        recorder.onSensorSpeed(10.0, 500L)
        recorder.onSensorSpeed(10.0, 1_000L)
        recorder.onSensorSpeedUnavailable(1_500L)
        assertEquals(0.0, recorder.snapshot(1_500L).speedMps, 0.001)

        recorder.onSensorSpeed(10.0, 5_000L)
        assertEquals(5.0, recorder.snapshot(5_000L).distanceM, 0.001)
        recorder.onSensorSpeed(10.0, 5_500L)
        assertEquals(10.0, recorder.snapshot(5_500L).distanceM, 0.001)
    }

    @Test
    fun `GPS 正常出点时不重复累加距离`() {
        // 先给一个 GPS 点，建立"GPS 活跃"状态
        recorder.onFix(
            com.augists.bikecomputer.core.model.LocationFix(
                lat = 39.9,
                lon = 116.4,
                altitudeM = 50.0,
                speedMps = 10.0,
                bearingDeg = 0f,
                accuracyM = 5f,
                hasSpeed = true,
                wallMs = 1_000L,
            ),
            elapsedMs = 1_000L,
        )
        val afterGps = recorder.snapshot(1_000L).distanceM
        // 紧接着传感器报速度：GPS 刚出点，距离不应该再涨
        recorder.onSensorSpeed(10.0, 1_500L)
        assertEquals(afterGps, recorder.snapshot(1_500L).distanceM, 0.001)
    }

    @Test
    fun `骑行为空时的传感器数据被忽略`() {
        val fresh = RideRecorder()
        // 没有 start，相位是 IDLE
        assertTrue(fresh.onSensorSpeed(10.0, 500L).isEmpty())
        assertEquals(0.0, fresh.snapshot(500L).distanceM, 0.001)
    }

    @Test
    fun `暂停时传感器速度不会累加距离`() {
        recorder.onSensorSpeed(10.0, 500L)
        recorder.pause(600L)
        val before = recorder.snapshot(600L).distanceM
        recorder.onSensorSpeed(10.0, 1_000L)
        assertEquals(before, recorder.snapshot(1_000L).distanceM, 0.001)
        assertEquals(RidePhase.PAUSED, recorder.phase)
    }

    @Test
    fun `异常速度被丢弃`() {
        recorder.onSensorSpeed(Double.NaN, 500L)
        recorder.onSensorSpeed(-5.0, 1_000L)
        assertEquals(0.0, recorder.snapshot(1_000L).distanceM, 0.001)
    }
}
