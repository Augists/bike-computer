package com.augists.bikecomputer.core.location

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.augists.bikecomputer.core.model.GpsUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 定位源的 Robolectric 测试。
 *
 * 这些用例专门盯住"一直显示定位中"这一类问题：
 * 没权限、系统定位关闭、注册了却收不到点、需要重试……
 * 都是在没有真机的情况下就能跑出来的。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidLocationSourceTest {

    private lateinit var context: Context
    private lateinit var locationManager: LocationManager
    private lateinit var source: AndroidLocationSource

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        source = AndroidLocationSource(context)
    }

    private fun grantFineLocation() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun disableAllProviders() {
        val shadow = shadowOf(locationManager)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadow.setProviderEnabled(LocationManager.PASSIVE_PROVIDER, false)
    }

    private fun location(lat: Double = 39.908, lon: Double = 116.397) =
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat
            longitude = lon
            accuracy = 5f
            time = System.currentTimeMillis()
        }

    @Test
    fun `没有权限时状态是 NO_PERMISSION`() {
        disableAllProviders()
        source.start()
        assertEquals(GpsUiState.NO_PERMISSION, source.status.value.state)
    }

    @Test
    fun `系统定位全部关闭时状态是 LOCATION_DISABLED`() {
        grantFineLocation()
        disableAllProviders()
        source.start()
        assertEquals(GpsUiState.LOCATION_DISABLED, source.status.value.state)
    }

    @Test
    fun `定位服务关闭时不会注册监听`() {
        grantFineLocation()
        disableAllProviders()
        source.start()
        assertTrue(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())
    }

    @Test
    fun `有权限且 provider 开启时会注册监听`() {
        grantFineLocation()
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()
        assertFalse(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())
        assertEquals(GpsUiState.SEARCHING, source.status.value.state)
    }

    @Test
    fun `收到定位后状态变成 FIXED 并发出轨迹点`() = runBlocking {
        grantFineLocation()
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()

        val received = mutableListOf<com.augists.bikecomputer.core.model.LocationFix>()
        val job = launch(Dispatchers.Unconfined) { source.fixes.collect { received += it } }

        shadowOf(locationManager).simulateLocation(location())
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(GpsUiState.FIXED, source.status.value.state)
        assertTrue("应该发出至少一个轨迹点", received.isNotEmpty())
        assertEquals(39.908, received.first().lat, 1e-6)
        job.cancel()
    }

    @Test
    fun `不会拿系统缓存位置冒充已定位`() = runBlocking {
        grantFineLocation()
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(locationManager).setLastKnownLocation(LocationManager.GPS_PROVIDER, location())

        val received = mutableListOf<com.augists.bikecomputer.core.model.LocationFix>()
        val job = launch(Dispatchers.Unconfined) { source.fixes.collect { received += it } }

        source.start()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // 缓存位置可能是几十分钟前、甚至别的城市，不能显示成"GPS 已就绪"
        assertFalse("缓存位置不能冒充已定位", source.status.value.hasFix)
        assertEquals(GpsUiState.SEARCHING, source.status.value.state)
        assertTrue("缓存点不应该进轨迹", received.isEmpty())
        job.cancel()
    }

    @Test
    fun `只给大致位置权限时状态是 NO_PERMISSION 且不注册`() {
        // Android 12+ 用户可以在弹窗里选"大致位置"：GPS 拿不到，必须算没权限
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        source.start()

        assertEquals(GpsUiState.NO_PERMISSION, source.status.value.state)
        assertTrue(
            "只有大致位置时不应该注册 GPS 监听",
            shadowOf(locationManager).requestLocationUpdateListeners.isEmpty(),
        )
    }

    @Test
    fun `启动时没有权限，授权后 watchdog 会自动补注册`() {
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()
        assertTrue("没权限时不应该注册", shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())

        grantFineLocation()
        // 用户去设置里授权后回到 app：没有 onProviderEnabled 回调，只能靠 watchdog
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4))

        assertEquals(
            "授权后必须自动补上注册，否则会一直显示定位中",
            1,
            shadowOf(locationManager).requestLocationUpdateListeners.size,
        )
        assertTrue(source.status.value.permissionGranted)
        assertEquals(GpsUiState.SEARCHING, source.status.value.state)
    }

    @Test
    fun `启动时系统定位关闭，打开后 watchdog 会自动补注册`() {
        grantFineLocation()
        disableAllProviders()
        source.start()
        assertTrue(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())
        assertEquals(GpsUiState.LOCATION_DISABLED, source.status.value.state)

        // 用户在设置里打开定位
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4))

        assertEquals(
            "打开定位后必须自动补上注册",
            1,
            shadowOf(locationManager).requestLocationUpdateListeners.size,
        )
        assertEquals(GpsUiState.SEARCHING, source.status.value.state)
    }

    @Test
    fun `运行中再次 start 会补上缺失的注册`() {
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()
        assertTrue(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())

        // 例如：未授权时先开了记录页（start 被忽略），随后授权并点开始骑行
        grantFineLocation()
        source.start()

        assertEquals(1, shadowOf(locationManager).requestLocationUpdateListeners.size)
    }

    @Test
    fun `已经注册时再次 start 不会重复注册`() {
        grantFineLocation()
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()
        source.start()
        assertEquals(1, shadowOf(locationManager).requestLocationUpdateListeners.size)
    }

    @Test
    fun `stop 之后不再有监听`() {
        grantFineLocation()
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        source.start()
        assertFalse(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())

        source.stop()
        assertTrue(shadowOf(locationManager).requestLocationUpdateListeners.isEmpty())
        assertFalse(source.status.value.hasFix)
    }
}
