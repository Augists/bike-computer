package com.augists.bikecomputer.core.recorder

import kotlin.math.exp

/** 返回本次确认的有符号高差。分段时只清空基线，累计量由记录器保留。 */
internal class ElevationTracker(private val thresholdM: Double) {
    private val recent = ArrayDeque<Double>()
    private var firstStage = Double.NaN
    private var filtered = Double.NaN
    private var extreme = Double.NaN
    private var direction = 0

    fun reset() {
        recent.clear()
        extreme = Double.NaN
        direction = 0
    }

    fun add(altitudeM: Double, stepM: Double): Double {
        if (!altitudeM.isFinite() || altitudeM == 0.0 || !stepM.isFinite() || stepM <= 0) return 0.0
        recent.addLast(altitudeM)
        if (recent.size < 5) return 0.0
        val median = recent.sorted()[2]
        recent.removeFirst()
        if (extreme.isNaN()) {
            firstStage = median
            filtered = median
            extreme = median
            return 0.0
        }

        // 两级距离低通，避免慢骑或高频定位时同一小段路的噪声被反复累计。
        val weight = 1 - exp(-stepM / 45.0)
        firstStage += weight * (median - firstStage)
        filtered += weight * (firstStage - filtered)

        // 确认坡向后持续跟踪峰谷，反向超过阈值才换向，保留缓坡的零头。
        val delta = filtered - extreme
        if (delta >= thresholdM) direction = 1
        if (delta <= -thresholdM) direction = -1
        if (direction * delta <= 0) return 0.0
        extreme = filtered
        return delta
    }
}
