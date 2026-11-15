package com.augists.bikecomputer.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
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
    private var activeProvider: String? = null
    private var lastGnssLogMs = 0L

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
            // 当前 provider 被关掉后，注册大概率已经失效；清空后由 watchdog
            // 重新挑选可用的 provider，重开定位时才能自动恢复。
            if (provider == activeProvider) activeProvider = null
            refreshAvailability()
        }
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(gnss: GnssStatus) {
            var used = 0
            for (i in 0 until gnss.satelliteCount) {
                if (gnss.usedInFix(i)) used++
            }
            // 只更新卫星统计。hasFix 必须由真实的 onLocation 决定，
            // 否则卫星数抖动会把已经定位的状态打回去。
            _status.value = _status.value.copy(
                satellites = gnss.satelliteCount,
                usedInFix = used,
            )
            // 每 15 秒打一次，方便判断"没有定位"是环境问题还是卫星根本看不见
            val now = System.currentTimeMillis()
            if (now - lastGnssLogMs > GNSS_LOG_INTERVAL_MS) {
                lastGnssLogMs = now
                log("卫星 可见=${gnss.satelliteCount} 参与定位=$used")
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

    /** 定时刷新 nowWallMs，让 UI 能发现"信号丢失"。
     *
     * 这里刻意**不**无条件重新注册：重新 requestLocationUpdates 会让 GNSS 引擎重新
     * 冷启动，如果每 15 秒来一次，就永远等不到首次定位（这是之前"一直定位中"
     * 的原因之一）。
     *
     * 但"注册压根没成功"的情况必须自愈：启动时没权限、系统定位关着，用户
     * 去设置里打开后回到 app，旧代码没有任何路径会补注册，界面永远停在搜星。
     * 所以只在 activeProvider == null（确实没有有效注册）时补一次，
     * 不会打扰正在工作的 GNSS。 */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            _status.value = _status.value.copy(nowWallMs = System.currentTimeMillis())
            refreshAvailability()
            if (activeProvider == null && hasPermission() && pickProvider() != null) {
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
            if (activeProvider == null && hasPermission() && pickProvider() != null) {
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
                "gps=${isProviderEnabled(GPS)} network=${isProviderEnabled(NETWORK)} " +
                "passive=${isProviderEnabled(PASSIVE)}",
        )
        register()
        handler.postDelayed(watchdog, WATCHDOG_INTERVAL_MS)
    }

    private fun log(message: String) {
        android.util.Log.i(TAG, message)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(watchdog)
        runCatching { locationManager.removeUpdates(listener) }
        runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
        activeProvider = null
        _status.value = _status.value.copy(
            hasFix = false,
            satellites = 0,
            usedInFix = 0,
            lastFixWallMs = 0L,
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
            isProviderEnabled(GPS) || isProviderEnabled(NETWORK) || isProviderEnabled(PASSIVE)
        }.getOrDefault(false)

    private fun isProviderEnabled(provider: String): Boolean =
        runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)

    private fun pickProvider(): String? = when {
        isProviderEnabled(GPS) -> GPS
        isProviderEnabled(NETWORK) -> NETWORK
        isProviderEnabled(PASSIVE) -> PASSIVE
        else -> null
    }

    @SuppressLint("MissingPermission")
    private fun register() {
        if (!running) return
        if (!hasPermission()) {
            refreshAvailability()
            return
        }
        val provider = pickProvider()
        if (provider == null) {
            activeProvider = null
            refreshAvailability()
            return
        }

        // 换 provider 或重试时先清掉旧的监听，避免重复注册
        runCatching { locationManager.removeUpdates(listener) }
        activeProvider = provider

        runCatching {
            locationManager.requestLocationUpdates(
                provider,
                1000L,
                0f,
                listener,
                Looper.getMainLooper(),
            )
        }.onFailure {
            activeProvider = null
        }

        if (provider == GPS) {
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
        log("已注册 provider=$provider")
    }

    private fun onLocation(location: Location) {
        val now = System.currentTimeMillis()
        val accuracy = if (location.hasAccuracy()) location.accuracy else 999f
        _status.value = _status.value.copy(
            bestAccuracyM = accuracy,
            hasFix = true,
            lastFixWallMs = now,
            nowWallMs = now,
        )
        log("收到定位 ${location.latitude},${location.longitude} acc=$accuracy")

        val fix = LocationFix(
            lat = location.latitude,
            lon = location.longitude,
            altitudeM = location.altitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0,
            bearingDeg = if (location.hasBearing()) location.bearing else 0f,
            accuracyM = accuracy,
            hasSpeed = location.hasSpeed(),
            wallMs = now,
        )
        _fixes.tryEmit(fix)
    }

    private companion object {
        const val TAG = "LocSource"
        const val GPS = LocationManager.GPS_PROVIDER
        const val NETWORK = LocationManager.NETWORK_PROVIDER
        const val PASSIVE = LocationManager.PASSIVE_PROVIDER

        const val WATCHDOG_INTERVAL_MS = 3_000L
        const val GNSS_LOG_INTERVAL_MS = 15_000L
    }
}
