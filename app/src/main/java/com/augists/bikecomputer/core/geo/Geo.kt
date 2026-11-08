package com.augists.bikecomputer.core.geo

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 与骑行相关的几何计算，纯函数，可直接单元测试。 */
object Geo {

    private const val EARTH_RADIUS_M = 6371008.8

    /** Haversine 距离，单位米。 */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** 从 a 指向 b 的方位角（0..360，正北为 0）。 */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** 两个方位角之间的最小夹角（0..180）。 */
    fun angleDeltaDegrees(a: Double, b: Double): Double {
        val d = Math.abs(((a - b) % 360.0 + 360.0) % 360.0)
        return if (d > 180.0) 360.0 - d else d
    }

    /**
     * 按速度取 MET（代谢当量），用于无功率计时的卡路里估算。
     * 数据参考 Compendium of Physical Activities 的自行车骑行条目。
     */
    fun metForSpeed(speedMps: Double): Double {
        val kmh = speedMps * 3.6
        return when {
            kmh < 16.0 -> 4.0
            kmh < 19.0 -> 6.0
            kmh < 22.0 -> 8.0
            kmh < 25.0 -> 10.0
            kmh < 30.0 -> 12.0
            kmh < 35.0 -> 14.0
            else -> 16.0
        }
    }
}
