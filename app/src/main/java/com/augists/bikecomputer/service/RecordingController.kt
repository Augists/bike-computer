package com.augists.bikecomputer.service

import android.content.Context
import android.os.SystemClock
import androidx.room.withTransaction
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.ble.BleSensorManager
import com.augists.bikecomputer.core.ble.BleSensorState
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.data.trackSegmentStarts
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.geo.Geo
import com.augists.bikecomputer.core.location.AndroidBarometerSource
import com.augists.bikecomputer.core.location.AndroidLocationSource
import com.augists.bikecomputer.core.location.BarometerAltimeter
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.LapRecord
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideResult
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.core.nav.AmapRoutingProvider
import com.augists.bikecomputer.core.nav.RerouteDecider
import com.augists.bikecomputer.core.nav.RoutingProvider
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.core.recorder.RecorderEvent
import com.augists.bikecomputer.core.recorder.ElevationTracker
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    val liveTrackSegmentStarts: List<Int> = emptyList(),
    /** BLE 传感器状态（速度/踏频/心率） */
    val sensors: BleSensorState = BleSensorState(),
    val checkingRecovery: Boolean = false,
    val interruptedRide: RideEntity? = null,
    val recordingError: String? = null,
    /** 设备是否支持硬件气压计及实时融合状态 */
    val barometerAvailable: Boolean = false,
    val barometerCalibrated: Boolean = false,
    val pressureHpa: Double? = null,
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

    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locationSource = AndroidLocationSource(app)
    private val barometerSource = AndroidBarometerSource(app)
    private val altimeter = BarometerAltimeter()
    /** BLE 速度/踏频/心率传感器：GPS 收不到信号时靠它继续记录 */
    val sensors = BleSensorManager(app)
    private val database = AppDatabase.get(app)
    private val dao = database.rideDao()
    private val settingsRepository = SettingsRepository(app)

    private var recorder = RideRecorder()
    private var activeRide: RideEntity? = null
    private var seq = 0
    private var startTrackSegment = false
    private var lastFlushMs = 0L
    private var checkpointRequested = false
    private var endingRide = false
    private var recoveryReady = false

    private val pending = mutableListOf<TrackPointEntity>()
    private val sessionMutex = Mutex()

    private var fixJob: Job? = null
    private var tickerJob: Job? = null
    private var gpsJob: Job? = null

    private var routeTracker: RouteTracker? = null
    private var routePoints: List<RoutePoint> = emptyList()
    private var routeName: String? = null

    /** 本次骑行已走的点，用于地图实时画线 */
    private val liveTrack = mutableListOf<Pair<Double, Double>>()
    private val liveTrackSegmentStarts = mutableListOf<Int>()

    /** 有新的轨迹点、但还没同步给 UI（避免每个点都全量复制列表） */
    private var liveTrackDirty = false

    private val turnAnnouncer = TurnAnnouncer()
    private var voiceCoach: VoiceCoach? = null
    private var voiceCuesEnabled = true
    private var imperialUnits = false

    /** 偏航重算：走错路时自动重新规划到目的地 */
    private val rerouteDecider = RerouteDecider()
    private var routingProvider: RoutingProvider? = null
    private var destinationLat: Double? = null
    private var destinationLon: Double? = null
    private var destinationName: String = ""
    private var rerouting = false

    /** 有多少个界面正在用"定位预览"（用 owner 令牌，见 beginLocationPreview） */
    private val previewOwners = mutableSetOf<Any>()

    private val _state = MutableStateFlow(
        UiRideState(checkingRecovery = true, barometerAvailable = barometerSource.isAvailable),
    )
    val state: StateFlow<UiRideState> = _state.asStateFlow()
    private val recoveryJob = scope.launch { refreshRecovery() }

    val isRecording: Boolean
        get() = _state.value.phase == RidePhase.RECORDING || _state.value.phase == RidePhase.PAUSED

    init {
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
        scope.launch {
            sensors.state.map { sensor ->
                sensor.connectedAddress?.takeIf { sensor.hasLiveData }?.let { address ->
                    address to sensor.connectedName.orEmpty()
                }
            }.distinctUntilChanged().collect { selected ->
                if (selected != null) {
                    try {
                        settingsRepository.setSensor(selected.first, selected.second)
                    } catch (error: java.io.IOException) {
                        android.util.Log.w(TAG, "无法保存传感器配对信息", error)
                    }
                }
            }
        }
        // 实时同步设置变更（语音播报、单位、省电采样间隔），骑行中调整无需重启
        scope.launch {
            settingsRepository.settings.collect { settings ->
                voiceCuesEnabled = settings.voiceCues
                imperialUnits = settings.imperialUnits
                locationSource.setPowerSaveMode(settings.powerSaveMode)
            }
        }
    }

    suspend fun start(continueInterrupted: Boolean = false) = sessionMutex.withLock {
        recoveryJob.join()
        if (!recoveryReady) refreshRecovery()
        if (!recoveryReady) return@withLock
        if (isRecording || _state.value.checkingRecovery) return@withLock
        val interrupted = _state.value.interruptedRide
        if (continueInterrupted != (interrupted != null)) return@withLock

        try {
            val settings = settingsRepository.settings.first()
            voiceCuesEnabled = settings.voiceCues
            turnAnnouncer.reset()
            val points = interrupted?.let { dao.getPoints(it.id) }.orEmpty()
            val savedLaps = interrupted?.let { dao.getLaps(it.id) }.orEmpty()
            loadActiveRoute()
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val ride = interrupted ?: RideEntity(id = UUID.randomUUID().toString(), startedAtMs = nowWall)
            recorder = newRecorder(settings)
            if (interrupted == null) {
                dao.upsertRide(ride)
                recorder.start(ride.startedAtMs, nowElapsed)
            } else {
                recorder.restore(ride.startedAtMs, nowElapsed, ride.toResult(savedLaps), ride.checkpointLapMaxSpeedMps)
            }
            activeRide = ride
            seq = (points.lastOrNull()?.seq ?: -1) + 1
            startTrackSegment = points.isNotEmpty()
            lastFlushMs = nowElapsed
            checkpointRequested = false
            pending.clear()
            liveTrack.clear()
            liveTrack.addAll(points.map { it.lat to it.lon })
            liveTrackSegmentStarts.clear()
            liveTrackSegmentStarts.addAll(points.trackSegmentStarts())
            liveTrackDirty = false

            // 上车前把上次用过的传感器自动连上，省得每次开骑都要进设置点一遍
            if (settings.sensorAddress.isNotBlank() && sensors.state.value.connectedAddress == null) {
                sensors.connect(
                    settings.sensorAddress,
                    settings.sensorName.ifBlank { "传感器" },
                )
            }
            sensors.setWheelCircumference(settings.wheelCircumferenceM)

            locationSource.start()
            altimeter.reset()
            barometerSource.start { hpa ->
                altimeter.onPressureHpa(hpa)
                _state.update {
                    it.copy(
                        pressureHpa = hpa,
                        barometerCalibrated = altimeter.isCalibrated,
                    )
                }
            }
            _state.update { current -> current.copy(
                phase = RidePhase.RECORDING,
                startedAtMs = ride.startedAtMs,
                gps = locationSource.status.value,
                snapshot = recorder.snapshot(nowElapsed),
                laps = recorder.completedLaps,
                routeName = routeName,
                routePoints = routePoints,
                routeProgress = null,
                liveTrack = liveTrack.toList(),
                liveTrackSegmentStarts = liveTrackSegmentStarts.toList(),
                interruptedRide = null,
                recordingError = null,
            ) }
            attachFlows()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            reportError("无法开始记录，请重试", error)
        }
    }

    private fun newRecorder(settings: AppSettings) = RideRecorder(
        RideConfig(
            weightKg = settings.weightKg,
            autoPauseEnabled = settings.autoPause,
            autoLapEveryMeters = settings.autoLapKm * 1000.0,
        ),
    )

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
        if (!isRecording || endingRide) return
        recorder.pause(SystemClock.elapsedRealtime())
        checkpointRequested = true
        publish()
    }

    fun resume() {
        if (_state.value.phase != RidePhase.PAUSED || endingRide) return
        recorder.resume(SystemClock.elapsedRealtime())
        startTrackSegment = seq > 0
        checkpointRequested = true
        publish()
    }

    fun lap() {
        if (!isRecording || endingRide) return
        val completed = recorder.newLap(SystemClock.elapsedRealtime())
        checkpointRequested = true
        _state.update { it.copy(laps = recorder.completedLaps) }
        speak(AnnouncementText.lapCompleted(completed.index, completed.distanceM, completed.avgSpeedMps, imperialUnits))
    }

    fun stop() {
        scope.launch {
            sessionMutex.withLock {
                val ride = activeRide ?: return@withLock
                endingRide = true
                fixJob?.cancelAndJoin()
                tickerJob?.cancelAndJoin()
                try {
                    val result = recorder.resultForFinish(SystemClock.elapsedRealtime())
                    saveFinished(ride, result, System.currentTimeMillis(), pending.toList())
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    reportError("保存骑行失败，请重新结束骑行", error)
                    attachFlows()
                    return@withLock
                } finally {
                    endingRide = false
                }
                locationSource.stop()
                barometerSource.stop()
                altimeter.reset()
                if (previewOwners.isNotEmpty()) locationSource.start()
                activeRide = null
                pending.clear()
                recorder.reset()
                routeTracker = null
                routePoints = emptyList()
                routeName = null
                liveTrack.clear()
                liveTrackSegmentStarts.clear()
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
                    lastFinishedRideId = ride.id,
                    checkingRecovery = true,
                    barometerAvailable = barometerSource.isAvailable,
                )
                refreshRecovery()
            }
        }
    }

    fun finishInterruptedRide() {
        scope.launch {
            sessionMutex.withLock {
                val ride = _state.value.interruptedRide ?: return@withLock
                try {
                    val result = ride.toResult(dao.getLaps(ride.id))
                    val saved = RideRecorder().apply {
                        restore(ride.startedAtMs, 0L, result, ride.checkpointLapMaxSpeedMps)
                    }
                    saveFinished(ride, saved.resultForFinish(0L), ride.checkpointAtMs)
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    reportError("保存上次骑行失败，请重试", error)
                    return@withLock
                }
                _state.update { it.copy(lastFinishedRideId = ride.id, interruptedRide = null, checkingRecovery = true) }
                refreshRecovery()
            }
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

    fun consumeRecordingError() {
        _state.update { it.copy(recordingError = null) }
    }

    /** 供前台服务在无法启动定位服务等外部异常时向 UI 上报可读提示。 */
    fun reportExternalError(message: String) {
        _state.update { it.copy(recordingError = message) }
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
                val fusedAlt = altimeter.fuseWithGps(fix.altitudeM, fix.accuracyM)
                val fusedFix = if (fusedAlt != fix.altitudeM) fix.copy(altitudeM = fusedAlt) else fix
                if (altimeter.isCalibrated != _state.value.barometerCalibrated) {
                    _state.update { it.copy(barometerCalibrated = altimeter.isCalibrated) }
                }
                val previousSample = recorder.lastSample
                val events = recorder.onFix(fusedFix, now)
                handleEvents(events)

                val sample = recorder.lastSample ?: return@collect
                if (sample === previousSample) return@collect
                val ride = activeRide ?: return@collect
                val sensorReadings = sensors.state.value.freshReadings(now)
                pending += TrackPointEntity(
                    rideId = ride.id,
                    seq = seq++,
                    wallMs = sample.wallMs,
                    elapsedMs = recorder.rideElapsedMs(sample.elapsedMs),
                    lat = sample.lat,
                    lon = sample.lon,
                    altitudeM = sample.altitudeM,
                    speedMps = sample.speedMps,
                    bearingDeg = sample.bearingDeg,
                    accuracyM = sample.accuracyM,
                    hrBpm = sensorReadings.heartRateBpm ?: 0,
                    cadenceRpm = sensorReadings.cadenceRpm ?: 0,
                    startsSegment = startTrackSegment,
                )
                if (startTrackSegment) {
                    startTrackSegment = false
                    liveTrackSegmentStarts += liveTrack.size
                }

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
                    _state.update {
                        it.copy(liveTrack = snapshot, liveTrackSegmentStarts = liveTrackSegmentStarts.toList())
                    }
                }
                publish()
                checkpoint(nowElapsed)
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
        val speed = sensors.state.value.freshReadings(nowElapsed).speedMps
        if (speed == null) {
            recorder.onSensorSpeedUnavailable(nowElapsed)
            return
        }
        handleEvents(recorder.onSensorSpeed(speed, nowElapsed))
    }

    private fun handleEvents(events: List<RecorderEvent>) {
        if (events.isEmpty()) return
        checkpointRequested = true
        _state.update { it.copy(phase = recorder.phase, laps = recorder.completedLaps) }
        if (RecorderEvent.AUTO_RESUMED in events) startTrackSegment = seq > 0
        if (RecorderEvent.AUTO_LAP in events) {
            recorder.completedLaps.lastOrNull()?.let { lap ->
                speak(AnnouncementText.lapCompleted(lap.index, lap.distanceM, lap.avgSpeedMps, imperialUnits))
            }
        }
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

    private fun publish() {
        val snapshot = recorder.snapshot(SystemClock.elapsedRealtime())
        _state.update {
            it.copy(
                phase = recorder.phase,
                snapshot = snapshot,
                laps = recorder.completedLaps,
            )
        }
    }

    private suspend fun checkpoint(now: Long) {
        val ride = activeRide ?: return
        val due = checkpointRequested || pending.size >= FLUSH_BATCH || now - lastFlushMs >= FLUSH_INTERVAL_MS
        if (!due) return

        lastFlushMs = now
        checkpointRequested = false
        val batch = pending.toList()
        val result = recorder.buildResult(now)
        val saved = ride.withResult(result).copy(
            checkpointAtMs = System.currentTimeMillis(),
            checkpointLapMaxSpeedMps = recorder.currentLapMaxSpeedMps,
        )
        try {
            persist(saved, result.laps, batch)
            pending.subList(0, batch.size).clear()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            reportError("暂时无法保存骑行，应用会自动重试", error)
        }
    }

    private suspend fun saveFinished(
        ride: RideEntity,
        result: RideResult,
        endWallMs: Long,
        points: List<TrackPointEntity> = emptyList(),
    ) {
        val finished = ride.withResult(result).copy(
            endedAtMs = endWallMs.coerceAtLeast(ride.startedAtMs),
            name = ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) },
            finished = true,
            checkpointAtMs = 0L,
            checkpointLapMaxSpeedMps = 0.0,
        )
        persist(finished, result.laps, points)
    }

    private suspend fun persist(ride: RideEntity, laps: List<LapRecord>, points: List<TrackPointEntity>) {
        database.withTransaction {
            if (points.isNotEmpty()) dao.insertPoints(points)
            if (laps.isNotEmpty()) {
                dao.insertLaps(laps.map {
                    LapEntity(ride.id, it.index, it.distanceM, it.durationMs, it.avgSpeedMps, it.maxSpeedMps)
                })
            }
            dao.updateRide(ride)
        }
    }

    private suspend fun refreshRecovery() {
        recoveryReady = false
        try {
            val interrupted = dao.danglingRides().firstNotNullOfOrNull { ride ->
                if (ride.checkpointAtMs > 0L) {
                    ride
                } else {
                    val points = dao.getPoints(ride.id)
                    if (points.isEmpty()) {
                        dao.deleteRide(ride.id)
                        null
                    } else {
                        recoverLegacyRide(ride, points)
                    }
                }
            }
            recoveryReady = true
            _state.update { it.copy(interruptedRide = interrupted) }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            reportError("暂时无法检查中断的骑行，请重试", error)
        } finally {
            _state.update { it.copy(checkingRecovery = false) }
        }
    }

    /** 旧版只存了轨迹点，用墙钟恢复总时长，并将开机时间改为骑行相对时间。 */
    private suspend fun recoverLegacyRide(ride: RideEntity, points: List<TrackPointEntity>): RideEntity {
        val first = points.first()
        val last = points.last()
        val elapsed = (last.wallMs - ride.startedAtMs).coerceIn(0L, MAX_RECOVER_ELAPSED_MS)
        val firstOffset = (first.wallMs - ride.startedAtMs).coerceIn(0L, elapsed)
        val normalized = points.map { point ->
            point.copy(elapsedMs = (firstOffset + point.elapsedMs - first.elapsedMs).coerceIn(0L, elapsed))
        }
        var distance = 0.0
        var moving = 0L
        val elevation = ElevationTracker(RideConfig().ascentThresholdM)
        var ascent = 0.0
        var descent = 0.0
        for (index in 1..normalized.lastIndex) {
            val a = normalized[index - 1]
            val b = normalized[index]
            val step = Geo.distanceMeters(a.lat, a.lon, b.lat, b.lon)
            val duration = b.elapsedMs - a.elapsedMs
            if (duration in 1L..GpsStatus.STALE_AFTER_MS && step in 0.5..200.0) {
                distance += step
                if (b.speedMps >= 0.83) moving += duration
                if (b.startsSegment) elevation.reset()
                val change = elevation.add(b.altitudeM, step)
                if (change > 0) ascent += change else descent -= change
            } else if (duration > GpsStatus.STALE_AFTER_MS || step > 200.0 || b.startsSegment) {
                elevation.reset()
            }
        }
        val maxSpeed = points.maxOf { it.speedMps }
        val saved = ride.copy(
            distanceM = distance,
            elapsedMs = elapsed,
            movingMs = moving,
            ascentM = ascent,
            descentM = descent,
            avgSpeedMps = if (elapsed > 0L) distance * 1000 / elapsed else 0.0,
            avgMovingSpeedMps = if (moving > 0L) distance * 1000 / moving else 0.0,
            maxSpeedMps = maxSpeed,
            checkpointAtMs = last.wallMs.coerceAtLeast(ride.startedAtMs),
            checkpointLapMaxSpeedMps = maxSpeed,
        )
        persist(saved, emptyList(), normalized)
        return saved
    }

    private fun RideEntity.withResult(result: RideResult) = copy(
        distanceM = result.distanceM,
        elapsedMs = result.elapsedMs,
        movingMs = result.movingMs,
        ascentM = result.ascentM,
        descentM = result.descentM,
        avgSpeedMps = result.avgSpeedMps,
        maxSpeedMps = result.maxSpeedMps,
        avgMovingSpeedMps = result.avgMovingSpeedMps,
        caloriesKcal = result.caloriesKcal,
    )

    private fun RideEntity.toResult(laps: List<LapEntity>) = RideResult(
        distanceM, elapsedMs, movingMs, ascentM, descentM, avgSpeedMps, maxSpeedMps, avgMovingSpeedMps,
        caloriesKcal,
        laps.map { LapRecord(it.lapIndex, it.distanceM, it.durationMs, it.avgSpeedMps, it.maxSpeedMps) },
    )

    private fun reportError(message: String, error: Exception) {
        android.util.Log.w(TAG, message, error)
        _state.update { it.copy(recordingError = message) }
    }
}
