package com.augists.bikecomputer.core.recorder

import com.augists.bikecomputer.core.geo.Geo
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.LapRecord
import com.augists.bikecomputer.core.model.LocationFix
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideResult
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.core.model.TrackSample

enum class RecorderEvent { AUTO_PAUSED, AUTO_RESUMED, AUTO_LAP }

/**
 * 骑行记录核心：只做纯计算，不碰 Android API、不碰数据库。
 *
 * 时间一律由调用方以单调时钟（SystemClock.elapsedRealtime）传入，
 * 这样单元测试可以完全确定性地驱动，也不会被校时 / 时区切换影响。
 */
class RideRecorder(private val config: RideConfig = RideConfig()) {

    var phase: RidePhase = RidePhase.IDLE
        private set

    private var startWallMs = 0L
    private var startElapsedMs = 0L
    private var lastTickMs = 0L

    private var distanceM = 0.0
    private var movingMs = 0L
    private var ascentM = 0.0
    private var descentM = 0.0
    private var maxSpeedMps = 0.0
    private var caloriesKcal = 0.0

    private var lastLat = Double.NaN
    private var lastLon = Double.NaN
    private var lastFixElapsedMs = 0L
    /** 上一次传感器速度的时刻，用于积分距离 */
    private var lastSensorMs = 0L
    private var wheelDistanceSinceFix = 0.0

    private val speedWindow = ArrayDeque<Double>()
    private var speedMps = 0.0

    private var altSmoothed = Double.NaN
    private val elevation = ElevationTracker(config.ascentThresholdM)

    /** 每项是 [已骑行距离, 平滑后海拔]，用于算坡度 */
    private val gradeWindow = ArrayDeque<DoubleArray>()

    private var slowSinceMs: Long? = null
    private var fastSinceMs: Long? = null

    /** 暂停是否是自动暂停：只有自动暂停才允许自动恢复，手动暂停必须由用户操作。 */
    private var autoPaused = false

    private var lapStartDistance = 0.0
    private var lapStartElapsed = 0L
    private var lapIndex = 1
    private var lapMaxSpeed = 0.0
    private val laps = mutableListOf<LapRecord>()

    /** 最近一次可用于落库的轨迹点。 */
    var lastSample: TrackSample? = null
        private set

    val completedLaps: List<LapRecord> get() = laps.toList()
    val currentDistanceM: Double get() = distanceM
    val currentSpeedMps: Double get() = speedMps
    val currentLapMaxSpeedMps: Double get() = lapMaxSpeed

    fun start(wallMs: Long, elapsedMs: Long) {
        reset()
        phase = RidePhase.RECORDING
        startWallMs = wallMs
        startElapsedMs = elapsedMs
        lastTickMs = elapsedMs
        lapStartElapsed = elapsedMs
    }

    fun restore(wallMs: Long, elapsedMs: Long, saved: RideResult, openLapMaxSpeedMps: Double) {
        start(wallMs, elapsedMs)
        // 只恢复已保存的计时。上次中断到这次继续之间的时间和位移不计入骑行。
        startElapsedMs = elapsedMs - saved.elapsedMs
        distanceM = saved.distanceM
        movingMs = saved.movingMs
        ascentM = saved.ascentM
        descentM = saved.descentM
        maxSpeedMps = saved.maxSpeedMps
        caloriesKcal = saved.caloriesKcal
        laps += saved.laps
        lapIndex = (saved.laps.lastOrNull()?.index ?: 0) + 1
        lapStartDistance = saved.laps.sumOf { it.distanceM }.coerceAtMost(distanceM)
        lapStartElapsed = startElapsedMs + saved.laps.sumOf { it.durationMs }.coerceAtMost(saved.elapsedMs)
        lapMaxSpeed = openLapMaxSpeedMps
    }

    fun rideElapsedMs(elapsedMs: Long): Long = (elapsedMs - startElapsedMs).coerceAtLeast(0L)

    fun reset() {
        phase = RidePhase.IDLE
        startWallMs = 0L
        startElapsedMs = 0L
        lastTickMs = 0L
        distanceM = 0.0
        movingMs = 0L
        ascentM = 0.0
        descentM = 0.0
        maxSpeedMps = 0.0
        caloriesKcal = 0.0
        lastLat = Double.NaN
        lastLon = Double.NaN
        lastFixElapsedMs = 0L
        lastSensorMs = 0L
        wheelDistanceSinceFix = 0.0
        speedWindow.clear()
        speedMps = 0.0
        resetElevationBaseline()
        slowSinceMs = null
        fastSinceMs = null
        autoPaused = false
        lapStartDistance = 0.0
        lapStartElapsed = 0L
        lapIndex = 1
        lapMaxSpeed = 0.0
        laps.clear()
        lastSample = null
    }

