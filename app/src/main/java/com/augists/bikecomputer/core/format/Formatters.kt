package com.augists.bikecomputer.core.format

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 所有展示用的格式化都收在这里，保证全 app 风格一致。 */
object Formatters {

    /** 时长：不足一小时显示 M:SS，否则 H:MM:SS。 */
    fun duration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** 距离，默认公里，两位小数。 */
    fun distance(meters: Double, imperial: Boolean = false): String {
        if (!meters.isFinite() || meters < 0) return "0.00"
        return if (imperial) String.format(Locale.US, "%.2f", meters / 1609.344)
        else String.format(Locale.US, "%.2f", meters / 1000.0)
    }

    /** 速度，默认 km/h，一位小数。 */
    fun speed(metersPerSecond: Double, imperial: Boolean = false): String {
        if (!metersPerSecond.isFinite() || metersPerSecond < 0) return "0.0"
        return if (imperial) String.format(Locale.US, "%.1f", metersPerSecond * 2.236936)
        else String.format(Locale.US, "%.1f", metersPerSecond * 3.6)
    }

    /** 海拔 / 爬升，取整米。 */
    fun elevation(meters: Double, imperial: Boolean = false): String {
        if (!meters.isFinite()) return "--"
        return if (imperial) String.format(Locale.US, "%d", (meters * 3.28084).toInt())
        else String.format(Locale.US, "%d", meters.toInt())
    }

    /** 坡度百分比。 */
    fun grade(percent: Double): String {
        if (!percent.isFinite()) return "0.0"
        return String.format(Locale.US, "%.1f", percent)
    }

    fun calories(kcal: Double): String {
        if (!kcal.isFinite() || kcal < 0) return "0"
        return String.format(Locale.US, "%d", kcal.toInt())
    }

    fun distanceUnit(imperial: Boolean): String = if (imperial) "mi" else "km"

    fun speedUnit(imperial: Boolean): String = if (imperial) "mph" else "km/h"

    fun elevationUnit(imperial: Boolean): String = if (imperial) "ft" else "m"

    fun rideTitle(startedAtMs: Long): String =
        SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()).format(Date(startedAtMs))

    fun rideSubtitle(startedAtMs: Long): String =
        SimpleDateFormat("yyyy年M月d日 EEEE HH:mm", Locale.getDefault())
            .format(Date(startedAtMs))

    fun shortDate(startedAtMs: Long): String =
        SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(startedAtMs))
}
