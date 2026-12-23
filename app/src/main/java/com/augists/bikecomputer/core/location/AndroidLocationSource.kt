package com.augists.bikecomputer.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.LocationFix
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 直接用 Android 原生 LocationManager 取 GPS，不依赖 Google Play Services
 * —— 国内大量手机没有 GMS，FusedLocationProvider 在那些机器上不可用。
 *
 * 1 Hz 采样、零位移阈值，保证轨迹点密度和码表一致。
 *
 * 这里踩过的几个坑，都有对应处理：
 *  1. 没权限 / 系统定位关掉时，requestLocationUpdates 会静默失败，
 *     UI 会永远显示"定位中"。→ 启动前先探测，把原因写进 [status]。
 *  2. 卫星状态回调会把已经建立的定位覆盖成"未定位"（usedInFix 抖动）。
 *     → GNSS 回调只更新卫星数，永远不清除 hasFix。
 *  3. 冷启动 TTFF 可能要几十秒，期间界面没有任何反馈。
 *     → 把卫星可见数暴露给 UI，并明确显示"正在搜星"。
 *  4. 启动时没权限 / 系统定位关着，用户去设置里打开后回到 app：
 *     requestLocationUpdates 从未执行过，listener 收不到 onProviderEnabled，
 *     界面会永远停在"正在搜星"。
 *     → watchdog 每 3 秒检查一次，只在"确实没有注册"时补注册。
 *       不能无条件重注册，否则会重置 GNSS 引擎，永远等不到 TTFF。
 */
class AndroidLocationSource(private val context: Context) {

    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _fixes = MutableSharedFlow<LocationFix>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val fixes: SharedFlow<LocationFix> = _fixes.asSharedFlow()

    private val _status = MutableStateFlow(GpsStatus())
    val status: StateFlow<GpsStatus> = _status.asStateFlow()

    private var running = false
    private val activeProviders = mutableSetOf<String>()
    private var lastGnssLogMs = 0L
    /** 连续 0 信号的起点，用于判断"这里根本收不到信号" */
    private var zeroSignalSinceMs = 0L
    /** GPS 采样间隔：标准 1000ms，省电模式 2000ms */
    @Volatile
    private var updateIntervalMs: Long = INTERVAL_NORMAL_MS

