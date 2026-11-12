package com.augists.bikecomputer.core.nav

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.geo.Geo
import com.augists.bikecomputer.core.route.RouteCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 验算坐标系转换：读真实数据库里由高德规划、经过 GCJ-02 → WGS-84 转换的路线，
 * 检查它的起点是否和 GPS 起始点吻合。
 *
 * 如果转换漏掉或者方向搞反，偏差会在 500 米量级，这个测试立刻失败。
 */
@RunWith(AndroidJUnit4::class)
class NavRouteCoordinatesTest {

    /** 规划这条路线时用的 GPS 位置（WGS-84） */
    private val startLat = 39.908692
    private val startLon = 116.397477

    @Test
    fun activeRouteStartsNearGpsPosition() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = AppDatabase.get(context).rideDao()

        val entity = dao.activeRoute()
        assertTrue("当前没有跟随路线", entity != null)

        val points = RouteCodec.decode(entity!!.pointsBlob)
        assertTrue("路线点太少", points.size >= 2)

        val first = points.first()
        val distance = Geo.distanceMeters(startLat, startLon, first.lat, first.lon)
        println("路线名=${entity.name} 点数=${points.size} 起点偏差=${distance}米")
        assertTrue("起点离 GPS 位置 ${distance} 米，坐标系转换可能有问题", distance < 100.0)

        // 终点必须在北京市范围内（兜底检查没跑到别的城市去）
        val last = points.last()
        assertTrue("终点纬度异常: ${last.lat}", last.lat in 39.5..40.5)
        assertTrue("终点经度异常: ${last.lon}", last.lon in 116.0..117.0)
    }
}
