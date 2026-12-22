package com.augists.bikecomputer.core.location

import kotlin.math.pow

/**
 * 气压计 + GPS 海拔融合算法（纯数学实现，零 Android 依赖，可单元测试）。
 *
 * 原理：
 * - GPS 海拔短时抖动通常在 ±15~30 米，容易造成爬升虚高与坡度乱跳；
 * - 气压计短时相对分辨率可达 0.2 米，但会随天气气压缓慢漂移；
 * - 本模块用国际标准大气压公式将气压 (hPa) 转为气压海拔，并在收到高精度 GPS 定位
 *   （accuracy <= 20m 且海拔非 0）时，以极慢的一阶滤波校准海平面参考气压偏移量，
 *   兼得「短时高精度爬升」与「长时无天气漂移」。
 */
class BarometerAltimeter(
    private val calibrationAlpha: Double = 0.04,
    private val maxGpsAccuracyM: Float = 20f,
) {
    private var lastRawBaroAltM: Double = Double.NaN
    private var offsetM: Double = Double.NaN
    private var lastPressureHpa: Double = Double.NaN

    val hasPressure: Boolean get() = lastRawBaroAltM.isFinite()
    val currentPressureHpa: Double get() = lastPressureHpa
    val isCalibrated: Boolean get() = lastRawBaroAltM.isFinite() && offsetM.isFinite()

    fun reset() {
        lastRawBaroAltM = Double.NaN
        offsetM = Double.NaN
        lastPressureHpa = Double.NaN
    }

    /** 收到一次气压读数（单位 hPa / mbar），合理区间 300..1100 hPa。 */
    fun onPressureHpa(pressureHpa: Double) {
        if (!pressureHpa.isFinite() || pressureHpa !in 300.0..1100.0) return
        lastPressureHpa = pressureHpa
        val raw = pressureToAltitudeM(pressureHpa)
        lastRawBaroAltM = if (lastRawBaroAltM.isNaN()) {
            raw
        } else {
            // 轻微平滑传感器高频抖动，同时保留 <1s 响应速度
            lastRawBaroAltM + 0.35 * (raw - lastRawBaroAltM)
        }
    }

    /**
     * 结合 GPS 海拔与精度，返回融合后的最佳海拔。
     * - 若设备无气压计读数，原样返回 GPS 海拔；
     * - 若有气压读数但尚未完成首次 GPS 校准，使用高精度 GPS 立即对齐基准；
     * - 校准完成后返回 `baroAlt + offset`，同时用高精度 GPS 缓慢修正偏移防止天气漂移。
     */
    fun fuseWithGps(gpsAltitudeM: Double, gpsAccuracyM: Float): Double {
        if (!lastRawBaroAltM.isFinite()) return gpsAltitudeM
        val gpsReliable = gpsAltitudeM.isFinite() &&
            gpsAltitudeM != 0.0 &&
            gpsAccuracyM > 0f &&
            gpsAccuracyM <= maxGpsAccuracyM

        if (gpsReliable) {
            val targetOffset = gpsAltitudeM - lastRawBaroAltM
            offsetM = if (offsetM.isNaN()) {
                targetOffset
            } else {
                offsetM + calibrationAlpha * (targetOffset - offsetM)
            }
        }
        return if (offsetM.isFinite()) lastRawBaroAltM + offsetM else gpsAltitudeM
    }

    companion object {
        private const val STANDARD_SEA_LEVEL_HPA = 1013.25

        /** 国际标准大气压-高度换算公式（米）。 */
        fun pressureToAltitudeM(pressureHpa: Double): Double =
            44330.0 * (1.0 - (pressureHpa / STANDARD_SEA_LEVEL_HPA).pow(0.19029495))
    }
}
