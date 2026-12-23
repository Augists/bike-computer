package com.augists.bikecomputer.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 用内存数据库验证所有 SQL。
 *
 * KSP 只能校验注解，真正的 SQL 语法、列名、保留字问题要到运行时才暴露，
 * 这个测试就是用来在编译期之外把这类问题拦住的。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RideDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: RideDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.rideDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun ride(id: String, startedAt: Long) = RideEntity(
        id = id,
        startedAtMs = startedAt,
        distanceM = 10_000.0,
        name = "测试",
    )

    private fun point(rideId: String, seq: Int) = TrackPointEntity(
        rideId = rideId,
        seq = seq,
        wallMs = 1_700_000_000_000L + seq * 1000L,
        elapsedMs = seq * 1000L,
        lat = 39.9 + seq * 1e-4,
        lon = 116.4,
        altitudeM = 50.0,
        speedMps = 6.0,
        bearingDeg = 0f,
        accuracyM = 5f,
    )

    @Test
    fun `迁移完整保留各表且中断回滚重复导入不覆盖`() = runBlocking {
        val r = ride("test", 1234).copy(finished = true)
        val points = listOf(point(r.id, 0), point(r.id, 1).copy(startsSegment = true, hrBpm = 123))
        val lap = LapEntity(r.id, 1, 453.1, 60000, 5.3, 7.1)
        val route = RouteEntity("route", "返程", 10.0, 3.0, 333, byteArrayOf(3, 5), true)
        dao.upsertRide(r)
        dao.insertPoints(points)
        dao.insertLaps(listOf(lap))
        dao.upsertRoute(route)
        val bytes = java.io.ByteArrayOutputStream().also { RideTransfer.write(db, it) }.toByteArray()
        db.clearAllTables()
        assertTrue(runCatching { RideTransfer.read(db, bytes.copyOf(bytes.size - 4).inputStream()) }.isFailure)
        assertNull(dao.getRide(r.id))
        assertEquals(listOf(1, 2, 1, 1), RideTransfer.read(db, bytes.inputStream()))
        assertEquals(r, dao.getRide(r.id))
        assertEquals(points, dao.getPoints(r.id))
        assertEquals(listOf(lap), dao.getLaps(r.id))
        assertEquals(route, dao.activeRoute())
        assertTrue(runCatching { RideTransfer.read(db, bytes.inputStream()) }.isFailure)
        assertEquals(r, dao.getRide(r.id))
    }

    @Test
    fun `有轨迹筛选依据定位点而非里程且排除未完成记录`() = runBlocking {
        dao.upsertRide(ride("wheel", 1).copy(finished = true))
        dao.upsertRide(ride("gps", 2).copy(finished = true, distanceM = 0.0))
        dao.upsertRide(ride("pending", 3))
        dao.insertPoints(listOf(point("gps", 0), point("pending", 0), point("pending", 1)))
        assertTrue(dao.observeTrackedRides().first().isEmpty())
        dao.insertPoints(listOf(point("gps", 1)))
        assertEquals(listOf("gps"), dao.observeTrackedRides().first().map { it.id })
    }

    @Test
    fun `骑行与轨迹点可以读写`() = runBlocking {
        dao.upsertRide(ride("r1", 1000L))
        dao.insertPoints(listOf(point("r1", 0), point("r1", 1), point("r1", 2)))

        val loaded = dao.getRide("r1")
        assertEquals(10_000.0, loaded!!.distanceM, 0.001)
        assertEquals(3, dao.pointCount("r1"))

        val points = dao.getPoints("r1")
        assertEquals(3, points.size)
        assertEquals(0, points.first().seq)
        assertTrue("点应按 seq 升序", points[1].elapsedMs < points[2].elapsedMs)
    }

    @Test
    fun `骑行列表按开始时间倒序`() = runBlocking {
        dao.upsertRide(ride("old", 1_000L))
        dao.upsertRide(ride("new", 9_000L))
        dao.upsertRide(ride("mid", 5_000L))

        val ids = dao.observeRides().first().map { it.id }
        assertEquals(listOf("new", "mid", "old"), ids)
    }

    @Test
    fun `历史缩略图限制读取量并保留首末点和断点`() = runBlocking {
        val points = (0..199).map { seq -> point("r1", seq).copy(startsSegment = seq == 81) }
        dao.insertPoints(points)
        dao.insertPoints(listOf(point("other", 200)))

        val thumbnail = dao.getTrackThumbnail("r1")
        assertTrue(thumbnail.size in 2..49)
        assertEquals(points.first().lat, thumbnail.first().lat, 0.0)
        assertEquals(points.last().lat, thumbnail.last().lat, 0.0)
        assertEquals(points[81].lat, thumbnail.single { it.startsSegment }.lat, 0.0)
        assertTrue(dao.getTrackThumbnail("missing").isEmpty())
    }

    @Test
    fun `未结束的骑行能被查出来`() = runBlocking {
        dao.upsertRide(ride("finished", 1_000L).copy(endedAtMs = 5_000L, finished = true))
        dao.upsertRide(ride("dangling", 2_000L))

        val dangling = dao.danglingRides()
        assertEquals(1, dangling.size)
        assertEquals("dangling", dangling.first().id)
    }

    @Test
    fun `分段可以写入并按序读出`() = runBlocking {
        dao.upsertRide(ride("r1", 1_000L))
        dao.insertLaps(
            listOf(
                LapEntity("r1", 2, 500.0, 60_000L, 8.3, 9.1),
                LapEntity("r1", 1, 480.0, 58_000L, 8.2, 9.0),
            ),
        )
        val laps = dao.getLaps("r1")
        assertEquals(2, laps.size)
        assertEquals(1, laps[0].lapIndex)
        assertEquals(2, laps[1].lapIndex)
    }

    @Test
    fun `删除骑行时轨迹点仍在`() = runBlocking {
        // 当前实现是分别删除，这里确认查询不会因为父记录消失而报错
        dao.upsertRide(ride("r1", 1_000L))
        dao.insertPoints(listOf(point("r1", 0)))
        dao.deleteRide("r1")
        assertNull(dao.getRide("r1"))
        dao.deletePoints("r1")
        assertEquals(0, dao.pointCount("r1"))
    }

    @Test
    fun `统计聚合只算已结束的骑行`() = runBlocking {
        dao.upsertRide(
            RideEntity(
                id = "a", startedAtMs = 1_000L, endedAtMs = 2_000L, finished = true,
                distanceM = 10_000.0, movingMs = 3_600_000L, ascentM = 100.0,
                avgMovingSpeedMps = 3.0,
            ),
        )
        dao.upsertRide(
            RideEntity(
                id = "b", startedAtMs = 2_000L, endedAtMs = 3_000L, finished = true,
                distanceM = 20_000.0, movingMs = 7_200_000L, ascentM = 200.0,
                avgMovingSpeedMps = 4.0,
            ),
        )
        // 还在进行中的骑行不应计入
        dao.upsertRide(RideEntity(id = "c", startedAtMs = 3_000L, distanceM = 9_999.0))

        assertEquals(2, dao.observeRideCountSince(0L).first())
        assertEquals(30_000.0, dao.observeDistanceSince(0L).first(), 0.01)
        assertEquals(10_800_000L, dao.observeMovingMsSince(0L).first())
        assertEquals(300.0, dao.observeAscentSince(0L).first(), 0.01)

        assertEquals(20_000.0, dao.observeBestDistance().first(), 0.01)
        assertEquals(200.0, dao.observeBestAscent().first(), 0.01)
        // 最快均速只统计 5 km 以上的骑行，这两条都超过 5 km
        assertEquals(4.0, dao.observeBestAvgSpeed().first(), 0.01)
    }

    @Test
    fun `时间窗口过滤生效`() = runBlocking {
        dao.upsertRide(
            RideEntity(id = "old", startedAtMs = 1_000L, finished = true, distanceM = 5_000.0),
        )
        dao.upsertRide(
            RideEntity(id = "new", startedAtMs = 9_000L, finished = true, distanceM = 7_000.0),
        )

        assertEquals(2, dao.observeRideCountSince(0L).first())
        assertEquals(1, dao.observeRideCountSince(5_000L).first())
        assertEquals(7_000.0, dao.observeDistanceSince(5_000L).first(), 0.01)
    }

    @Test
    fun `没有骑行时聚合返回零`() = runBlocking {
        assertEquals(0, dao.observeRideCountSince(0L).first())
        assertEquals(0.0, dao.observeDistanceSince(0L).first(), 0.001)
        assertEquals(0L, dao.observeMovingMsSince(0L).first())
        assertEquals(0.0, dao.observeBestDistance().first(), 0.001)
    }

    @Test
    fun `路线可以导入选中与删除`() = runBlocking {
        val blob = byteArrayOf(1, 2, 3, 4)
        dao.upsertRoute(
            RouteEntity(
                id = "route-1",
                name = "环湖",
                totalDistanceM = 12_000.0,
                totalAscentM = 120.0,
                createdAtMs = 1_000L,
                pointsBlob = blob,
            ),
        )
        dao.upsertRoute(
            RouteEntity(
                id = "route-2",
                name = "山路",
                totalDistanceM = 30_000.0,
                totalAscentM = 600.0,
                createdAtMs = 2_000L,
                pointsBlob = blob,
            ),
        )

        assertNull(dao.activeRoute())

        val before = dao.observeRoutes().first()
        assertEquals(before, dao.observeRoutes().first())
        dao.setActiveRoute("route-2")
        val selected = dao.observeRoutes().first()
        assertTrue(before != selected)
        assertEquals(1, dao.renameRoute("route-2", "山路往返"))
        val renamed = dao.observeRoutes().first()
        assertTrue(selected != renamed)
        assertEquals("山路往返", dao.activeRoute()?.name)
        assertTrue(blob.contentEquals(dao.activeRoute()?.pointsBlob))
        dao.setActiveRoute("missing")
        assertEquals("route-2", dao.activeRoute()?.id)

        dao.setActiveRoute("route-1")
        assertEquals(1, dao.observeRoutes().first().count { it.active })
        assertEquals("route-1", dao.activeRoute()?.id)

        val following = dao.observeRoutes().first()
        dao.clearActiveRoute()
        assertTrue(following != dao.observeRoutes().first())
        assertNull(dao.activeRoute())
        dao.deleteRoute("route-1")
        assertNull(dao.getRoute("route-1"))
        assertEquals(1, dao.observeRoutes().first().size)
    }
}
