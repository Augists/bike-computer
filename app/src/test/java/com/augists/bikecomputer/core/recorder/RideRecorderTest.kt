package com.augists.bikecomputer.core.recorder

import com.augists.bikecomputer.core.model.LocationFix
import com.augists.bikecomputer.core.model.RidePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录核心的行为测试：全部用单调时钟驱动，不依赖 Android 运行时。
 */
class RideRecorderTest {

    private val baseLat = 39.9
    private val baseLon = 116.4
    private val baseWall = 1_700_000_000_000L

    /** 纬度方向 1 米对应的度数，用来构造"每秒前进 N 米"的测试轨迹 */
    private fun degForMeters(meters: Double): Double = meters / 111_195.0

    private fun fix(
        lat: Double,
        lon: Double,
        speedMps: Double,
        elapsedMs: Long,
        accuracy: Float = 5f,
        altitude: Double = 50.0,
    ) = LocationFix(
        lat = lat,
        lon = lon,
        altitudeM = altitude,
        speedMps = speedMps,
        bearingDeg = 0f,
        accuracyM = accuracy,
        hasSpeed = true,
        wallMs = baseWall + elapsedMs,
    )

    private fun started(config: RideConfig = RideConfig()): RideRecorder =
        RideRecorder(config).also { it.start(baseWall, 0L) }

    @Test
    fun `暂停期间不生成轨迹点且轮速不污染最高速度和恢复距离`() {
        val r = started()
        r.onFix(fix(baseLat, baseLon, 5.0, 1000), 1000)
        r.onSensorSpeed(5.0, 1200)
        val before = r.lastSample
        r.pause(1500)
        r.onFix(fix(baseLat + 0.001, baseLon, 15.0, 2000), 2000)
        r.onSensorSpeed(20.0, 2500)
        assertTrue(before === r.lastSample)
        assertEquals(5.0, r.snapshot(3000).maxSpeedMps, 0.001)
        r.resume(6000)
        r.onSensorSpeed(6.0, 6200)
        assertEquals(0.0, r.currentDistanceM, 0.001)
    }

    @Test
    fun `GPS 恢复仅补齐轮速未覆盖的距离`() {
        val r = started()
        r.onFix(fix(baseLat, baseLon, 5.0, 1000), 1000)
        for (i in 2L..6L) r.onSensorSpeed(5.0, i * 1000)
        assertEquals(15.0, r.currentDistanceM, 0.01)
        r.onFix(fix(baseLat + degForMeters(30.0), baseLon, 5.0, 7000), 7000)
        assertEquals(30.0, r.currentDistanceM, 0.01)
        r.onSensorSpeed(100.0, 11000)
        assertEquals(5.0, r.snapshot(11000).maxSpeedMps, 0.01)
        assertEquals(30.0, r.currentDistanceM, 0.01)
    }

    @Test
    fun `断点续骑保留统计和圈数且不累计中断时的位移和时间`() {
        val config = RideConfig(autoPauseEnabled = false)
        val before = started(config)
        before.onFix(fix(baseLat, baseLon, 6.0, 1_000L), 1_000L)
        before.onTick(1_000L)
        before.onFix(fix(baseLat + degForMeters(6.0), baseLon, 6.0, 2_000L), 2_000L)
        before.onTick(2_000L)
        val firstLap = before.newLap(2_000L)
        before.onFix(fix(baseLat + degForMeters(12.0), baseLon, 8.0, 3_000L), 3_000L)
        before.onTick(3_000L)
        val saved = before.buildResult(3_000L)

        // 新进程的单调时钟可以比旧进程还小，例如手机刚重启。
        val after = RideRecorder(config)
        after.restore(baseWall, 100L, saved, before.currentLapMaxSpeedMps)
        assertEquals(saved, after.buildResult(100L))
        assertEquals(2, after.snapshot(100L).lapCount)
        assertEquals(0.0, after.currentSpeedMps, 0.0)

        val resumedLat = baseLat + degForMeters(150.0)
        after.onFix(fix(resumedLat, baseLon, 4.0, 60_000L), 200L)
        assertEquals(saved.distanceM, after.currentDistanceM, 0.001)
        assertEquals(3_100L, after.rideElapsedMs(200L))
        after.onFix(fix(resumedLat + degForMeters(4.0), baseLon, 4.0, 61_000L), 1_200L)
        after.onTick(1_200L)

        val finished = after.resultForFinish(1_200L)
        assertEquals(saved.distanceM + 4.0, finished.distanceM, 0.01)
        assertEquals(4_100L, finished.elapsedMs)
        assertEquals(4_100L, finished.movingMs)
        assertEquals(firstLap, finished.laps.first())
        assertEquals(2, finished.laps.last().index)
        assertEquals(2_100L, finished.laps.last().durationMs)
        assertEquals(before.currentLapMaxSpeedMps, finished.laps.last().maxSpeedMps, 0.0)
        assertEquals(finished, after.resultForFinish(1_200L))
        assertEquals(RidePhase.RECORDING, after.phase)
    }