    /** 处理一个定位点，返回由它触发的状态事件。 */
    fun onFix(fix: LocationFix, elapsedMs: Long): List<RecorderEvent> {
        if (phase != RidePhase.RECORDING && phase != RidePhase.PAUSED) return emptyList()
        if (!fix.lat.isFinite() || !fix.lon.isFinite()) return emptyList()
        if (fix.accuracyM > config.minAccuracyM) return emptyList()

        val events = mutableListOf<RecorderEvent>()

        if (phase == RidePhase.PAUSED && !autoPaused) return emptyList()
        val stepM = if (lastLat.isNaN()) 0.0
        else Geo.distanceMeters(lastLat, lastLon, fix.lat, fix.lon)
        val dtSec = if (lastFixElapsedMs == 0L) 0.0
        else (elapsedMs - lastFixElapsedMs).coerceAtLeast(0L) / 1000.0

        var rawSpeed = when {
            fix.hasSpeed && fix.speedMps.isFinite() -> fix.speedMps
            dtSec > 0.2 -> stepM / dtSec
            else -> 0.0
        }
        if (rawSpeed > config.maxSpeedMps) rawSpeed = maxSpeedMps.coerceAtLeast(0.0)
        pushSpeed(rawSpeed.coerceAtLeast(0.0))

        if (phase == RidePhase.RECORDING) {
            if (stepM > config.maxStepM || elapsedMs - lastFixElapsedMs > GpsStatus.STALE_AFTER_MS) {
                resetElevationBaseline()
            }
            if (stepM >= config.minStepM && stepM <= config.maxStepM) {
                distanceM += (stepM - wheelDistanceSinceFix).coerceAtLeast(0.0)
                updateElevation(fix.altitudeM, distanceM, stepM)
            }
            if (speedMps > maxSpeedMps) maxSpeedMps = speedMps
            if (speedMps > lapMaxSpeed) lapMaxSpeed = speedMps
            maybeAutoLap(elapsedMs, events)
        }

        // 自动暂停/恢复需要在 RECORDING 与 PAUSED 两种状态下都被驱动
        if (phase == RidePhase.RECORDING || (phase == RidePhase.PAUSED && autoPaused)) {
            updateAutoPause(speedMps, elapsedMs, events)
        }

        // 自动暂停期间仍用定位判断是否恢复，但不生成轨迹点。
        if (phase == RidePhase.RECORDING) lastSample = TrackSample(
            lat = fix.lat,
            lon = fix.lon,
            altitudeM = fix.altitudeM,
            speedMps = speedMps,
            bearingDeg = fix.bearingDeg,
            accuracyM = fix.accuracyM,
            wallMs = fix.wallMs,
            elapsedMs = elapsedMs,
        )

        wheelDistanceSinceFix = 0.0
        lastLat = fix.lat
        lastLon = fix.lon
        lastFixElapsedMs = elapsedMs
        return events
    }

    /** 每秒调用一次，推进移动时间、卡路里等由时间驱动的量。 */
    fun onTick(elapsedMs: Long): List<RecorderEvent> {
        if (phase != RidePhase.RECORDING && phase != RidePhase.PAUSED) return emptyList()
        val dt = (elapsedMs - lastTickMs).coerceIn(0L, 5_000L)
        lastTickMs = elapsedMs
        val events = mutableListOf<RecorderEvent>()
        if (phase == RidePhase.RECORDING) {
            movingMs += dt
            if (speedMps > 0.5) {
                caloriesKcal += Geo.metForSpeed(speedMps) * 3.5 * config.weightKg / 200.0 * (dt / 60_000.0)
            }
            maybeAutoLap(elapsedMs, events)
        }
        return events
    }

