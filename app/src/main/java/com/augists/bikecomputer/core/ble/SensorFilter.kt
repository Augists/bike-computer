package com.augists.bikecomputer.core.ble

/**
 * 扫描结果的过滤规则。
 *
 * 部分播发端的广告包没有服务 UUID，仍可按设备名或“显示全部”找到。
 * 设备是否支持标准服务由连接后的 GATT 服务发现确认。
 */
object SensorFilter {

    /** 名字里出现这些关键词，就认为可能是心率设备（含 Apple Watch） */
    private val NAME_HINTS = listOf(
        "watch", "apple", "hr-", "hr_", "heart", "pulse", "心率", "polar", "garmin",
        "wahoo", "coospo", "magene", "igpsport", "bryton", "sigma", "tickr",
    )

    /**
     * @param name 广播里的设备名，可能为空
     * @param hasCsc 广播是否声明了速度/踏频服务
     * @param hasHr 广播是否声明了心率服务
     * @param includeAll 用户是否打开了"显示全部设备"
     */
    fun shouldShow(
        name: String?,
        hasCsc: Boolean,
        hasHr: Boolean,
        includeAll: Boolean,
    ): Boolean {
        if (hasCsc || hasHr) return true
        if (includeAll) return true
        val lower = name?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        return NAME_HINTS.any { lower.contains(it) }
    }

    /** 用于给疑似手表显示播发兼容提示。 */
    fun isAppleWatch(name: String?): Boolean {
        val lower = name?.lowercase().orEmpty()
        return lower.contains("apple") || lower.contains("watch")
    }
}
