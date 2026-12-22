package com.augists.bikecomputer.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RouteEntity
import com.augists.bikecomputer.ui.route.RouteManager
import androidx.room.Room
import org.junit.After
import com.augists.bikecomputer.ui.theme.BikeComputerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RouteScreenTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: AppDatabase

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(5000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `不退出路线页即可看到跟随改名和取消结果`() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val dao = db.rideDao()
        runBlocking {
            dao.upsertRoute(RouteEntity("route", "湖边", 1200.0, 20.0, 1, byteArrayOf()))
        }
        compose.setContent { BikeComputerTheme { RouteManager(dao, false, {}, {}) } }
        awaitText("设为跟随")
        compose.onNodeWithText("设为跟随").performClick()
        awaitText("跟随中")
        // 模拟另一个入口改名，列表必须通过 Room 的观察流自行更新。
        runBlocking { dao.renameRoute("route", "环湖") }
        awaitText("环湖")
        compose.onNodeWithText("取消跟随").performClick()
        awaitText("设为跟随")
        compose.onNodeWithText("跟随中").assertDoesNotExist()
    }
}