    /**
     * 速度/踏频传感器上报的速度。
     *
     * 关键用途：**手机 GPS 收不到信号时，靠轮速计照样能记录速度和距离**。
     * GPS 正在正常出点时不用它算距离（GPS 更准，也避免重复累加）。
     */
    fun onSensorSpeed(speedMps: Double, elapsedMs: Long): List<RecorderEvent> {
        if (phase != RidePhase.RECORDING && phase != RidePhase.PAUSED) return emptyList()
        if (!speedMps.isFinite() || speedMps !in 0.0..config.maxSpeedMps) return emptyList()
        if (phase == RidePhase.PAUSED && !autoPaused) return emptyList()

        val events = mutableListOf<RecorderEvent>()
        val now = elapsedMs
        val dtMs = if (lastSensorMs == 0L) 0L else (now - lastSensorMs).coerceIn(0L, 3_000L)
        lastSensorMs = now

        pushSpeed(speedMps)
        if (phase == RidePhase.RECORDING) {
            maxSpeedMps = maxOf(maxSpeedMps, speedMps)
            lapMaxSpeed = maxOf(lapMaxSpeed, speedMps)
        }

        // GPS 三秒内还有点在出，就说明定位正常，距离交给 GPS 算
        val gpsActive = lastFixElapsedMs > 0L && (now - lastFixElapsedMs) < GPS_PREFERRED_WINDOW_MS
        if (phase == RidePhase.RECORDING && !gpsActive && dtMs > 0L) {
            // 定位恢复时只补上尚未由轮速累计的位移。
            val wheelStep = speedMps * dtMs / 1000.0
            wheelDistanceSinceFix += wheelStep
            distanceM += wheelStep
            maybeAutoLap(now, events)
        }

        if (phase == RidePhase.RECORDING || (phase == RidePhase.PAUSED && autoPaused)) {
            updateAutoPause(speedMps, now, events)
        }
        return events
    }

    fun onSensorSpeedUnavailable(elapsedMs: Long) {
        if (lastSensorMs == 0L) return
        lastSensorMs = 0L
        if (lastFixElapsedMs == 0L || elapsedMs - lastFixElapsedMs >= GPS_PREFERRED_WINDOW_MS) {
            speedWindow.clear()
            speedMps = 0.0
            slowSinceMs = null
            fastSinceMs = null
        }
    }

    fun pause(elapsedMs: Long) {
        if (phase != RidePhase.RECORDING) return
        phase = RidePhase.PAUSED
        lastSensorMs = 0L
        resetElevationBaseline()
        autoPaused = false
        slowSinceMs = null
        fastSinceMs = null
        speedWindow.clear()
        speedMps = 0.0
        lastTickMs = elapsedMs
    }

    fun resume(elapsedMs: Long) {
        if (phase != RidePhase.PAUSED) return
        phase = RidePhase.RECORDING
        autoPaused = false
        slowSinceMs = null
        fastSinceMs = null
        lastTickMs = elapsedMs
        // 重新建立轨迹基线，暂停期间的位移不计入距离
        lastLat = Double.NaN
        lastLon = Double.NaN
        lastFixElapsedMs = 0L
    }

    fun newLap(elapsedMs: Long): LapRecord {
        val lap = LapRecord(
            index = lapIndex,
            distanceM = (distanceM - lapStartDistance).coerceAtLeast(0.0),
            durationMs = (elapsedMs - lapStartElapsed).coerceAtLeast(0L),
            avgSpeedMps = if (elapsedMs > lapStartElapsed) {
                (distanceM - lapStartDistance) / ((elapsedMs - lapStartElapsed) / 1000.0)
            } else 0.0,
            maxSpeedMps = lapMaxSpeed,
        )
        laps += lap
        lapStartDistance = distanceM
        lapStartElapsed = elapsedMs
        lapIndex += 1
        lapMaxSpeed = 0.0
        return lap
    }

    fun finish(elapsedMs: Long): RideResult {
        val result = resultForFinish(elapsedMs)
        if (phase != RidePhase.IDLE && phase != RidePhase.FINISHED) {
            laps.clear()
            laps += result.laps
            phase = RidePhase.FINISHED
        }
        return result
    }

