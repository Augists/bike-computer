package com.augists.bikecomputer.core.recorder

/** 记录器的可调参数，集中在配置对象里，便于测试和后续设置页扩展。 */
data class RideConfig(
    val weightKg: Double = 70.0,
    val wheelCircumferenceMm: Int = 2110,
    /** 自动暂停开关 */
    val autoPauseEnabled: Boolean = true,
    /** 低于该速度视为"慢"，单位 m/s（3 km/h） */
    val autoPauseSpeedMps: Double = 0.83,
    /** 持续慢多久后自动暂停 */
    val autoPauseDelayMs: Long = 5_000L,
    /** 高于该速度视为"动起来"，单位 m/s（5 km/h） */
    val autoResumeSpeedMps: Double = 1.39,
    /** 持续动多久后自动恢复 */
    val autoResumeDelayMs: Long = 3_000L,
    /** 速度上限，超过视为 GPS 尖刺并丢弃（100 km/h） */
    val maxSpeedMps: Double = 27.78,
    /** 定位精度差于该值直接丢弃 */
    val minAccuracyM: Float = 20f,
    /** 单步距离超过该值视为跳变（200 m） */
    val maxStepM: Double = 200.0,
    /** 单步距离低于该值不累计（防静止漂移） */
    val minStepM: Double = 0.5,
    /** 速度平滑窗口（采样数） */
    val speedWindow: Int = 3,
    /** 海拔变化超过该值才计入爬升/下降 */
    val ascentThresholdM: Double = 6.0,
    /** 计算坡度用的距离窗口 */
    val gradeWindowM: Double = 100.0,
    /** 自动计圈：每多少米切一圈，0 表示关闭 */
    val autoLapEveryMeters: Double = 0.0,
    /** 自动计圈：每多少毫秒切一圈，0 表示关闭 */
    val autoLapEveryMs: Long = 0L,
)
