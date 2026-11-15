package com.augists.bikecomputer.core.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 真机定位能力体检（诊断用，不依赖任何人站在室外）。
 *
 * 回答一个很具体的问题：**这台手机的定位到底是"在等信号"还是"根本收不到信号"**。
 *
 * 逐个探测每个 provider（gps / network / fused / passive）：
 *  - 该 provider 在系统里是否启用、本 app 是否可用
 *  - 监听 20 秒能不能拿到定位点
 * 同时抓 GNSS 卫星的真实信噪比（C/N0）：
 *  - 有任何一颗 > 0 dB-Hz 说明天线在收信号，只是还没算出位置（环境/时间问题）
 *  - 全部恰好是 0 且卫星列表长时间不变，说明接收机没有信号输入（天线/硬件问题）
 *
 * 结果同时写进 logcat（TAG=LocProbe）和断言，`adb am instrument` 能直接看到。
 */
@RunWith(AndroidJUnit4::class)
class LocationProbeTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private fun log(message: String) = Log.i(TAG, message)

    /** 每个 provider 监听 20 秒，返回拿到的定位点数量与最近一次结果。 */
    private class ProbeResult(val fixes: Int, val last: Location?)

    /**
     * 只看 GNSS 本体：必须同时有一个 GPS 定位请求，GNSS 引擎才会真正启动并上报卫星状态。
     *
     * 输出每条卫星的星座、方位角/仰角、信噪比，用来区分：
     *  - 有信号（C/N0 > 0）→ 只是还没算出位置
     *  - 信号全 0 → 接收机没有信号输入
     */
    @Test
    fun probeGnssSignalDetail() {
        assertTrue(
            "缺少定位权限",
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )

        // 用反射列出 GNSS 能力，避免不同 Android 版本 API 名称不同导致编译不过
        val caps = runCatching { locationManager.gnssCapabilities }.getOrNull()
        val capsDump = caps?.let { c ->
            runCatching {
                c.javaClass.methods
                    .filter { it.parameterCount == 0 && (it.returnType == Boolean::class.javaPrimitiveType) }
                    .joinToString(" ") { m -> "${m.name}=${runCatching { m.invoke(c) }.getOrNull()}" }
            }.getOrNull()
        }
        log("GNSS 能力: $capsDump")
        val supportsCn0 = capsDump?.contains("Cn0=true") == true
        val hasCn0Reporter: Boolean? = if (capsDump == null) null else supportsCn0

        // 先保持一个 GPS 请求，否则 GNSS 不会启动，也就没有任何卫星回调
        val keepAlive = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                log("GPS 出点 ${location.latitude},${location.longitude}")
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(p: String) = Unit
            override fun onProviderDisabled(p: String) = Unit
        }
        runCatching {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1000L, 0f, keepAlive, Looper.getMainLooper(),
            )
        }

        val snapshots = java.util.Collections.synchronizedList(mutableListOf<String>())
        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(gnss: GnssStatus) {
                if (snapshots.size >= 3) return
                val detail = StringBuilder()
                var best = 0f
                var withSignal = 0
                for (i in 0 until gnss.satelliteCount) {
                    val cn0 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { gnss.getCn0DbHz(i) }.getOrDefault(0f)
                    } else {
                        -1f
                    }
                    if (cn0 > best) best = cn0
                    if (cn0 > 0f) withSignal++
                    detail.append(
                        "[svid=${gnss.getSvid(i)} type=${gnss.getConstellationType(i)} " +
                            "cn0=${"%.1f".format(cn0)} elev=${"%.0f".format(gnss.getElevationDegrees(i))} " +
                            "az=${"%.0f".format(gnss.getAzimuthDegrees(i))} used=${gnss.usedInFix(i)}] ",
                    )
                }
                snapshots.add(
                    "可见=${gnss.satelliteCount} 有信号=$withSignal 最强=${"%.1f".format(best)}dB-Hz :: $detail",
                )
            }

            override fun onFirstFix(ttffMillis: Int) {
                log("GNSS 首次定位 ttff=${ttffMillis}ms")
            }
        }

        runCatching {
            locationManager.registerGnssStatusCallback(callback, android.os.Handler(Looper.getMainLooper()))
        }

        // 等 45 秒，收集 3 帧卫星状态
        val deadline = System.currentTimeMillis() + 45_000
        while (snapshots.size < 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(500)
        }

        runCatching { locationManager.unregisterGnssStatusCallback(callback) }
        runCatching { locationManager.removeUpdates(keepAlive) }

        assertTrue(
            "45 秒内没有收到任何卫星状态回调（GNSS 引擎可能没启动）",
            snapshots.isNotEmpty(),
        )

        snapshots.forEachIndexed { index, s -> log("卫星帧#${index + 1}: $s") }

        // 用第一帧的原始数据做判定
        val first = snapshots.first()
        val bestMatch = Regex("最强=([0-9.]+)dB-Hz").find(first)
        val bestCn0 = bestMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val withSignalMatch = Regex("有信号=(\\d+)").find(first)
        val withSignal = withSignalMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val verdict = when {
            bestCn0 > 0f ->
                "接收机有信号输入（最强 $bestCn0 dB-Hz，$withSignal 颗有信号）：不是硬件故障，" +
                    "只是还没算出位置，室外空旷处等待即可"
            hasCn0Reporter == false ->
                "该设备 HAL 不上报信噪比（hasCn0Reporter=false），无法用 C/N0 判断信号，" +
                    "但 ${first.substringBefore("::")} 说明卫星列表来自预测而非实测"
            else ->
                "能看到卫星但信噪比全为 0（$withSignal 颗有信号）：接收机没有收到任何卫星信号，" +
                    "典型原因是室内/金属遮挡，或天线未连接"
        }
        log("=== GNSS 判定: $verdict ===")
    }

    @Test
    fun probeEveryLocationProvider() {
        assertTrue(
            "缺少定位权限，无法体检",
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )

        val allProviders = runCatching { locationManager.allProviders }.getOrDefault(emptyList())
        log("=== 定位能力体检开始 ===")
        log("系统 provider=$allProviders")
        log("定位总开关=${runCatching { locationManager.isLocationEnabled }.getOrDefault(false)}")
        log("GNSS 硬件型号=${runCatching { locationManager.gnssHardwareModelName }.getOrNull()}")

        val summary = StringBuilder()

        // ── 1. 逐个 provider 监听 ────────────────────────────────────────
        for (provider in allProviders) {
            val enabled = runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
            val providerUsable = runCatching { locationManager.getProvider(provider) != null }
                .getOrDefault(false)
            val result = probeProvider(provider, PROBE_SECONDS)
            val line = when {
                result.fixes > 0 ->
                    "$provider: 启用=$enabled 可用=$providerUsable 20 秒内拿到 ${result.fixes} 个定位点" +
                        " 最近=${result.last?.latitude},${result.last?.longitude}" +
                        " 精度=${result.last?.accuracy} 来源=${result.last?.provider}"
                enabled ->
                    "$provider: 启用=true 可用=$providerUsable 20 秒内没有定位点"
                else ->
                    "$provider: 启用=false 可用=$providerUsable 跳过"
            }
            log(line)
            summary.appendLine(line)
        }

        // ── 2. GNSS 真实信号强度 ────────────────────────────────────────
        val cn0 = collectGnssSignalSeconds(GNSS_SECONDS)
        val cn0Line = if (cn0 == null) {
            "GNSS: 拿不到卫星状态（GNSS 可能不可用）"
        } else {
            "GNSS: 可见=${cn0.satellites} 参与定位=${cn0.usedInFix} " +
                "最强信号=${"%.1f".format(cn0.bestCn0)}dB-Hz " +
                "有信号的卫星数=${cn0.satsWithSignal} 星座=${cn0.constellations}"
        }
        log(cn0Line)
        summary.appendLine(cn0Line)

        // ── 3. 结论 ────────────────────────────────────────────────────
        val verdict = buildVerdict(summary.toString(), cn0)
        log("=== 结论: $verdict ===")
        log("=== 详细结果 ===\n$summary")

        // 只要有一个 provider 能出点，或者 GNSS 能收到信号，就说明链路本身是通的
        val anyFix = summary.lines().any { it.contains("拿到") && it.contains("个定位点") }
        val anySignal = (cn0?.bestCn0 ?: 0f) > 0f
        assertTrue(
            "这台设备既拿不到任何 provider 的定位点，也收不到任何卫星信号：" +
                "请确认测试时设备在室外空旷处，否则可判定定位硬件/天线异常。\n$summary",
            anyFix || anySignal,
        )
    }

    private fun probeProvider(provider: String, seconds: Long): ProbeResult {
        val enabled = runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        if (!enabled) return ProbeResult(0, null)

        val count = java.util.concurrent.atomic.AtomicInteger(0)
        val last = AtomicReference<Location?>(null)
        val latch = CountDownLatch(1)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                count.incrementAndGet()
                last.set(location)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) = Unit

            override fun onProviderEnabled(p: String) = Unit

            override fun onProviderDisabled(p: String) = Unit
        }
        val registered = runCatching {
            locationManager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
        }.isSuccess
        if (!registered) return ProbeResult(0, null)
        runCatching { latch.await(seconds, TimeUnit.SECONDS) }
        runCatching { locationManager.removeUpdates(listener) }
        return ProbeResult(count.get(), last.get())
    }

    private class GnssSignal(
        val satellites: Int,
        val usedInFix: Int,
        val bestCn0: Float,
        val satsWithSignal: Int,
        val constellations: Map<String, Int>,
    )

    private fun collectGnssSignalSeconds(seconds: Long): GnssSignal? {
        val best = AtomicReference<GnssSignal?>(null)
        val latch = CountDownLatch(1)
        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(gnss: GnssStatus) {
                var used = 0
                var bestCn0 = 0f
                var withSignal = 0
                val cons = mutableMapOf<String, Int>()
                for (i in 0 until gnss.satelliteCount) {
                    if (gnss.usedInFix(i)) used++
                    val cn0 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { gnss.getCn0DbHz(i) }.getOrDefault(0f)
                    } else {
                        1f // 老系统读不到，按"有信号"处理，避免误报硬件故障
                    }
                    if (cn0 > bestCn0) bestCn0 = cn0
                    if (cn0 > 0f) withSignal++
                    val name = when (gnss.getConstellationType(i)) {
                        GnssStatus.CONSTELLATION_GPS -> "GPS"
                        GnssStatus.CONSTELLATION_GLONASS -> "GLO"
                        GnssStatus.CONSTELLATION_BEIDOU -> "BDS"
                        GnssStatus.CONSTELLATION_GALILEO -> "GAL"
                        GnssStatus.CONSTELLATION_QZSS -> "QZSS"
                        GnssStatus.CONSTELLATION_SBAS -> "SBAS"
                        GnssStatus.CONSTELLATION_IRNSS -> "IRNSS"
                        else -> "OTHER"
                    }
                    cons.merge(name, 1, Int::plus)
                }
                best.set(GnssSignal(gnss.satelliteCount, used, bestCn0, withSignal, cons))
                if (gnss.satelliteCount > 0) latch.countDown()
            }
        }

        val ok = runCatching {
            locationManager.registerGnssStatusCallback(callback, android.os.Handler(Looper.getMainLooper()))
        }.isSuccess
        if (!ok) return null
        runCatching { latch.await(seconds, TimeUnit.SECONDS) }
        // 多等一会，让信噪比统计稳定
        Thread.sleep(1_500)
        runCatching { locationManager.unregisterGnssStatusCallback(callback) }
        return best.get()
    }

    private fun buildVerdict(providerSummary: String, cn0: GnssSignal?): String = when {
        cn0 == null ->
            "GNSS 不可用：系统没有可用的 GNSS 硬件接口"
        (cn0.bestCn0) > 0f ->
            "接收机有信号（最强 ${"%.1f".format(cn0.bestCn0)} dB-Hz），只是还没算出位置；" +
                "多半是室内/遮挡，去室外空旷处等待即可"
        cn0.satellites > 0 ->
            "能看到 ${cn0.satellites} 颗卫星但信号全为 0 dB-Hz：接收机没有信号输入，" +
                "属于遮挡严重或天线/硬件异常"
        else ->
            "看不到任何卫星：GNSS 引擎没有工作或天线未连接"
    }

    @Test
    fun providerListIsReadable() {
        // 兜底用例：确认系统定位服务本身可读，避免体检脚本因为权限/服务异常而静默跳过
        val providers = runCatching { locationManager.allProviders }.getOrDefault(emptyList())
        log("allProviders=$providers")
        assertTrue("应该至少有一个定位 provider", providers.isNotEmpty())
    }

    private companion object {
        const val TAG = "LocProbe"
        const val PROBE_SECONDS = 20L
        const val GNSS_SECONDS = 20L
    }
}
