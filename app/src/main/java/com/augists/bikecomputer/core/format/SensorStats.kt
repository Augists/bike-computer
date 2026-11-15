package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.TrackPointEntity

/**
 * 从轨迹点里汇总心率/踏频。
 *
 * 只统计有值（>0）的点：传感器可能中途才连上，或者中途掉线，
 * 把 0 算进去会把平均值拉得没法看。
 *
 * 纯逻辑，方便单元测试。
 */
object SensorStats {

    data class Summary(
        val avgHeartRate: Int = 0,
        val maxHeartRate: Int = 0,
        val avgCadence: Int = 0,
        val maxCadence: Int = 0,
        val hasHeartRate: Boolean = false,
        val hasCadence: Boolean = false,
    )

    fun summarize(points: List<TrackPointEntity>): Summary {
        val hr = points.mapNotNull { it.hrBpm.takeIf { bpm -> bpm > 0 } }
        val cad = points.mapNotNull { it.cadenceRpm.takeIf { rpm -> rpm > 0 } }
        return Summary(
            avgHeartRate = if (hr.isEmpty()) 0 else Math.round(hr.average()).toInt(),
            maxHeartRate = hr.maxOrNull() ?: 0,
            avgCadence = if (cad.isEmpty()) 0 else Math.round(cad.average()).toInt(),
            maxCadence = cad.maxOrNull() ?: 0,
            hasHeartRate = hr.isNotEmpty(),
            hasCadence = cad.isNotEmpty(),
        )
    }
}