    @Test
    fun `匀速直行时累计距离`() {
        val recorder = started()
        val step = degForMeters(5.0)
        var lat = baseLat
        for (i in 0..10) {
            val t = i * 1000L
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += step
        }
        // 10 步 × 5 米
        assertEquals(50.0, recorder.currentDistanceM, 1.5)
    }

    @Test
    fun `精度过差的定位点被丢弃`() {
        val recorder = started()
        recorder.onFix(fix(baseLat, baseLon, 5.0, 0L), 0L)
        recorder.onFix(
            fix(baseLat + degForMeters(5.0), baseLon, 5.0, 1000L, accuracy = 60f),
            1000L,
        )
        assertEquals(0.0, recorder.currentDistanceM, 0.001)
    }

    @Test
    fun `低速持续五秒后自动暂停`() {
        val recorder = started()
        for (i in 0..6) {
            val t = i * 1000L
            recorder.onFix(fix(baseLat, baseLon, 0.2, t), t)
            recorder.onTick(t)
        }
        assertEquals(RidePhase.PAUSED, recorder.phase)
    }

    @Test
    fun `重新加速三秒后自动恢复`() {
        val recorder = started()
        var t = 0L
        for (i in 0..6) {
            t = i * 1000L
            recorder.onFix(fix(baseLat, baseLon, 0.2, t), t)
            recorder.onTick(t)
        }
        assertEquals(RidePhase.PAUSED, recorder.phase)

        var lat = baseLat
        repeat(4) {
            t += 1000
            lat += degForMeters(5.0)
            recorder.onFix(fix(lat, baseLon, 6.0, t), t)
            recorder.onTick(t)
        }
        assertEquals(RidePhase.RECORDING, recorder.phase)
    }

    @Test
    fun `手动暂停不会被自动恢复`() {
        val recorder = started()
        recorder.onFix(fix(baseLat, baseLon, 5.0, 0L), 0L)
        recorder.pause(1000L)

        var t = 1000L
        var lat = baseLat
        repeat(6) {
            t += 1000
            lat += degForMeters(6.0)
            recorder.onFix(fix(lat, baseLon, 6.0, t), t)
            recorder.onTick(t)
        }
        assertEquals(RidePhase.PAUSED, recorder.phase)
    }

    @Test
    fun `暂停期间不累计距离`() {
        val recorder = started()
        recorder.onFix(fix(baseLat, baseLon, 5.0, 0L), 0L)
        recorder.pause(1000L)

        recorder.onFix(fix(baseLat + degForMeters(50.0), baseLon, 5.0, 2000L), 2000L)
        assertEquals(0.0, recorder.currentDistanceM, 0.001)

        // 恢复后的第一个点重建基线，不计距离
        recorder.resume(3000L)
        recorder.onFix(fix(baseLat + degForMeters(60.0), baseLon, 5.0, 4000L), 4000L)
        assertEquals(0.0, recorder.currentDistanceM, 0.001)

        recorder.onFix(fix(baseLat + degForMeters(65.0), baseLon, 5.0, 5000L), 5000L)
        assertEquals(5.0, recorder.currentDistanceM, 0.5)
    }

