package com.augists.bikecomputer.service

import android.content.Context
import android.os.SystemClock
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.ble.BleSensorManager
import com.augists.bikecomputer.core.ble.BleSensorState
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.geo.Geo
import com.augists.bikecomputer.core.location.AndroidLocationSource
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.LapRecord
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.core.nav.AmapRoutingProvider
import com.augists.bikecomputer.core.nav.RerouteDecider
import com.augists.bikecomputer.core.nav.RoutingProvider
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.core.recorder.RecorderEvent
import com.augists.bikecomputer.core.recorder.RideConfig
import com.augists.bikecomputer.core.recorder.RideRecorder
import com.augists.bikecomputer.core.route.Route
import com.augists.bikecomputer.core.route.RouteCodec
import com.augists.bikecomputer.core.route.RoutePoint
import com.augists.bikecomputer.core.route.RouteProgress
import com.augists.bikecomputer.core.route.RouteTracker
import com.augists.bikecomputer.core.voice.AnnouncementText
import com.augists.bikecomputer.core.voice.TurnAnnouncer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** UI 唯一的输入来源。 */
data class UiRideState(
    val phase: RidePhase = RidePhase.IDLE,
    val snapshot: RideSnapshot = RideSnapshot(),
    val gps: GpsStatus = GpsStatus(),
    val laps: List<LapRecord> = emptyList(),
    val startedAtMs: Long? = null,
    /** 刚结束的骑行 id，用于结束后跳转到详情页 */
    val lastFinishedRideId: String? = null,
    /** 当前跟随的路线名，为空表示没有选路线 */
    val routeName: String? = null,
    /** 路线点，用于表盘上画缩略路线 */
    val routePoints: List<RoutePoint> = emptyList(),
    /** 相对路线的实时进度 */
    val routeProgress: RouteProgress? = null,
    /** 最近一次定位，供地图页居中 */
    val currentLat: Double? = null,
    val currentLon: Double? = null,
    /** 本次骑行已走的轨迹点（lat, lon），供地图画线 */
    val liveTrack: List<Pair<Double, Double>> = emptyList(),
    /** BLE 传感器状态（速度/踏频/心率） */
    val sensors: BleSensorState = BleSensorState(),
)

/**
 * 骑行会话的唯一持有者：应用级单例，Service 只负责保活与通知，UI 只负责观察。
 *
 * 之所以不把状态放在 Service 里，是为了让 UI、通知、后台线程访问同一份事实，
 * 进程被系统回收时数据也已经在数据库里。
 */
class RecordingController private constructor(private val app: Context) {

