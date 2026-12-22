package com.augists.bikecomputer.core.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "rides")
data class RideEntity(
    @PrimaryKey val id: String,
    val startedAtMs: Long,
    /** 0 表示仍在进行中 / 意外中断，启动时会做恢复处理 */
    val endedAtMs: Long = 0L,
    val distanceM: Double = 0.0,
    val movingMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val avgSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val avgMovingSpeedMps: Double = 0.0,
    val caloriesKcal: Double = 0.0,
    val name: String = "",
    val finished: Boolean = false,
    @ColumnInfo(defaultValue = "0") val checkpointAtMs: Long = 0L,
    @ColumnInfo(defaultValue = "0") val checkpointLapMaxSpeedMps: Double = 0.0,
)

@Entity(
    tableName = "track_points",
    primaryKeys = ["rideId", "seq"],
    indices = [Index("rideId")],
)
data class TrackPointEntity(
    val rideId: String,
    val seq: Int,
    val wallMs: Long,
    val elapsedMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Double,
    val bearingDeg: Float,
    val accuracyM: Float,
    /** 心率（bpm），0 表示当次没连心率带 */
    val hrBpm: Int = 0,
    /** 踏频（rpm），0 表示当次没连踏频计 */
    val cadenceRpm: Int = 0,
    @ColumnInfo(defaultValue = "0") val startsSegment: Boolean = false,
)

@Entity(
    tableName = "laps",
    primaryKeys = ["rideId", "lapIndex"],
)
data class LapEntity(
    val rideId: String,
    val lapIndex: Int,
    val distanceM: Double,
    val durationMs: Long,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
)

/** 导入的 GPX 路线。点数据用二进制存储，见 RouteCodec。 */
@Entity(tableName = "routes")
data class RouteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val totalDistanceM: Double,
    val totalAscentM: Double,
    val createdAtMs: Long,
    val pointsBlob: ByteArray,
    /** 当前是否被选为"跟随的路线"，同一时间最多一条为 true */
    val active: Boolean = false,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is RouteEntity && other.id == id &&
            other.name == name && other.active == active && other.createdAtMs == createdAtMs &&
            other.totalDistanceM.compareTo(totalDistanceM) == 0 &&
            other.totalAscentM.compareTo(totalAscentM) == 0 &&
            other.pointsBlob.contentEquals(pointsBlob))

    override fun hashCode(): Int = id.hashCode()
}