    fun setPowerSaveMode(enabled: Boolean) {
        val target = if (enabled) INTERVAL_POWER_SAVE_MS else INTERVAL_NORMAL_MS
        if (updateIntervalMs == target) return
        updateIntervalMs = target
        if (running && activeProviders.isNotEmpty()) {
            log("切换 GPS 采样间隔至 ${target}ms")
            register()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onLocation(location)

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) {
            refreshAvailability()
            // 定位刚被打开：如果正需要定位，立刻注册。
            // 这里必须无条件重建一次，因为系统在"关闭→打开"时可能已经丢掉旧的请求。
            if (running) register()
        }

        override fun onProviderDisabled(provider: String) {
            // 当前 provider 被关掉后，注册大概率已经失效；从活跃集合里移除，
            // 由 watchdog 重新挑选可用的 provider，重开定位时才能自动恢复。
            activeProviders.remove(provider)
            refreshAvailability()
        }
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(gnss: GnssStatus) {
            var used = 0
            var bestCn0 = 0f
            var bestBasebandCn0 = 0f
            var strongCount = 0
            val byConstellation = mutableMapOf<String, Int>()
            for (i in 0 until gnss.satelliteCount) {
                if (gnss.usedInFix(i)) used++
                val cn0 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { gnss.getCn0DbHz(i) }.getOrDefault(0f)
                } else {
                    0f
                }
                // 基带信噪比是接收机内部原始测量值，比上报的 C/N0 更难"造假"，
                // 两个都为 0 才能基本断定接收机没收到信号
                val basebandCn0 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { gnss.getBasebandCn0DbHz(i) }.getOrDefault(0f)
                } else {
                    0f
                }
                if (cn0 > bestCn0) bestCn0 = cn0
                if (basebandCn0 > bestBasebandCn0) bestBasebandCn0 = basebandCn0
                if (cn0 >= 25f) strongCount++
                byConstellation.merge(constellationName(gnss.getConstellationType(i)), 1, Int::plus)
            }
            // 只更新卫星统计。hasFix 必须由真实的 onLocation 决定，
            // 否则卫星数抖动会把已经定位的状态打回去。
            val signal = maxOf(bestCn0, bestBasebandCn0)
            val hasFix = _status.value.hasFix
            if (signal <= 0f && !hasFix) {
                if (zeroSignalSinceMs == 0L) zeroSignalSinceMs = System.currentTimeMillis()
            } else {
                zeroSignalSinceMs = 0L
            }
            _status.value = _status.value.copy(
                satellites = gnss.satelliteCount,
                usedInFix = used,
                bestCn0DbHz = signal,
                noSignalForMs = if (zeroSignalSinceMs == 0L) 0L else {
                    System.currentTimeMillis() - zeroSignalSinceMs
                },
            )
            // 每 15 秒打一次完整诊断：可见数、参与定位数、信号强度、星座分布、前几颗卫星明细。
            // 有了信噪比才能区分"在室内等信号"和"根本没收到信号（天线/硬件问题）"。
            val now = System.currentTimeMillis()
            if (now - lastGnssLogMs > GNSS_LOG_INTERVAL_MS) {
                lastGnssLogMs = now
                val detail = (0 until minOf(4, gnss.satelliteCount)).joinToString(" ") { i ->
                    val cn0 = runCatching { gnss.getCn0DbHz(i) }.getOrDefault(0f)
                    val baseband = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { gnss.getBasebandCn0DbHz(i) }.getOrDefault(0f)
                    } else {
                        0f
                    }
                    "[${constellationName(gnss.getConstellationType(i))}${gnss.getSvid(i)} " +
                        "c/n0=${"%.1f".format(cn0)} baseband=${"%.1f".format(baseband)} " +
                        "仰角=${"%.0f".format(gnss.getElevationDegrees(i))} " +
                        "方位=${"%.0f".format(gnss.getAzimuthDegrees(i))}]"
                }
                log(
                    "卫星 可见=${gnss.satelliteCount} 参与定位=$used " +
                        "最强信号=${"%.1f".format(bestCn0)}dB-Hz " +
                        "最强基带=${"%.1f".format(bestBasebandCn0)}dB-Hz " +
                        "强信号数=$strongCount 星座=$byConstellation 明细=$detail",
                )
            }
        }

        override fun onFirstFix(ttffMillis: Int) {
            log("GNSS 首次定位 ttff=${ttffMillis}ms")
        }

        override fun onStarted() {
            log("GNSS 已启动")
        }

        override fun onStopped() {
            log("GNSS 已停止")
        }
    }

    private fun constellationName(type: Int): String = when (type) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_SBAS -> "SBAS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLO"
        GnssStatus.CONSTELLATION_QZSS -> "QZSS"
        GnssStatus.CONSTELLATION_BEIDOU -> "BDS"
        GnssStatus.CONSTELLATION_GALILEO -> "GAL"
        GnssStatus.CONSTELLATION_IRNSS -> "IRNSS"
        else -> "其他($type)"
    }

    /** 定时刷新 nowWallMs，让 UI 能发现"信号丢失"。
     *
     * 这里刻意**不**无条件重新注册：重新 requestLocationUpdates 会让 GNSS 引擎重新
     * 冷启动，如果每 15 秒来一次，就永远等不到首次定位（这是之前"一直定位中"
     * 的原因之一）。
     *
     * 但"注册压根没成功"的情况必须自愈：启动时没权限、系统定位关着，用户
     * 去设置里打开后回到 app，旧代码没有任何路径会补注册，界面永远停在搜星。
     * 所以只在没有任何有效注册（activeProviders 为空）时补一次，
     * 不会打扰正在工作的 GNSS。 */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            _status.value = _status.value.copy(nowWallMs = System.currentTimeMillis())
            refreshAvailability()
            if (activeProviders.isEmpty() && hasPermission() && pickProviders().isNotEmpty()) {
                log("watchdog 补注册（之前没有有效注册）")
                register()
            }
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) {
            // 已经在跑但可能从没注册成功（启动时没权限 / 定位关着）：
            // 补一次注册，而不是直接忽略。已经开始收点的则什么都不做。
            if (activeProviders.isEmpty() && hasPermission() && pickProviders().isNotEmpty()) {
                log("start 时发现没有有效注册，补注册")
                register()
            } else {
                log("start 被忽略：已经在运行")
            }
            return
        }
        running = true
        refreshAvailability()
        log(
            "start permission=${hasPermission()} providers=" +
                "gps=${isProviderEnabled(GPS)} fused=${isProviderEnabled(FUSED)} " +
                "network=${isProviderEnabled(NETWORK)} passive=${isProviderEnabled(PASSIVE)}",
        )
        register()
        handler.postDelayed(watchdog, WATCHDOG_INTERVAL_MS)
    }

    private fun log(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.i(TAG, message)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(watchdog)
        runCatching { locationManager.removeUpdates(listener) }
        runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
        activeProviders.clear()
        zeroSignalSinceMs = 0L
        _status.value = _status.value.copy(
            hasFix = false,
            hasCoarseFix = false,
            satellites = 0,
            usedInFix = 0,
            lastFixWallMs = 0L,
            bestCn0DbHz = 0f,
            noSignalForMs = 0L,
        )
    }

    /** 把"有没有权限、系统定位开没开"写进状态，UI 才能给出准确提示。 */
    private fun refreshAvailability() {
        val fine = hasPermission()
        val providerUsable = isAnyProviderEnabled()
        _status.value = _status.value.copy(
            permissionGranted = fine,
            providerEnabled = providerUsable,
            nowWallMs = System.currentTimeMillis(),
        )
    }

    private fun isAnyProviderEnabled(): Boolean =
        runCatching {
            isProviderEnabled(GPS) || isProviderEnabled(FUSED) ||
                isProviderEnabled(NETWORK) || isProviderEnabled(PASSIVE)
        }.getOrDefault(false)

    private fun isProviderEnabled(provider: String): Boolean =
        runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)

    /**
     * 同时监听所有可用的定位来源，而不是"只挑一个"。
     *
     * 只监听 gps 是很致命的：像高德这类导航靠的是 fused（融合定位，含网络定位），
     * 室内没有卫星信号时它照样能给出一个几十米精度的位置；
     * 而我们只等 gps，就永远是"正在搜星"。
     */
    private fun pickProviders(): List<String> = buildList {
        if (isProviderEnabled(GPS)) add(GPS)
        if (isProviderEnabled(FUSED)) add(FUSED)
        if (isProviderEnabled(NETWORK)) add(NETWORK)
        // passive 不耗电，但它会收到别的应用/系统已经拿到的位置，
        // 冷启动时能更快有个大概位置，也是真机自动化测试注入轨迹的通路
        if (isProviderEnabled(PASSIVE)) add(PASSIVE)
    }

    @SuppressLint("MissingPermission")
    private fun register() {
        if (!running) return
        if (!hasPermission()) {
            refreshAvailability()
            return
        }
        val providers = pickProviders()
        if (providers.isEmpty()) {
            activeProviders.clear()
            refreshAvailability()
            return
        }

        // 换 provider 或重试时先清掉旧的监听，避免重复注册
        runCatching { locationManager.removeUpdates(listener) }
        activeProviders.clear()

        for (provider in providers) {
            runCatching {
                locationManager.requestLocationUpdates(
                    provider,
                    updateIntervalMs,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }.onSuccess {
                activeProviders.add(provider)
            }
        }
        if (activeProviders.isEmpty()) {
            refreshAvailability()
            return
        }

        if (activeProviders.contains(GPS)) {
            runCatching {
                locationManager.unregisterGnssStatusCallback(gnssCallback)
            }
            runCatching {
                locationManager.registerGnssStatusCallback(gnssCallback, handler)
            }
        }

        // 刻意不拿 getLastKnownLocation 冒充"已定位"：
        // 缓存点可能是几十分钟前、甚至在别的城市，把它显示成"GPS 已就绪"
        // 比一直显示"正在搜星"更糟（用户会以为已经定位成功）。
        refreshAvailability()
        _status.value = _status.value.copy(nowWallMs = System.currentTimeMillis())
        log("已注册 provider=${activeProviders.joinToString(",")}")
    }

    @Suppress("DEPRECATION")
    private fun onLocation(location: Location) {
        val now = System.currentTimeMillis()
        val accuracy = if (location.hasAccuracy()) location.accuracy else 999f
        // 模拟定位（调试/第三方注入）绝对不能当成真实位置：
        // 否则界面会显示一个虚假的"已定位"，轨迹也会被污染。
        // 只有 debug 包放行，因为真机自动化测试就是靠系统 test provider 注入轨迹的；
        // release 包一律丢弃。
        if (!BuildConfig.DEBUG &&
            runCatching { location.isFromMockProvider }.getOrDefault(false)
        ) {
            log("丢弃模拟定位 ${location.latitude},${location.longitude} 来源=${location.provider}")
            return
        }
        // 融合/网络定位给的是"大致位置"，精度差、也不会持续更新。
        // 拿它当 GPS 用会污染轨迹和速度，所以只用来让界面先有位置、能看地图。
        val isGpsQuality = location.provider == GPS && accuracy <= COARSE_ACCURACY_M
        if (isGpsQuality) {
            _status.value = _status.value.copy(
                bestAccuracyM = accuracy,
                hasFix = true,
                lastFixWallMs = now,
                nowWallMs = now,
            )
        } else {
            _status.value = _status.value.copy(
                bestAccuracyM = accuracy,
                hasCoarseFix = true,
                nowWallMs = now,
            )
        }
        log(
            "收到定位 ${location.latitude},${location.longitude} " +
                "acc=$accuracy 来源=${location.provider} 精确=$isGpsQuality",
        )

        val fix = LocationFix(
            lat = location.latitude,
            lon = location.longitude,
            altitudeM = location.altitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0,
            bearingDeg = if (location.hasBearing()) location.bearing else 0f,
            accuracyM = accuracy,
            hasSpeed = location.hasSpeed(),
            wallMs = now,
            isCoarse = !isGpsQuality,
        )
        _fixes.tryEmit(fix)
    }

    private companion object {
        const val TAG = "LocSource"
        const val GPS = LocationManager.GPS_PROVIDER
        const val FUSED = LocationManager.FUSED_PROVIDER
        const val NETWORK = LocationManager.NETWORK_PROVIDER
        const val PASSIVE = LocationManager.PASSIVE_PROVIDER

        const val WATCHDOG_INTERVAL_MS = 3_000L
        const val GNSS_LOG_INTERVAL_MS = 15_000L
        const val INTERVAL_NORMAL_MS = 1_000L
        const val INTERVAL_POWER_SAVE_MS = 2_000L
        /** 精度好于这个值才算"真定位"，否则只能算粗略位置 */
        const val COARSE_ACCURACY_M = 60f
    }
}
