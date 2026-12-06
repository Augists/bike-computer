package com.augists.bikecomputer.core.export

import androidx.test.core.app.ApplicationProvider
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RidePosterExporterTest {

    @Test
    fun generatesNonEmptyDayAndNightPosters() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val ride = RideEntity(
            id = "poster-test",
            name = "环元荡湖 21km",
            startedAtMs = 1_765_000_000_000L,
            endedAtMs = 1_765_003_300_000L,
            distanceM = 21_790.0,
            movingMs = 3_285_000L,
            elapsedMs = 3_300_000L,
            ascentM = 189.0,
            descentM = 182.0,
            avgSpeedMps = 6.6,
            avgMovingSpeedMps = 6.63,
            maxSpeedMps = 12.9,
            caloriesKcal = 670.0,
            finished = true,
        )
        val points = (0 until 120).map { i ->
            val a = i / 120.0 * 2.0 * Math.PI
            TrackPointEntity(
                rideId = ride.id,
                seq = i,
                wallMs = ride.startedAtMs + i * 1000L,
                elapsedMs = i * 1000L,
                lat = 31.08 + 0.015 * sin(a),
                lon = 120.90 + 0.020 * cos(a),
                altitudeM = 14.0 + 6.0 * sin(a * 2),
                speedMps = 6.0 + 3.0 * sin(a * 3).coerceAtLeast(0.0),
                bearingDeg = 0f,
                accuracyM = 4f,
            )
        }

        val outDir = java.io.File("build/screenshots").apply { mkdirs() }
        val dayFile = RidePosterExporter.buildPoster(context, ride, points, imperial = false, nightMode = false)
        assertTrue("日间海报未生成或过小", dayFile.exists() && dayFile.length() > 10_000)
        dayFile.copyTo(java.io.File(outDir, "16-poster-day.png"), overwrite = true)

        val nightFile = RidePosterExporter.buildPoster(context, ride, points, imperial = false, nightMode = true)
        assertTrue("夜间海报未生成或过小", nightFile.exists() && nightFile.length() > 10_000)
        nightFile.copyTo(java.io.File(outDir, "17-poster-night.png"), overwrite = true)
    }
}