    /** 准备最终结果，数据库提交失败时仍能重试，避免重复生成最后一圈。 */
    fun resultForFinish(elapsedMs: Long): RideResult {
        if (phase == RidePhase.IDLE) {
            return RideResult(0.0, 0L, 0L, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
        }
        val result = buildResult(elapsedMs)
        if (phase == RidePhase.FINISHED) return result
        val partial = distanceM - lapStartDistance
        if (partial > 1.0 || laps.isEmpty()) {
            val duration = (elapsedMs - lapStartElapsed).coerceAtLeast(0L)
            val lastLap = LapRecord(
                index = lapIndex,
                distanceM = partial.coerceAtLeast(0.0),
                durationMs = duration,
                avgSpeedMps = if (duration > 0) partial / (duration / 1000.0) else 0.0,
                maxSpeedMps = lapMaxSpeed,
            )
            return result.copy(laps = result.laps + lastLap)
        }
        return result
    }

    fun snapshot(elapsedMs: Long): RideSnapshot {
        val elapsed = if (phase == RidePhase.IDLE) 0L
        else rideElapsedMs(elapsedMs)
        return RideSnapshot(
            distanceM = distanceM,
            elapsedMs = elapsed,
            movingMs = movingMs,
            ascentM = ascentM,
            descentM = descentM,
            // 暂停时不显示速度：车没在骑，表盘上不应该有 39 km/h
            speedMps = if (phase == RidePhase.PAUSED) 0.0 else speedMps,
            maxSpeedMps = maxSpeedMps,
            avgSpeedMps = if (elapsed > 500L) distanceM / (elapsed / 1000.0) else 0.0,
            avgMovingSpeedMps = if (movingMs > 500L) distanceM / (movingMs / 1000.0) else 0.0,
            altitudeM = altSmoothed,
            gradePercent = currentGrade(),
            caloriesKcal = caloriesKcal,
            lapCount = lapIndex,
            lapDistanceM = distanceM - lapStartDistance,
        )
    }

    fun buildResult(elapsedMs: Long): RideResult {
        val elapsed = rideElapsedMs(elapsedMs)
        return RideResult(
            distanceM = distanceM,
            elapsedMs = elapsed,
            movingMs = movingMs,
            ascentM = ascentM,
            descentM = descentM,
            avgSpeedMps = if (elapsed > 0) distanceM / (elapsed / 1000.0) else 0.0,
            maxSpeedMps = maxSpeedMps,
            avgMovingSpeedMps = if (movingMs > 0) distanceM / (movingMs / 1000.0) else 0.0,
            caloriesKcal = caloriesKcal,
            laps = laps.toList(),
        )
    }

    // ── 内部 ────────────────────────────────────────────────────────────

    /** 按距离或时间自动切圈，两者都配了就以先到的为准。 */
    private fun maybeAutoLap(elapsedMs: Long, events: MutableList<RecorderEvent>) {
        val byDistance = config.autoLapEveryMeters > 0 &&
            distanceM - lapStartDistance >= config.autoLapEveryMeters
        val byTime = config.autoLapEveryMs > 0 &&
            elapsedMs - lapStartElapsed >= config.autoLapEveryMs
        if (byDistance || byTime) {
            newLap(elapsedMs)
            events += RecorderEvent.AUTO_LAP
        }
    }

    private fun pushSpeed(value: Double) {
        speedWindow.addLast(value)
        while (speedWindow.size > config.speedWindow) speedWindow.removeFirst()
        speedMps = speedWindow.average()
    }

    private fun updateAutoPause(speed: Double, elapsedMs: Long, events: MutableList<RecorderEvent>) {
        if (!config.autoPauseEnabled) return
        if (speed < config.autoPauseSpeedMps) {
            val since = slowSinceMs ?: elapsedMs.also { slowSinceMs = it }
            fastSinceMs = null
            if (phase == RidePhase.RECORDING && elapsedMs - since >= config.autoPauseDelayMs) {
                phase = RidePhase.PAUSED
                resetElevationBaseline()
                autoPaused = true
                slowSinceMs = null
                events += RecorderEvent.AUTO_PAUSED
            }
        } else if (speed > config.autoResumeSpeedMps) {
            val since = fastSinceMs ?: elapsedMs.also { fastSinceMs = it }
            slowSinceMs = null
            if (phase == RidePhase.PAUSED && autoPaused &&
                elapsedMs - since >= config.autoResumeDelayMs
            ) {
                phase = RidePhase.RECORDING
                autoPaused = false
                fastSinceMs = null
                lastTickMs = elapsedMs
                lastSensorMs = 0L
                lastLat = Double.NaN
                lastLon = Double.NaN
                events += RecorderEvent.AUTO_RESUMED
            }
        }
    }

    private fun resetElevationBaseline() {
        elevation.reset()
        altSmoothed = Double.NaN
        gradeWindow.clear()
    }

    private fun updateElevation(altitude: Double, distance: Double, stepM: Double) {
        if (!altitude.isFinite() || altitude == 0.0) return
        altSmoothed = if (altSmoothed.isNaN()) altitude
        else altSmoothed + 0.25 * (altitude - altSmoothed)
        val change = elevation.add(altitude, stepM)
        if (change > 0) ascentM += change else descentM -= change

        gradeWindow.addLast(doubleArrayOf(distance, altSmoothed))
        while (gradeWindow.size > 1 &&
            distance - gradeWindow.first()[0] > config.gradeWindowM
        ) {
            gradeWindow.removeFirst()
        }
    }

    private fun currentGrade(): Double {
        if (gradeWindow.size < 2) return 0.0
        val first = gradeWindow.first()
        val last = gradeWindow.last()
        val dd = last[0] - first[0]
        if (dd < 10.0) return 0.0
        return ((last[1] - first[1]) / dd * 100.0).coerceIn(-30.0, 30.0)
    }

    companion object {
        /** GPS 在这个时间窗内还有新点，就不使用传感器积分距离（避免重复累加） */
        private const val GPS_PREFERRED_WINDOW_MS = 3_000L
    }
}
