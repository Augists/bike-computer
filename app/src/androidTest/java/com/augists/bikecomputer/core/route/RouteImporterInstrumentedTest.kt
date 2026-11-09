package com.augists.bikecomputer.core.route

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.augists.bikecomputer.core.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 真机上的完整导入链路：写文件 → file:// URI → ContentResolver 读取 → 解析 → 落库。
 *
 * 单元测试覆盖了解析和存储，但"从 Uri 读字节"这一段只有真机才跑得到。
 */
@RunWith(AndroidJUnit4::class)
class RouteImporterInstrumentedTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    private val gpx = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="test" xmlns="http://www.topografix.com/GPX/1/1">
          <trk><name>真机测试路线</name><trkseg>
            <trkpt lat="39.9200" lon="116.4000"><ele>50.0</ele></trkpt>
            <trkpt lat="39.9209" lon="116.4000"><ele>60.0</ele></trkpt>
            <trkpt lat="39.9218" lon="116.4000"><ele>70.0</ele></trkpt>
          </trkseg></trk>
        </gpx>
    """.trimIndent()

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

    @Test
    fun importsFromFileUri() = runBlocking {
        val file = File(context.cacheDir, "import-test.gpx")
        file.writeBytes(gpx.toByteArray(Charsets.UTF_8))

        val result = RouteImporter.importFromUri(context, db.rideDao(), Uri.fromFile(file))
        assertTrue("导入失败：${(result as? RouteImportResult.Failure)?.reason}", result is RouteImportResult.Success)

        val routes = db.rideDao().observeRoutes().first()
        assertEquals(1, routes.size)
        assertEquals("真机测试路线", routes.first().name)
        assertTrue(routes.first().pointsBlob.size > 0)
    }

    @Test
    fun importsFromUtf8BytesWithBom() = runBlocking {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val file = File(context.cacheDir, "import-bom.gpx")
        file.writeBytes(bom + gpx.toByteArray(Charsets.UTF_8))

        val result = RouteImporter.importFromUri(context, db.rideDao(), Uri.fromFile(file))
        assertTrue("带 BOM 时导入失败", result is RouteImportResult.Success)
    }

    @Test
    fun rejectsGarbage() = runBlocking {
        val file = File(context.cacheDir, "garbage.gpx")
        file.writeText("这不是 GPX")

        val result = RouteImporter.importFromUri(context, db.rideDao(), Uri.fromFile(file))
        assertTrue(result is RouteImportResult.Failure)
        assertEquals(0, db.rideDao().observeRoutes().first().size)
    }
}
