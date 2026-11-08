package com.augists.bikecomputer

import android.view.View
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 冒烟测试：真正启动 MainActivity，走一遍 Application.onCreate →
 * Room 建库 → DataStore → Compose 首帧的完整链路。
 * 这条链路里任何一处抛异常都会让该测试失败。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppLaunchTest {

    @Test
    fun application_starts_and_renders_first_frame() {
        val scenario = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = scenario.get()

        assertNotNull(activity.window.decorView)
        // Compose 的根 View 已经被挂载
        val decor = activity.window.decorView as android.view.ViewGroup
        assertTrue("decorView 应该至少有一个子 View", decor.childCount > 0)
        assertTrue("decorView 应该已经被测量", decor.measuredWidth > 0 || decor.width > 0)

        assertTrue(
            "Compose 内容应该已经完成布局",
            decor.getChildAt(0).visibility == View.VISIBLE,
        )

        scenario.pause().stop().destroy()
    }
}
