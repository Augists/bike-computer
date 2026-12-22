package com.augists.bikecomputer.core.format

import com.augists.bikecomputer.core.data.TrackPointEntity

/**
 * 心率 5 区间分析（基于用户最大心率百分比，纯函数可单测）：
 * - Z1 热身恢复：< 60%
 * - Z2 耐力燃脂：60% ~ 70%
 * - Z3 有氧强化：70% ~ 80%
 * - Z4 乳酸阈值：80% ~ 90%
 * - Z5 无氧极限：>= 90%
 */
data class HeartRateZoneStat(
    val zone: Int,
    val name: String,
    val rangeLabel: String,
    val count: Int,
    val fraction: Float,
)

object HeartRateZones {

    const val DEFAULT_MAX_HR = 190

    fun analyze(
        points: List<TrackPointEntity>,
        maxHrBpm: Int = DEFAULT_MAX_HR,
    ): List<HeartRateZoneStat> {
        val valid = points.mapNotNull { it.hrBpm.takeIf { bpm -> bpm in 35..240 } }
        if (valid.isEmpty()) return emptyList()

        val maxHr = maxHrBpm.coerceIn(130, 220)
        val z1Upper = (maxHr * 0.60).toInt()
        val z2Upper = (maxHr * 0.70).toInt()
        val z3Upper = (maxHr * 0.80).toInt()
        val z4Upper = (maxHr * 0.90).toInt()

        val counts = IntArray(5)
        for (bpm in valid) {
            val idx = when {
                bpm < z1Upper -> 0
                bpm < z2Upper -> 1
                bpm < z3Upper -> 2
                bpm < z4Upper -> 3
                else -> 4
            }
            counts[idx]++
        }
        val total = valid.size.toFloat()
        return listOf(
            HeartRateZoneStat(1, "Z1 恢复", "<$z1Upper", counts[0], counts[0] / total),
            HeartRateZoneStat(2, "Z2 燃脂", "$z1Upper-${z2Upper - 1}", counts[1], counts[1] / total),
            HeartRateZoneStat(3, "Z3 有氧", "$z2Upper-${z3Upper - 1}", counts[2], counts[2] / total),
            HeartRateZoneStat(4, "Z4 阈值", "$z3Upper-${z4Upper - 1}", counts[3], counts[3] / total),
            HeartRateZoneStat(5, "Z5 极限", "≥$z4Upper", counts[4], counts[4] / total),
        )
    }
}
