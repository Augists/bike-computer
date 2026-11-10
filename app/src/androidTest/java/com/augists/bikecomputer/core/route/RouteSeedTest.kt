package com.augists.bikecomputer.core.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.augists.bikecomputer.core.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * 把一条测试路线写进 App 的**真实数据库**并设为跟随路线。
 *
 * 用途：绕开系统文件选择器（在墨水屏设备上触摸不可靠），
 * 直接验证"开始骑行时加载路线 + 表盘显示转向提示"这条链路。
 *
 * 手动执行：
 *   adb shell am instrument -w \
 *     -e class com.augists.bikecomputer.core.route.RouteSeedTest \
 *     com.augists.bikecomputer.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class RouteSeedTest {

    /** 向北约 450 米，再向东约 450 米（一个 90 度右转） */
    private fun buildGpx(): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"seed\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("<trk><name>测试环线</name><trkseg>\n")

        for (i in 0 until 45) {
            val lat = 39.9200 + i * 0.0000898
            sb.append(
                String.format(
                    Locale.US,
                    "  <trkpt lat=\"%.7f\" lon=\"116.4000000\"><ele>%.1f</ele></trkpt>\n",
                    lat, 50.0 + i * 1.5,
                ),
            )
        }
        for (i in 1 until 45) {
            val lon = 116.4000 + i * 0.000117
            sb.append(
                String.format(
                    Locale.US,
                    "  <trkpt lat=\"39.9240402\" lon=\"%.7f\"><ele>%.1f</ele></trkpt>\n",
                    lon, 117.5 - i * 0.5,
                ),
            )
        }
        sb.append("</trkseg></trk></gpx>\n")
        return sb.toString()
    }

    @Test
    fun seedActiveRouteIntoRealDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = AppDatabase.get(context).rideDao()

        val result = RouteImporter.importBytes(dao, buildGpx().toByteArray(Charsets.UTF_8))
        assertTrue(
            "导入失败：${(result as? RouteImportResult.Failure)?.reason}",
            result is RouteImportResult.Success,
        )

        val routes = dao.observeRoutes().first()
        val route = routes.first { it.name == "测试环线" }
        dao.clearActiveRoute()
        dao.setActiveRoute(route.id)

        assertEquals(route.id, dao.activeRoute()?.id)
        assertTrue("路线总长应该大于 500 米", route.totalDistanceM > 500)
    }
}
