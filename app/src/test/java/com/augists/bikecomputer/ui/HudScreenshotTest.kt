package com.augists.bikecomputer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.record.IdleContent
import com.augists.bikecomputer.ui.record.RidingContent
import com.augists.bikecomputer.ui.theme.BikeComputerTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * 在 JVM 上用 Robolectric 真实渲染 Compose 界面并导出 PNG。
 *
 * 刻意不使用 Compose 测试规则：它在 Robolectric 下依赖 Espresso 空闲检测，
 * 遇到持续动画时会一直等不到 idle。这里直接构建 Activity、手动测量布局、
 * 把 decorView 画进 Bitmap，行为可控且不依赖真机。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class HudScreenshotTest {

    private val outDir = File("build/screenshots").apply { mkdirs() }

    private fun render(
        name: String,
        nightMode: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { BikeComputerTheme(nightMode = nightMode) { content() } }

        val mainLooper = shadowOf(Looper.getMainLooper())
        repeat(3) { mainLooper.idle() }

        val metrics = activity.resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, width, height)
        mainLooper.idle()

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bitmap))

        val file = File(outDir, name)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()

        assertTrue("截图文件未生成: $name", file.exists() && file.length() > 1000)
        activity.finish()
    }

    private val gpsReady = GpsStatus(
        satellites = 12,
        usedInFix = 9,
        bestAccuracyM = 4f,
        hasFix = true,
        permissionGranted = true,
        providerEnabled = true,
        lastFixWallMs = 1_700_000_000_000L,
        nowWallMs = 1_700_000_000_500L,
        bestCn0DbHz = 38f,
    )

    private val runningSnapshot = RideSnapshot(
        distanceM = 12_480.0,
        elapsedMs = 31 * 60_000L + 12_000L,
        movingMs = 28 * 60_000L,
        ascentM = 186.0,
        descentM = 120.0,
        speedMps = 7.2,
        maxSpeedMps = 12.4,
        avgSpeedMps = 6.9,
        avgMovingSpeedMps = 7.4,
        altitudeM = 58.0,
        gradePercent = 2.4,
        caloriesKcal = 312.0,
        lapCount = 2,
    )

    @Test
    fun idle() {
        render("01-idle.png") {
            IdleContent(
                gps = gpsReady,
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
            )
        }
    }

    /** 用户报"一直定位中"时，界面必须明确告诉他是哪一种情况。 */
    @Test
    fun idleNoPermission() {
        render("07-gps-no-permission.png") {
            IdleContent(
                gps = GpsStatus(permissionGranted = false, providerEnabled = true),
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
            )
        }
    }

    @Test
    fun idleLocationDisabled() {
        render("08-gps-disabled.png") {
            IdleContent(
                gps = GpsStatus(permissionGranted = true, providerEnabled = false),
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
            )
        }
    }

    @Test
    fun idleSearching() {
        render("09-gps-searching.png") {
            IdleContent(
                gps = GpsStatus(
                    satellites = 45,
                    usedInFix = 0,
                    permissionGranted = true,
                    providerEnabled = true,
                ),
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
            )
        }
    }

    @Test
    fun idleStale() {
        val now = System.currentTimeMillis()
        render("10-gps-stale.png") {
            IdleContent(
                gps = GpsStatus(
                    satellites = 8,
                    usedInFix = 3,
                    hasFix = true,
                    permissionGranted = true,
                    providerEnabled = true,
                    lastFixWallMs = now - 60_000L,
                    nowWallMs = now,
                ),
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
            )
        }
    }

    /** 只给了"大致位置"：文案必须说清楚要改成"精确位置"。 */
    @Test
    fun idleCoarseOnly() {
        render("11-gps-coarse-only.png") {
            IdleContent(
                gps = GpsStatus(permissionGranted = false, providerEnabled = true),
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
                coarseOnly = true,
            )
        }
    }

    /** 骑行途中定位出问题：状态栏要能看出来，并且可以点一下重试/去开定位。 */
    @Test
    fun ridingLocationDisabled() {
        render("12-riding-gps-disabled.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = GpsStatus(permissionGranted = true, providerEnabled = false),
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
            )
        }
    }

    /** 骑行中只有粗略定位：顶部必须出现"轨迹不会记录"的醒目警告。 */
    @Test
    fun ridingCoarseOnly() {
        render("13-riding-coarse.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot.copy(speedMps = 0.0, distanceM = 0.0),
                    gps = GpsStatus(
                        permissionGranted = true,
                        providerEnabled = true,
                        hasCoarseFix = true,
                        bestAccuracyM = 100f,
                    ),
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
            )
        }
    }

    @Test
    fun recording() {
        render("02-recording.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = gpsReady,
                    routeName = "周末环线",
                    routeProgress = com.augists.bikecomputer.core.route.RouteProgress(
                        distanceAlongM = 1_000.0,
                        remainingM = 2_000.0,
                        remainingAscentM = 50.0,
                        offRouteM = 4.0,
                        fraction = 0.33,
                        nextManeuver = com.augists.bikecomputer.core.route.Maneuver(
                            distanceFromStartM = 1_150.0,
                            direction = com.augists.bikecomputer.core.route.TurnDirection.RIGHT,
                            turnAngleDeg = 88.0,
                        ),
                        distanceToNextM = 150.0,
                    ),
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
            )
        }
    }

    @Test
    fun paused() {
        render("03-paused.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.PAUSED,
                    snapshot = runningSnapshot.copy(speedMps = 0.0),
                    gps = gpsReady,
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
            )
        }
    }

    @Test
    fun locked() {
        render("04-locked.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = gpsReady,
                ),
                imperial = false,
                locked = true,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
            )
        }
    }

    @Test
    fun routePage() {
        val points = (0 until 200).map { i ->
            val angle = i / 200.0 * 2.0 * Math.PI
            com.augists.bikecomputer.core.route.RoutePoint(
                lat = 39.9 + 0.004 * kotlin.math.sin(angle),
                lon = 116.4 + 0.005 * kotlin.math.cos(angle),
                elevationM = 50.0,
            )
        }
        render("06-route.png") {
            com.augists.bikecomputer.ui.record.RoutePage(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = gpsReady,
                    routeName = "周末环线",
                    routePoints = points,
                    routeProgress = com.augists.bikecomputer.core.route.RouteProgress(
                        distanceAlongM = 1_200.0,
                        remainingM = 800.0,
                        remainingAscentM = 45.0,
                        offRouteM = 12.0,
                        fraction = 0.6,
                    ),
                ),
                imperial = false,
            )
        }
    }

    @Test
    fun trackPreview() {
        val points = (0 until 240).map { i ->
            val angle = i / 240.0 * 2.0 * Math.PI
            com.augists.bikecomputer.core.data.TrackPointEntity(
                rideId = "r",
                seq = i,
                wallMs = i * 1000L,
                elapsedMs = i * 1000L,
                lat = 39.9 + 0.004 * kotlin.math.sin(angle) + 0.0008 * kotlin.math.sin(angle * 5),
                lon = 116.4 + 0.005 * kotlin.math.cos(angle),
                altitudeM = 50.0,
                speedMps = 6.0,
                bearingDeg = 0f,
                accuracyM = 5f,
            )
        }
        render("05-track.png") {
            com.augists.bikecomputer.ui.history.TrackPreviewCard(points = points)
        }
    }

    @Test
    fun idleNight() {
        render("14-idle-night.png", nightMode = true) {
            IdleContent(
                gps = gpsReady,
                onStart = {},
                onHistory = {},
                onSettings = {},
                onRoutes = {},
                onNavigate = {},
                activeRouteName = "奥森北园大环线",
                activeRouteDistanceM = 10_500.0,
                lastRideSummary = "11月09日 · 24.80 km · 56:18",
                nightMode = true,
            )
        }
    }

    @Test
    fun recordingNight() {
        render("15-recording-night.png", nightMode = true) {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = gpsReady,
                    sensors = com.augists.bikecomputer.core.ble.BleSensorState(
                        connectedAddress = "00:11:22:33:44:55",
                        connectedName = "Apple Watch",
                        heartRateBpm = 148,
                        cadenceRpm = 86,
                    ),
                    routeName = "奥森环线",
                    routeProgress = com.augists.bikecomputer.core.route.RouteProgress(
                        distanceAlongM = 1_000.0,
                        remainingM = 4_200.0,
                        remainingAscentM = 50.0,
                        offRouteM = 4.0,
                        fraction = 0.33,
                        nextManeuver = com.augists.bikecomputer.core.route.Maneuver(
                            distanceFromStartM = 1_150.0,
                            direction = com.augists.bikecomputer.core.route.TurnDirection.RIGHT,
                            turnAngleDeg = 88.0,
                        ),
                        distanceToNextM = 150.0,
                    ),
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
                nightMode = true,
            )
        }
    }

    @Test
    fun recordingCustomCompactHud() {
        render("18-recording-compact-custom.png") {
            RidingContent(
                state = UiRideState(
                    phase = RidePhase.RECORDING,
                    snapshot = runningSnapshot,
                    gps = gpsReady,
                    sensors = com.augists.bikecomputer.core.ble.BleSensorState(
                        connectedAddress = "00:11:22:33:44:55",
                        connectedName = "HR Strap",
                        heartRateBpm = 156,
                        cadenceRpm = 90,
                    ),
                ),
                imperial = false,
                locked = false,
                onUnlock = {},
                onPause = {},
                onResume = {},
                onLap = {},
                onStop = {},
                wallClock = "17:45",
                hudFields = listOf(
                    com.augists.bikecomputer.core.model.HudField.DISTANCE,
                    com.augists.bikecomputer.core.model.HudField.HEART_RATE,
                    com.augists.bikecomputer.core.model.HudField.GRADE,
                    com.augists.bikecomputer.core.model.HudField.ALTITUDE,
                ),
                hudCompactMode = true,
            )
        }
    }
}
