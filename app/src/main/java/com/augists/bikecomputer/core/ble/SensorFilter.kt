package com.augists.bikecomputer.core.ble

/**
 * 扫描结果的过滤规则。
 *
 * 之前的实现只在广播包里带 CSC/心率服务 UUID 时才显示设备——
 * 这会把 **Apple Watch 挡在门外**：手表广播心率时不保证把 0x180D 放进广播包，
 * 通常是连上之后才能发现服务。
 *
 * 所以这里改成：有服务 UUID 的照收；名字像手表/心率带的也收；
 * 用户手动打开"显示全部设备"时全都收。连上以后再用服务发现做最终判定。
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

    /** 判断是否像 Apple Watch，界面上要额外提示"先在手表上开广播" */
    fun isAppleWatch(name: String?): Boolean {
        val lower = name?.lowercase().orEmpty()
        return lower.contains("apple") || lower.contains("watch")
    }
}
