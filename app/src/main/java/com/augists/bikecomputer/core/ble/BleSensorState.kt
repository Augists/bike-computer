package com.augists.bikecomputer.core.ble

enum class BleConnectionPhase { IDLE, CONNECTING, SUBSCRIBING, SUBSCRIBED }

data class BleSensorState(
    val supported: Boolean = true,
    val scanning: Boolean = false,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val phase: BleConnectionPhase = BleConnectionPhase.IDLE,
    val cscReady: Boolean = false,
    val hrReady: Boolean = false,
    val speedMps: Double? = null,
    val cadenceRpm: Int? = null,
    val heartRateBpm: Int? = null,
    val speedUpdatedAtMs: Long? = null,
    val cadenceUpdatedAtMs: Long? = null,
    val heartRateUpdatedAtMs: Long? = null,
    val lastError: String? = null,
) {
    val connected: Boolean
        get() = phase == BleConnectionPhase.SUBSCRIBING || phase == BleConnectionPhase.SUBSCRIBED
    val hasLiveData: Boolean
        get() = speedMps != null || cadenceRpm != null || heartRateBpm != null
    val hadData: Boolean
        get() = speedUpdatedAtMs != null || cadenceUpdatedAtMs != null || heartRateUpdatedAtMs != null

    fun freshReadings(nowElapsedMs: Long): BleSensorState = copy(
        speedMps = speedMps.takeIf { isFresh(speedUpdatedAtMs, nowElapsedMs, MOTION_TIMEOUT_MS) },
        cadenceRpm = cadenceRpm.takeIf { isFresh(cadenceUpdatedAtMs, nowElapsedMs, MOTION_TIMEOUT_MS) },
        heartRateBpm = heartRateBpm.takeIf { isFresh(heartRateUpdatedAtMs, nowElapsedMs, HEART_RATE_TIMEOUT_MS) },
    )

    internal fun nextReadingExpiryMs(): Long? = listOfNotNull(
        speedUpdatedAtMs?.takeIf { speedMps != null }?.plus(MOTION_TIMEOUT_MS),
        cadenceUpdatedAtMs?.takeIf { cadenceRpm != null }?.plus(MOTION_TIMEOUT_MS),
        heartRateUpdatedAtMs?.takeIf { heartRateBpm != null }?.plus(HEART_RATE_TIMEOUT_MS),
    ).minOrNull()

    private fun isFresh(updatedAt: Long?, now: Long, timeout: Long): Boolean =
        updatedAt != null && now - updatedAt in 0 until timeout

    private companion object {
        const val MOTION_TIMEOUT_MS = 5_000L
        // 手表心率播发可以低于 1 Hz，允许跨过一次缺失的更新。
        const val HEART_RATE_TIMEOUT_MS = 12_000L
    }
}
