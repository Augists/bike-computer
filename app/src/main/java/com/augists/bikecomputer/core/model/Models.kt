package com.augists.bikecomputer.core.model

/** 骑行状态机的状态。 */
enum class RidePhase {
    IDLE,
    ACQUIRING,
    RECORDING,
    PAUSED,
    FINISHED,
}

/** 一次定位结果，已从 android.location.Location 解耦，方便单元测试。 */
data class LocationFix(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Double,
    val bearingDeg: Float,
    val accuracyM: Float,
    val hasSpeed: Boolean,
    val wallMs: Long,
    /**
     * 粗略定位（融合/网络定位，几十米精度）。
     *
     * 只能用来在地图上标个大概位置，不能进骑行轨迹：
     * 它的抖动会让速度和距离全乱。
     */
    val isCoarse: Boolean = false,
)

/**
 * 定位的整体可用状态。
 *
 * 之前 UI 只有"定位中"和"GPS 已就绪"两种显示，
 * 没权限、系统定位关掉、信号丢失全都被显示成"定位中"，
 * 用户完全不知道该怎么办。这个枚举就是为了让每种情况都能说清楚。
 */
enum class GpsUiState {
    /** 没有定位权限（或只给了"大致位置"） */
    NO_PERMISSION,

    /** 系统定位开关关闭 / 定位服务不可用 */
    LOCATION_DISABLED,

    /** 有权限、服务可用，但还没拿到定位点 */
    SEARCHING,

    /** 已经拿到定位 */
    FIXED,

    /**
     * 只有"粗略位置"（融合/网络定位，几十米精度），GPS 还在等。
     *
     * 高德这类导航在室内靠的就是这个：能在地图上标出大致位置，
     * 但用来算速度和轨迹不行，所以骑行记录仍然等 FIXED。
     */
    COARSE,

    /** 曾经有定位，但已经很长时间没有更新（进隧道、信号丢失） */
    STALE,
}

/** GNSS 信号状态，用于表盘上的 "信号格"。 */
data class GpsStatus(
    val satellites: Int = 0,
    val usedInFix: Int = 0,
    val bestAccuracyM: Float = -1f,
    val hasFix: Boolean = false,
    /** 是否已授予精确定位权限 */
    val permissionGranted: Boolean = false,
    /** 系统定位服务是否可用 */
    val providerEnabled: Boolean = false,
    /** 最近一次拿到定位的墙钟时间，0 表示从未拿到 */
    val lastFixWallMs: Long = 0L,
    /** 判定 STALE 用的当前时间 */
    val nowWallMs: Long = 0L,
    /**
     * 可见卫星里最强的信号强度（dB-Hz），0 表示没有可用信号。
     *
     * 这是判断"搜不到星"到底是环境问题还是硬件问题的关键：
     * 室外空地上正常能到 30 以上；室内靠窗 20～30；全 0 说明根本没收到信号。
     */
    val bestCn0DbHz: Float = 0f,
    /**
     * 连续多久一颗卫星信号都没收到（毫秒）。
     *
     * 有信号但还没算出位置，是"再等等"；长时间 0 信号，就是"这里收不到"，
     * 界面必须敢这么告诉用户，而不是无限"正在搜星"。
     */
    val noSignalForMs: Long = 0L,
    /** 是否拿到了"粗略位置"（融合/网络定位，精度差，不能用来记录轨迹） */
    val hasCoarseFix: Boolean = false,
) {
    /** 0..4 格 */
    val bars: Int
        get() = when {
            !hasFix -> 0
            usedInFix >= 8 -> 4
            usedInFix >= 6 -> 3
            usedInFix >= 4 -> 2
            else -> 1
        }

    val state: GpsUiState
        get() = when {
            !permissionGranted -> GpsUiState.NO_PERMISSION
            !providerEnabled -> GpsUiState.LOCATION_DISABLED
            hasFix && nowWallMs - lastFixWallMs > STALE_AFTER_MS -> GpsUiState.STALE
            hasFix -> GpsUiState.FIXED
            // 没有 GPS 但有融合/网络定位：至少能在地图上标个大概位置，
            // 文案要说清楚"粗略"，不能让人以为可以开始记录轨迹了。
            hasCoarseFix -> GpsUiState.COARSE
            else -> GpsUiState.SEARCHING
        }

    /** 给用户看的一句话。 */
    val label: String
        get() = when (state) {
            GpsUiState.NO_PERMISSION -> "需要定位权限"
            GpsUiState.LOCATION_DISABLED -> "系统定位已关闭"
            GpsUiState.SEARCHING -> "正在搜星…"
            GpsUiState.FIXED -> "GPS 已就绪"
            GpsUiState.COARSE -> "粗略定位（等 GPS）"
            GpsUiState.STALE -> "信号丢失"
        }

    companion object {
        /** 超过这么久没更新就算信号丢失 */
        const val STALE_AFTER_MS = 20_000L
    }
}

/** 写入数据库的轨迹点。 */
data class TrackSample(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Double,
    val bearingDeg: Float,
    val accuracyM: Float,
    val wallMs: Long,
    val elapsedMs: Long,
)

/** 一圈的汇总。 */
data class LapRecord(
    val index: Int,
    val distanceM: Double,
    val durationMs: Long,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
)

/** 表盘渲染用的一次快照，UI 只依赖这个结构。 */
data class RideSnapshot(
    val distanceM: Double = 0.0,
    val elapsedMs: Long = 0L,
    val movingMs: Long = 0L,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val speedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val avgSpeedMps: Double = 0.0,
    val avgMovingSpeedMps: Double = 0.0,
    val altitudeM: Double = Double.NaN,
    val gradePercent: Double = 0.0,
    val caloriesKcal: Double = 0.0,
    val lapCount: Int = 1,
    val lapDistanceM: Double = 0.0,
) {
    val speedKmh: Double get() = speedMps * 3.6
    val avgSpeedKmh: Double get() = avgSpeedMps * 3.6
    val avgMovingSpeedKmh: Double get() = avgMovingSpeedMps * 3.6
    val maxSpeedKmh: Double get() = maxSpeedMps * 3.6
}

/** 结束骑行时的结果，用于落库。 */
data class RideResult(
    val distanceM: Double,
    val elapsedMs: Long,
    val movingMs: Long,
    val ascentM: Double,
    val descentM: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val avgMovingSpeedMps: Double,
    val caloriesKcal: Double,
    val laps: List<LapRecord>,
)
