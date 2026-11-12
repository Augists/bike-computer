package com.augists.bikecomputer.core.nav

/**
 * 决定"什么时候该重新规划路线"。
 *
 * 单纯用"偏离超过阈值"触发太灵敏：GPS 抖一下、路口绕个弯都会误判，
 * 频繁请求路径规划既费流量又会让提示音不停打断骑行。
 *
 * 两条保护：
 *  1. 必须**持续**偏离一段时间才触发（sustainMs）
 *  2. 触发后进入冷却期（cooldownMs），期间不再重复触发
 */
class RerouteDecider(
    private val offRouteThresholdM: Double = 60.0,
    private val sustainMs: Long = 10_000L,
    private val cooldownMs: Long = 30_000L,
) {

    private var offRouteSinceMs: Long? = null
    private var lastTriggeredAtMs: Long = Long.MIN_VALUE / 2

    /**
     * @param offRouteM 当前偏离路线的垂直距离
     * @param nowMs 单调时钟（elapsedRealtime）
     * @return true 表示现在应该发起一次重新规划
     */
    fun shouldReroute(offRouteM: Double, nowMs: Long): Boolean {
        if (offRouteM <= offRouteThresholdM) {
            offRouteSinceMs = null
            return false
        }

        val since = offRouteSinceMs ?: nowMs.also { offRouteSinceMs = it }
        if (nowMs - since < sustainMs) return false
        if (nowMs - lastTriggeredAtMs < cooldownMs) return false

        lastTriggeredAtMs = nowMs
        offRouteSinceMs = null
        return true
    }

    fun reset() {
        offRouteSinceMs = null
        lastTriggeredAtMs = Long.MIN_VALUE / 2
    }
}
