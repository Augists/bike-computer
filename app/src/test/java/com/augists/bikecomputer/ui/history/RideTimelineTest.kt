package com.augists.bikecomputer.ui.history

import com.augists.bikecomputer.core.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class RideTimelineTest {
    @Test
    fun seeksByTimeAcrossAnUnevenSamplingGap() {
        val timeline = timeline(100_000L, 101_000L, 109_000L, 110_000L)

        assertEquals(10_000L, timeline.durationMs)
        assertEquals(1_000L, timeline.elapsedMs(1))
        assertEquals(0.9f, timeline.progressAt(2), 0.001f)
        assertEquals(1, timeline.nearestPoint(0.4f))
        assertEquals(2, timeline.nearestPoint(0.6f))
    }

    @Test
    fun reachesBothEndsEvenWhenSeveralPointsShareATimestamp() {
        val timeline = timeline(100L, 100L, 500L, 500L)

        assertEquals(0, timeline.nearestPoint(0f))
        assertEquals(3, timeline.nearestPoint(1f))
    }

    @Test
    fun canStillBrowsePointsWhenEveryTimestampMatches() {
        val timeline = timeline(100L, 100L, 100L)

        assertEquals(0L, timeline.durationMs)
        assertEquals(0.5f, timeline.progressAt(1), 0.001f)
        assertEquals(1, timeline.nearestPoint(0.5f))
    }

    private fun timeline(vararg timestamps: Long) = RideTimeline(
        timestamps.mapIndexed { index, time ->
            TrackPointEntity(
                rideId = "ride",
                seq = index,
                wallMs = 0L,
                elapsedMs = time,
                lat = 0.0,
                lon = 0.0,
                altitudeM = 0.0,
                speedMps = 0.0,
                bearingDeg = 0f,
                accuracyM = 0f,
            )
        },
    )
}