    @Test
    fun `计圈按距离切分`() {
        val recorder = started()
        val step = degForMeters(5.0)
        var lat = baseLat
        var t = 0L
        repeat(5) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            lat += step
            t += 1000
        }
        val lap = recorder.newLap(t)
        assertEquals(1, lap.index)
        assertTrue("distance=${lap.distanceM}", lap.distanceM > 15.0)
        assertEquals(2, recorder.snapshot(t).lapCount)
    }

    @Test
    fun `持续百分之三缓坡可累计且暂停后不跨段计算高度差`() {
        val recorder = started()
        fun segment(offset: Int, height: Double, slope: Double) {
            repeat(401) { i ->
                val t = (offset + i) * 1000L
                recorder.onFix(fix(baseLat + degForMeters((offset + i) * 5.0), baseLon,
                    5.0, t, altitude = height + slope * i * 5.0), t)
            }
        }
        segment(0, 100.0, 0.03)
        val ascent = recorder.snapshot(400000).ascentM
        assertTrue("ascent=$ascent", ascent in 55.0..60.0)
        recorder.pause(401000)
        recorder.resume(409000)
        segment(410, 230.0, 0.0)
        assertEquals(ascent, recorder.snapshot(810000).ascentM, 0.01)
    }

    @Test
    fun `平路连续漂移和孤立尖刺不产生爬升或下降`() {
        val tracker = ElevationTracker(RideConfig().ascentThresholdM)
        repeat(4000) { i ->
            val altitude = if (i % 101 == 0) 200.0 else 50.0 + 9 * kotlin.math.sin(i / 6.0)
            assertEquals(0.0, tracker.add(altitude, 2.0), 0.0)
        }
    }

    @Test
    fun `往返长坡同时保留上升下降且忽略无效读数`() {
        val tracker = ElevationTracker(6.0)
        var up = 0.0
        var down = 0.0
        repeat(900) { i ->
            val h = 50.0 + minOf(i, 800 - i).coerceIn(0, 300) * 0.2
            tracker.add(Double.NaN, 5.0)
            tracker.add(0.0, 5.0)
            val delta = tracker.add(h, 5.0)
            if (delta > 0) up += delta else down -= delta
        }
        assertEquals(60.0, up, 1.0)
        assertEquals(60.0, down, 1.0)
    }

    @Test
    fun `速度尖刺不会污染最大速度`() {
        val recorder = started()
        recorder.onFix(fix(baseLat, baseLon, 5.0, 0L), 0L)
        recorder.onFix(fix(baseLat + degForMeters(5.0), baseLon, 80.0, 1000L), 1000L)
        assertTrue(recorder.snapshot(1000L).maxSpeedMps <= 27.78 + 0.01)
    }

    @Test
    fun `结束时生成结果和尾圈`() {
        val recorder = started()
        val step = degForMeters(5.0)
        var lat = baseLat
        var t = 0L
        repeat(11) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += step
            t += 1000
        }
        val result = recorder.finish(t)
        assertEquals(RidePhase.FINISHED, recorder.phase)
        assertEquals(1, result.laps.size)
        assertTrue("distance=${result.distanceM}", result.distanceM > 40.0)
        assertEquals(result.distanceM / (t / 1000.0), result.avgSpeedMps, 0.01)
    }

    @Test
    fun `平均速度按移动时间计算`() {
        val recorder = started()
        val step = degForMeters(5.0)
        var lat = baseLat
        var t = 0L
        repeat(10) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += step
            t += 1000
        }
        val snapshot = recorder.snapshot(t)
        assertTrue("avg=${snapshot.avgMovingSpeedMps}", snapshot.avgMovingSpeedMps > 4.0)
        assertTrue("avg=${snapshot.avgMovingSpeedMps}", snapshot.avgMovingSpeedMps < 7.0)
    }

    @Test
    fun `暂停时快照速度为零`() {
        val recorder = started()
        recorder.onFix(fix(baseLat, baseLon, 5.0, 0L), 0L)
        recorder.pause(1_000L)
        recorder.onFix(fix(baseLat + degForMeters(5.0), baseLon, 5.0, 2_000L), 2_000L)

        // 暂停时车没在骑，表盘上不应该继续显示 39 km/h
        assertEquals(0.0, recorder.snapshot(2_000L).speedMps, 0.001)
    }

    @Test
    fun `未开始时快照为空`() {
        val recorder = RideRecorder()
        val snapshot = recorder.snapshot(10_000L)
        assertEquals(0.0, snapshot.distanceM, 0.0)
        assertEquals(0L, snapshot.elapsedMs)
        assertEquals(RidePhase.IDLE, recorder.phase)
    }

    @Test
    fun `按距离自动计圈`() {
        val recorder = RideRecorder(RideConfig(autoLapEveryMeters = 20.0))
            .also { it.start(baseWall, 0L) }
        var lat = baseLat
        var t = 0L
        repeat(10) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += degForMeters(5.0)
            t += 1000
        }
        // 每 20 米一圈，总共骑了约 45 米
        assertEquals(2, recorder.completedLaps.size)
        assertEquals(3, recorder.snapshot(t).lapCount)
    }

    @Test
    fun `按时间自动计圈`() {
        val recorder = RideRecorder(RideConfig(autoLapEveryMs = 5_000L))
            .also { it.start(baseWall, 0L) }
        var t = 0L
        repeat(12) {
            t = it * 1000L
            recorder.onFix(fix(baseLat, baseLon, 5.0, t), t)
            recorder.onTick(t)
        }
        assertTrue("laps=${recorder.completedLaps.size}", recorder.completedLaps.size >= 2)
    }

    @Test
    fun `默认不自动计圈`() {
        val recorder = started()
        var lat = baseLat
        var t = 0L
        repeat(30) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += degForMeters(5.0)
            t += 1000
        }
        assertTrue(recorder.completedLaps.isEmpty())
    }

    @Test
    fun `自动计圈的圈距离等于设定值`() {
        val recorder = RideRecorder(RideConfig(autoLapEveryMeters = 100.0))
            .also { it.start(baseWall, 0L) }
        var lat = baseLat
        var t = 0L
        repeat(40) {
            recorder.onFix(fix(lat, baseLon, 5.0, t), t)
            recorder.onTick(t)
            lat += degForMeters(5.0)
            t += 1000
        }
        assertEquals(1, recorder.completedLaps.size)
        assertEquals(100.0, recorder.completedLaps.first().distanceM, 6.0)
    }
}
