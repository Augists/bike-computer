package com.augists.bikecomputer.core.model

import com.augists.bikecomputer.core.ble.BleSensorState
import com.augists.bikecomputer.core.format.Formatters

/**
 * 主表盘可配置的指标字段。
 *
 * 默认 4 格为 [DISTANCE, ELAPSED_TIME, AVG_MOVING_SPEED, ASCENT]，
 * 兼顾经典码表直觉与端到端脚本断言兼容；用户可在设置页自由替换为任意 2 或 4 项。
 */
enum class HudField(val key: String, val label: String) {
    DISTANCE("distance", "距离"),
    ELAPSED_TIME("elapsed", "时间"),
    MOVING_TIME("moving", "移动时间"),
    AVG_MOVING_SPEED("avg_moving", "均速"),
    AVG_SPEED("avg_total", "总均速"),
    MAX_SPEED("max_speed", "最大速度"),
    ASCENT("ascent", "累计爬升"),
    DESCENT("descent", "累计下降"),
    ALTITUDE("altitude", "海拔"),
    GRADE("grade", "坡度"),
    CALORIES("calories", "卡路里"),
    LAP_DISTANCE("lap_dist", "本圈距离"),
    LAP_COUNT("lap_count", "当前圈数"),
    HEART_RATE("hr", "心率"),
    CADENCE("cadence", "踏频"),
    ;

    data class DisplayValue(val value: String, val unit: String = "")

    fun format(
        snapshot: RideSnapshot,
        sensors: BleSensorState,
        imperial: Boolean,
    ): DisplayValue = when (this) {
        DISTANCE -> DisplayValue(
            Formatters.distance(snapshot.distanceM, imperial),
            Formatters.distanceUnit(imperial),
        )
        ELAPSED_TIME -> DisplayValue(Formatters.duration(snapshot.elapsedMs))
        MOVING_TIME -> DisplayValue(Formatters.duration(snapshot.movingMs))
        AVG_MOVING_SPEED -> DisplayValue(
            Formatters.speed(snapshot.avgMovingSpeedMps, imperial),
            Formatters.speedUnit(imperial),
        )
        AVG_SPEED -> DisplayValue(
            Formatters.speed(snapshot.avgSpeedMps, imperial),
            Formatters.speedUnit(imperial),
        )
        MAX_SPEED -> DisplayValue(
            Formatters.speed(snapshot.maxSpeedMps, imperial),
            Formatters.speedUnit(imperial),
        )
        ASCENT -> DisplayValue(
            Formatters.elevation(snapshot.ascentM, imperial),
            Formatters.elevationUnit(imperial),
        )
        DESCENT -> DisplayValue(
            Formatters.elevation(snapshot.descentM, imperial),
            Formatters.elevationUnit(imperial),
        )
        ALTITUDE -> DisplayValue(
            Formatters.elevation(snapshot.altitudeM, imperial),
            Formatters.elevationUnit(imperial),
        )
        GRADE -> DisplayValue(Formatters.grade(snapshot.gradePercent))
        CALORIES -> DisplayValue(Formatters.calories(snapshot.caloriesKcal), "kcal")
        LAP_DISTANCE -> DisplayValue(
            Formatters.distance(snapshot.lapDistanceM, imperial),
            Formatters.distanceUnit(imperial),
        )
        LAP_COUNT -> DisplayValue(snapshot.lapCount.toString(), "圈")
        HEART_RATE -> DisplayValue(sensors.heartRateBpm?.toString() ?: "—", "bpm")
        CADENCE -> DisplayValue(sensors.cadenceRpm?.toString() ?: "—", "rpm")
    }

    companion object {
        val DEFAULTS: List<HudField> = listOf(DISTANCE, ELAPSED_TIME, AVG_MOVING_SPEED, ASCENT)

        fun encode(fields: List<HudField>): String =
            normalize(fields).joinToString(",") { it.key }

        fun decode(raw: String?): List<HudField> {
            if (raw.isNullOrBlank()) return DEFAULTS
            val parsed = raw.split(",").mapNotNull { token ->
                entries.firstOrNull { it.key == token.trim() }
            }
            return normalize(parsed)
        }

        private fun normalize(fields: List<HudField>): List<HudField> {
            val out = fields.take(4).toMutableList()
            for (fallback in DEFAULTS) {
                if (out.size >= 4) break
                if (fallback !in out) out += fallback
            }
            while (out.size < 4) out += DEFAULTS[out.size]
            return out
        }
    }
}
