package com.augists.bikecomputer.core.model

/** 骑行状态机的状态。 */
enum class RidePhase {
    IDLE,
    ACQUIRING,
    RECORDING,
    PAUSED,
    FINISHED,
}

/** 一次定位结果，已从 android.location.Location 解耦，方便单元测试。 */
data class LocationFix(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Double,
    val bearingDeg: Float,
    val accuracyM: Float,
    val hasSpeed: Boolean,
    val wallMs: Long,
)

/** GNSS 信号状态，用于表盘上的 "信号格"。 */
data class GpsStatus(
    val satellites: Int = 0,
    val usedInFix: Int = 0,
    val bestAccuracyM: Float = -1f,
    val hasFix: Boolean = false,
) {
    /** 0..4 格 */
    val bars: Int
        get() = when {
            !hasFix -> 0
            usedInFix >= 8 -> 4
            usedInFix >= 6 -> 3
            usedInFix >= 4 -> 2
            else -> 1
        }
}

/** 写入数据库的轨迹点。 */
data class TrackSample(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Double,
    val bearingDeg: Float,
    val accuracyM: Float,
    val wallMs: Long,
    val elapsedMs: Long,
)

/** 一圈的汇总。 */
data class LapRecord(
    val index: Int,
    val distanceM: Double,
    val durationMs: Long,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
)

/** 表盘渲染用的一次快照，UI 只依赖这个结构。 */
data class RideSnapshot(
    val distanceM: Double = 0.0,
    val elapsedMs: Long = 0L,
    val movingMs: Long = 0L,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val speedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val avgSpeedMps: Double = 0.0,
    val avgMovingSpeedMps: Double = 0.0,
    val altitudeM: Double = Double.NaN,
    val gradePercent: Double = 0.0,
    val caloriesKcal: Double = 0.0,
    val lapCount: Int = 1,
    val lapDistanceM: Double = 0.0,
) {
    val speedKmh: Double get() = speedMps * 3.6
    val avgSpeedKmh: Double get() = avgSpeedMps * 3.6
    val avgMovingSpeedKmh: Double get() = avgMovingSpeedMps * 3.6
    val maxSpeedKmh: Double get() = maxSpeedMps * 3.6
}

/** 结束骑行时的结果，用于落库。 */
data class RideResult(
    val distanceM: Double,
    val elapsedMs: Long,
    val movingMs: Long,
    val ascentM: Double,
    val descentM: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val avgMovingSpeedMps: Double,
    val caloriesKcal: Double,
    val laps: List<LapRecord>,
)
