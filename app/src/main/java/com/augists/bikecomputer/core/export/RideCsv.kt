package com.augists.bikecomputer.core.export

import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.format.Formatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 骑行汇总 CSV。
 *
 * 备份不只要轨迹：一整张表能直接丢进 Excel 看累计里程、月度对比，
 * 这也是"数据只存在本机"时用户唯一能自己留底的东西。
 *
 * 纯字符串生成，方便单元测试。
 */
object RideCsv {

    private const val HEADER =
        "开始时间,名称,距离(km),移动时间,总时间,爬升(m),均速(km/h),最大速度(km/h),消耗(kcal),轨迹点数"

    fun build(rows: List<Row>): String {
        val sb = StringBuilder()
        sb.append(HEADER).append("\r\n")
        for (row in rows) {
            val ride = row.ride
            sb.append(escape(formatTime(ride.startedAtMs))).append(',')
            sb.append(escape(ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) })).append(',')
            sb.append(formatDouble(ride.distanceM / 1000.0)).append(',')
            sb.append(Formatters.duration(ride.movingMs)).append(',')
            sb.append(Formatters.duration(ride.elapsedMs)).append(',')
            sb.append(formatDouble(ride.ascentM)).append(',')
            sb.append(formatDouble(ride.avgMovingSpeedMps * 3.6)).append(',')
            sb.append(formatDouble(ride.maxSpeedMps * 3.6)).append(',')
            sb.append(formatDouble(ride.caloriesKcal)).append(',')
            sb.append(row.pointCount).append("\r\n")
        }
        return sb.toString()
    }

    /** 一行汇总：骑行本身 + 轨迹点数量 */
    data class Row(val ride: RideEntity, val pointCount: Int)

    private fun formatTime(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    private fun formatDouble(value: Double): String =
        if (!value.isFinite()) "0" else String.format(Locale.US, "%.1f", value)

    /** CSV 字段里出现逗号/引号/换行时用双引号包起来 */
    private fun escape(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