    companion object {
        @Volatile
        private var instance: RecordingController? = null

        fun get(context: Context): RecordingController =
            instance ?: synchronized(this) {
                instance ?: RecordingController(context.applicationContext).also { instance = it }
            }

        private const val FLUSH_INTERVAL_MS = 4_000L
        private const val FLUSH_BATCH = 15
        private const val TAG = "RideNav"
        /** 恢复悬空骑行时，总时长上限（12 小时，超过必然是数据异常） */
        private const val MAX_RECOVER_ELAPSED_MS = 12 * 60 * 60 * 1000L

        /** 传感器超过这么久没上报，就认为它掉线了，不再用它的速度 */
        private const val SENSOR_STALE_MS = 5_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locationSource = AndroidLocationSource(app)
    /** BLE 速度/踏频/心率传感器：GPS 收不到信号时靠它继续记录 */
    val sensors = BleSensorManager(app)
    private val dao = AppDatabase.get(app).rideDao()
    private val settingsRepository = SettingsRepository(app)

    private var recorder = RideRecorder()
    private var rideId: String? = null
    private var startWallMs = 0L
    private var seq = 0
    private var lastFlushMs = 0L

    private val pending = mutableListOf<TrackPointEntity>()
    private val writeMutex = Mutex()

    private var fixJob: Job? = null
    private var tickerJob: Job? = null
    private var gpsJob: Job? = null

    private var routeTracker: RouteTracker? = null
    private var routePoints: List<RoutePoint> = emptyList()
    private var routeName: String? = null

    /** 本次骑行已走的点，用于地图实时画线 */
    private val liveTrack = mutableListOf<Pair<Double, Double>>()

    /** 有新的轨迹点、但还没同步给 UI（避免每个点都全量复制列表） */
    private var liveTrackDirty = false

    private val turnAnnouncer = TurnAnnouncer()
    private var voiceCoach: VoiceCoach? = null
    private var voiceCuesEnabled = true

    /** 偏航重算：走错路时自动重新规划到目的地 */
    private val rerouteDecider = RerouteDecider()
    private var routingProvider: RoutingProvider? = null
    private var destinationLat: Double? = null
    private var destinationLon: Double? = null
    private var destinationName: String = ""
    private var rerouting = false

    /** 有多少个界面正在用"定位预览"（用 owner 令牌，见 beginLocationPreview） */
    private val previewOwners = mutableSetOf<Any>()

    private val _state = MutableStateFlow(UiRideState())
    val state: StateFlow<UiRideState> = _state.asStateFlow()

    val isRecording: Boolean
        get() = _state.value.phase == RidePhase.RECORDING || _state.value.phase == RidePhase.PAUSED

    init {
        scope.launch { recoverDanglingRides() }
        gpsJob = scope.launch {
            locationSource.status.collect { gps -> _state.update { it.copy(gps = gps) } }
        }
        // 不管在不在记录骑行，都要把当前位置同步到状态里——
        // 导航页在"定位预览"模式下就要用当前位置去规划路线。
        scope.launch {
            locationSource.fixes.collect { fix ->
                _state.update { it.copy(currentLat = fix.lat, currentLon = fix.lon) }
            }
        }
        // 传感器状态直接进 UI 状态，表盘和设置页都从这里读
        scope.launch {
            sensors.state.collect { sensor -> _state.update { it.copy(sensors = sensor) } }
        }
    }

    fun start() {
        if (_state.value.phase != RidePhase.IDLE) return
        scope.launch {
            val settings = settingsRepository.settings.first()
            voiceCuesEnabled = settings.voiceCues
            turnAnnouncer.reset()
            recorder = RideRecorder(
                RideConfig(
                    weightKg = settings.weightKg,
                    autoPauseEnabled = settings.autoPause,
                    autoLapEveryMeters = settings.autoLapKm * 1000.0,
                ),
            )
            val nowElapsed = SystemClock.elapsedRealtime()
            startWallMs = System.currentTimeMillis()
            recorder.start(startWallMs, nowElapsed)

            val id = UUID.randomUUID().toString()
            rideId = id
            seq = 0
            lastFlushMs = nowElapsed
            pending.clear()
            liveTrack.clear()
            liveTrackDirty = false
            dao.upsertRide(RideEntity(id = id, startedAtMs = startWallMs))

            loadActiveRoute()

            // 上车前把上次用过的传感器自动连上，省得每次开骑都要进设置点一遍
            if (settings.sensorAddress.isNotBlank() && !sensors.state.value.connected) {
                sensors.connect(
                    settings.sensorAddress,
                    settings.sensorName.ifBlank { "传感器" },
                )
            }
            sensors.setWheelCircumference(settings.wheelCircumferenceM)

            locationSource.start()
            _state.value = UiRideState(
                phase = RidePhase.RECORDING,
                startedAtMs = startWallMs,
                gps = locationSource.status.value,
                routeName = routeName,
                routePoints = routePoints,
            )
            attachFlows()
        }
    }

    /** 开始记录前把选中的路线读进来，构建投影追踪器。 */
    private suspend fun loadActiveRoute() {
        val entity = runCatching { dao.activeRoute() }.getOrNull()
        val points = entity?.let { runCatching { RouteCodec.decode(it.pointsBlob) }.getOrNull() }
            ?: emptyList()
        if (entity != null && points.size >= 2) {
            routeName = entity.name
            routePoints = points
            routeTracker = RouteTracker(
                Route(entity.id, entity.name, points),
            )
            // 目的地 = 路线终点，偏航时朝它重算
            destinationLat = points.last().lat
            destinationLon = points.last().lon
            destinationName = entity.name
            rerouteDecider.reset()
            routingProvider = if (BuildConfig.AMAP_WEB_KEY.isNotBlank()) {
                AmapRoutingProvider(BuildConfig.AMAP_WEB_KEY)
            } else {
                null
            }
        } else {
            routeName = null
            routePoints = emptyList()
            routeTracker = null
            destinationLat = null
            destinationLon = null
            routingProvider = null
        }
    }

    fun pause() {
        if (!isRecording) return
        recorder.pause(SystemClock.elapsedRealtime())
        publish()
    }

    fun resume() {
        if (_state.value.phase != RidePhase.PAUSED) return
        recorder.resume(SystemClock.elapsedRealtime())
        publish()
    }

    fun lap() {
        if (!isRecording) return
        recorder.newLap(SystemClock.elapsedRealtime())
        _state.update { it.copy(laps = recorder.completedLaps) }
    }

    fun stop() {
        val id = rideId ?: return
        scope.launch {
            fixJob?.cancel()
            tickerJob?.cancel()

            val result = recorder.finish(SystemClock.elapsedRealtime())
            locationSource.stop()
            // 结束骑行后如果还有界面在预览定位（首页没销毁的情况），
            // 必须把定位重新开起来，否则回到首页会一直卡在"正在搜星"。
            if (previewOwners.isNotEmpty()) locationSource.start()

            flushPending(force = true)

            val ride = dao.getRide(id)
            if (ride != null) {
                dao.updateRide(
                    ride.copy(
                        endedAtMs = System.currentTimeMillis(),
                        distanceM = result.distanceM,
                        elapsedMs = result.elapsedMs,
                        movingMs = result.movingMs,
                        ascentM = result.ascentM,
                        descentM = result.descentM,
                        avgSpeedMps = result.avgSpeedMps,
                        maxSpeedMps = result.maxSpeedMps,
                        avgMovingSpeedMps = result.avgMovingSpeedMps,
                        caloriesKcal = result.caloriesKcal,
                        name = Formatters.rideTitle(startWallMs),
                        finished = true,
                    ),
                )
                dao.insertLaps(
                    result.laps.map {
                        LapEntity(
                            rideId = id,
                            lapIndex = it.index,
                            distanceM = it.distanceM,
                            durationMs = it.durationMs,
                            avgSpeedMps = it.avgSpeedMps,
                            maxSpeedMps = it.maxSpeedMps,
                        )
                    },
                )
            }
            rideId = null
            recorder.reset()
            routeTracker = null
            routePoints = emptyList()
            routeName = null
            liveTrack.clear()
            liveTrackDirty = false
            turnAnnouncer.reset()
            rerouteDecider.reset()
            routingProvider = null
            destinationLat = null
            destinationLon = null
            voiceCoach?.shutdown()
            voiceCoach = null
            _state.value = UiRideState(
                gps = locationSource.status.value,
                lastFinishedRideId = id,
            )
        }
    }

    /**
     * 未开始骑行时也监听定位，让用户在上车前就能看到 GPS 信号是否就绪。
     *
     * 用 owner 令牌而不是计数器：页面在"记录中"调用 release 时会被 isRecording
     * 拦掉，计数会永久泄漏；而且同一页面重复 start 会重复计数，
     * 反过来导致 stop 关不掉。令牌集合天然幂等。
     */
    fun beginLocationPreview(owner: Any) {
        previewOwners += owner
        if (!isRecording) locationSource.start()
    }

    fun endLocationPreview(owner: Any) {
        previewOwners -= owner
        if (!isRecording && previewOwners.isEmpty()) locationSource.stop()
    }

    /** 用户手动点了"重试定位"之类，重新注册一次。 */
    fun restartLocation() {
        locationSource.stop()
        locationSource.start()
    }

    /**
     * UI 跳转到详情页之后调用。
     * 不清掉的话，从详情页返回会再次触发自动跳转，形成死循环。
     */
    fun consumeFinishedRide() {
        _state.update { it.copy(lastFinishedRideId = null) }
    }

    // ── 内部 ────────────────────────────────────────────────────────────

    private fun attachFlows() {
        fixJob?.cancel()
        fixJob = scope.launch {
            locationSource.fixes.collect { fix ->
                // 融合/网络定位只用来在地图上标个大概位置，
                // 不能进记录引擎：几十米误差的抖动会把距离和速度全带偏。
                if (fix.isCoarse) {
                    _state.update { it.copy(currentLat = fix.lat, currentLon = fix.lon) }
                    publish()
                    return@collect
                }
                val now = SystemClock.elapsedRealtime()
                val events = recorder.onFix(fix, now)
                handleEvents(events)

                val sample = recorder.lastSample
                val id = rideId
                if (sample != null && id != null) {
                    pending += TrackPointEntity(
                        rideId = id,
                        seq = seq++,
                        wallMs = sample.wallMs,
                        elapsedMs = sample.elapsedMs,
                        lat = sample.lat,
                        lon = sample.lon,
                        altitudeM = sample.altitudeM,
                        speedMps = sample.speedMps,
                        bearingDeg = sample.bearingDeg,
                        accuracyM = sample.accuracyM,
                        // 传感器可能中途掉线，取当前值即可：掉线后是 0/旧值，
                        // 详情页只统计有值（>0）的点
                        hrBpm = _state.value.sensors.heartRateBpm ?: 0,
                        cadenceRpm = _state.value.sensors.cadenceRpm ?: 0,
                    )
                }
                flushPending(force = false)

                val progress = routeTracker?.onFix(fix.lat, fix.lon)
                liveTrack += fix.lat to fix.lon
                // 轨迹点 1 Hz 增长，每来一个点就复制一次整个列表是 O(n²)，
                // 骑两小时就是上万次全量复制。这里只标记"有新点"，
                // 由 2 Hz 的 ticker 统一复制一次。
                liveTrackDirty = true
                _state.update {
                    it.copy(
                        routeProgress = progress ?: it.routeProgress,
                        currentLat = fix.lat,
                        currentLon = fix.lon,
                    )
                }
                if (progress != null && voiceCuesEnabled) {
                    turnAnnouncer.onProgress(progress)?.let { announcement ->
                        val coach = voiceCoach
                            ?: VoiceCoach(app).also { voiceCoach = it }
                        coach.speak(AnnouncementText.toSentence(announcement))
                    }
                }

                // 走错路了就重新规划（有持续时间和冷却保护）
                if (progress != null &&
                    routingProvider != null &&
                    destinationLat != null &&
                    rerouteDecider.shouldReroute(progress.offRouteM, now)
                ) {
                    maybeReroute(fix.lat, fix.lon)
                }

                publish()
            }
        }

        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(500)
                val nowElapsed = SystemClock.elapsedRealtime()
                handleEvents(recorder.onTick(nowElapsed))
                feedSensorSpeed(nowElapsed)
                if (liveTrackDirty) {
                    liveTrackDirty = false
                    val snapshot = liveTrack.toList()
                    _state.update { it.copy(liveTrack = snapshot) }
                }
                publish()
            }
        }
    }

    /**
     * 把 BLE 速度传感器的速度喂给记录引擎。
     *
     * 这是 GPS 不可用时的兜底：轮速计照常给出速度，距离按速度积分出来，
     * 至少这趟骑行不会只剩一个 0。
     */
    private fun feedSensorSpeed(nowElapsed: Long) {
        val sensor = _state.value.sensors
        if (!sensor.connected || sensor.lastUpdateMs <= 0L) return
        if (System.currentTimeMillis() - sensor.lastUpdateMs > SENSOR_STALE_MS) return
        val speed = sensor.speedMps ?: return
        handleEvents(recorder.onSensorSpeed(speed, nowElapsed))
    }

    private fun handleEvents(events: List<RecorderEvent>) {
        if (events.isEmpty()) return
        _state.update { it.copy(phase = recorder.phase) }
    }

    /**
     * 偏航重算：从当前位置重新规划到目的地，成功后替换跟随路线。
     * 整个请求在独立协程里跑，失败就保持原路线。
     */
    private fun maybeReroute(fromLat: Double, fromLon: Double) {
        val provider = routingProvider ?: return
        val toLat = destinationLat ?: return
        val toLon = destinationLon ?: return
        if (rerouting) return
        rerouting = true
        android.util.Log.i(TAG, "偏航重算：从 ($fromLat,$fromLon) 到 ($toLat,$toLon)")
        scope.launch {
            try {
                val newRoute = runCatching {
                    provider.planBikeRoute(fromLat, fromLon, toLat, toLon, destinationName)
                }.getOrNull()
                if (newRoute != null && newRoute.points.size >= 2) {
                    routePoints = newRoute.points
                    routeTracker = RouteTracker(newRoute)
                    turnAnnouncer.reset()
                    _state.update {
                        it.copy(routePoints = routePoints, routeName = destinationName)
                    }
                    android.util.Log.i(TAG, "重算成功：新路线 ${newRoute.totalDistanceM.toInt()} 米")
                    speak("已重新规划路线")
                } else {
                    android.util.Log.w(TAG, "重算失败：没有拿到有效路线")
                }
            } finally {
                rerouting = false
            }
        }
    }

    private fun speak(text: String) {
        if (!voiceCuesEnabled) return
        val coach = voiceCoach ?: VoiceCoach(app).also { voiceCoach = it }
        coach.speak(text)
    }

    private fun publish() {        val snapshot = recorder.snapshot(SystemClock.elapsedRealtime())
        _state.update {
            it.copy(
                phase = recorder.phase,
                snapshot = snapshot,
                laps = recorder.completedLaps,
            )
        }
    }

    private fun flushPending(force: Boolean) {
        if (pending.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val due = force ||
            pending.size >= FLUSH_BATCH ||
            now - lastFlushMs >= FLUSH_INTERVAL_MS
        if (!due) return

        lastFlushMs = now
        val batch = pending.toList()
        pending.clear()
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock { dao.insertPoints(batch) }
        }
    }

    /** 上次进程被杀 / 手机重启导致的"悬空"骑行：按已落库的点补全统计并收尾。 */
    private suspend fun recoverDanglingRides() {
        val dangling = runCatching { dao.danglingRides() }.getOrDefault(emptyList())
        for (ride in dangling) {
            val points = runCatching { dao.getPoints(ride.id) }.getOrDefault(emptyList())
            if (points.isEmpty()) {
                runCatching { dao.deleteRide(ride.id) }
                continue
            }
            var distance = 0.0
            var ascent = 0.0
            var lastAltitude = Double.NaN
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val step = Geo.distanceMeters(a.lat, a.lon, b.lat, b.lon)
                if (step in 0.5..200.0) {
                    distance += step
                    if (!lastAltitude.isNaN() && b.altitudeM != 0.0) {
                        val d = b.altitudeM - lastAltitude
                        if (d >= 3.0) ascent += d
                    }
                    lastAltitude = b.altitudeM
                }
            }
            val last = points.last()
            // 恢复时不能用最后一个点的 elapsedMs 直接当总时长：
            // 那个值是"开机以来的毫秒数 - 开始时的毫秒数"，进程被杀/重启过之后
            // 可能变成几十小时（历史上真出现过 72:27:25 这种记录）。
            // 用墙钟时间差兜底，并且夹在合理区间内。
            val wallElapsed = (last.wallMs - ride.startedAtMs).coerceIn(0L, MAX_RECOVER_ELAPSED_MS)
            val moving = minOf(last.elapsedMs.coerceIn(0L, MAX_RECOVER_ELAPSED_MS), wallElapsed)
            runCatching {
                dao.updateRide(
                    ride.copy(
                        endedAtMs = last.wallMs,
                        distanceM = distance,
                        elapsedMs = wallElapsed,
                        movingMs = moving,
                        ascentM = ascent,
                        avgSpeedMps = if (wallElapsed > 0) distance / (wallElapsed / 1000.0) else 0.0,
                        avgMovingSpeedMps = if (moving > 0) distance / (moving / 1000.0) else 0.0,
                        name = Formatters.rideTitle(ride.startedAtMs),
                        finished = true,
                    ),
                )
            }
        }
    }
}
