package com.augists.bikecomputer.core.export

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * 守卫 FileProvider 路径配置与所有导出/备份产物（GPX / TCX / 海报 / ZIP 备份），
 * 防止再次出现 file_paths.xml 漏配目录导致分享直接崩溃的 P0 问题。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExportFileProviderTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun declaredCachePaths(): Set<String> {
        val paths = mutableSetOf<String>()
        val parser = context.resources.getXml(R.xml.file_paths)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "cache-path") {
                val p = parser.getAttributeValue(null, "path").orEmpty().trim('/')
                if (p.isNotEmpty()) paths += p
            }
            event = parser.next()
        }
        return paths
    }

    private fun assertCoveredByFileProvider(file: File, declaredCacheDirs: Set<String>) {
        assertTrue("文件不存在: ${file.path}", file.exists() && file.length() > 0)
        val rel = file.canonicalFile.relativeTo(context.cacheDir.canonicalFile)
            .path.replace('\\', '/')
        val topDir = rel.substringBefore('/')
        assertTrue(
            "目录 '$topDir/' 未在 res/xml/file_paths.xml 中声明为 <cache-path>，真机分享将崩溃（已声明：$declaredCacheDirs）",
            topDir in declaredCacheDirs,
        )
    }

    @Test
    fun `所有导出产物所在目录均已在 file_paths 中声明并内容有效`() = runBlocking {
        val ride = RideEntity(
            id = "fp-1",
            name = "滨江骑行",
            startedAtMs = 1_765_000_000_000L,
            endedAtMs = 1_765_001_000_000L,
            distanceM = 6_200.0,
            movingMs = 950_000L,
            elapsedMs = 1_000_000L,
            ascentM = 45.0,
            descentM = 40.0,
            avgSpeedMps = 6.2,
            avgMovingSpeedMps = 6.5,
            maxSpeedMps = 10.2,
            caloriesKcal = 210.0,
            finished = true,
        )
        val points = listOf(
            TrackPointEntity("fp-1", 0, ride.startedAtMs, 0L, 31.20, 121.48, 10.0, 6.0, 0f, 5f, 140, 82),
            TrackPointEntity("fp-1", 1, ride.startedAtMs + 5000, 5000L, 31.21, 121.49, 12.0, 6.8, 0f, 5f, 146, 86),
        )
        val laps = listOf(LapEntity("fp-1", 1, 6_200.0, 950_000L, 6.5, 10.2))

        val dao = db.rideDao()
        dao.upsertRide(ride)
        dao.insertPoints(points)
        dao.insertLaps(laps)

        val declared = declaredCachePaths()

        val gpx = GpxExport.buildFile(context, ride, points)
        assertTrue(gpx.readText().contains("<gpx "))
        assertCoveredByFileProvider(gpx, declared)

        val tcx = TcxExport.buildFile(context, ride, points, laps)
        assertTrue(tcx.readText().contains("<TrainingCenterDatabase"))
        assertCoveredByFileProvider(tcx, declared)

        val poster = RidePosterExporter.buildPoster(context, ride, points, imperial = false, nightMode = false)
        assertCoveredByFileProvider(poster, declared)

        val backup = BackupExporter.build(context, dao)
        assertEquals(1, backup.rideCount)
        assertEquals(2, backup.pointCount)
        assertCoveredByFileProvider(backup.file, declared)
    }

    @Test
    fun `导出同名长标题的两条骑行时不会覆盖已分享的文件`() {
        val first = RideEntity(id = "first", name = "长距离骑行".repeat(70), startedAtMs = 1_765_000_000_000L)
        val second = first.copy(id = "second", startedAtMs = first.startedAtMs + 60_000L)
        val firstExport = GpxExport.buildFile(context, first, emptyList())
        val originalContents = firstExport.readText()
        val secondExport = GpxExport.buildFile(context, second, emptyList())

        assertTrue("同名骑行必须使用不同的分享 URI", firstExport != secondExport)
        assertEquals(originalContents, firstExport.readText())
        assertTrue(originalContents != secondExport.readText())
    }

    @Test
    fun `缓存清理仅保留最近指定数量文件`() {
        val dir = File(context.cacheDir, "prune_test").apply {
            deleteRecursively()
            mkdirs()
        }
        repeat(6) { i ->
            val f = File(dir, "f_$i.gpx")
            f.writeText("x")
            f.setLastModified(1_000_000L + i * 1000L)
        }
        GpxExport.pruneOldFiles(dir, keepLatest = 2)
        val remaining = dir.listFiles()?.map { it.name }?.sorted().orEmpty()
        assertEquals(listOf("f_4.gpx", "f_5.gpx"), remaining)
    }
}
