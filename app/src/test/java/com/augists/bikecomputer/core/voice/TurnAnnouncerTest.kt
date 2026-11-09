package com.augists.bikecomputer.core.voice

import com.augists.bikecomputer.core.route.Maneuver
import com.augists.bikecomputer.core.route.RouteProgress
import com.augists.bikecomputer.core.route.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnAnnouncerTest {

    private fun progress(
        maneuverAt: Double,
        remainingToManeuver: Double,
        direction: TurnDirection = TurnDirection.RIGHT,
    ): RouteProgress = RouteProgress(
        distanceAlongM = maneuverAt - remainingToManeuver,
        remainingM = 1_000.0,
        remainingAscentM = 0.0,
        offRouteM = 0.0,
        fraction = 0.5,
        nextManeuver = Maneuver(maneuverAt, direction, 90.0),
        distanceToNextM = remainingToManeuver,
    )

    @Test
    fun `由远及近依次播报三次`() {
        val announcer = TurnAnnouncer()
        assertEquals(TurnCue.FAR, announcer.onProgress(progress(1000.0, 290.0))?.cue)
        assertNull(announcer.onProgress(progress(1000.0, 200.0)))
        assertEquals(TurnCue.NEAR, announcer.onProgress(progress(1000.0, 70.0))?.cue)
        assertNull(announcer.onProgress(progress(1000.0, 40.0)))
        assertEquals(TurnCue.NOW, announcer.onProgress(progress(1000.0, 10.0))?.cue)
    }

    @Test
    fun `同一时机不会重复播报`() {
        val announcer = TurnAnnouncer()
        assertEquals(TurnCue.FAR, announcer.onProgress(progress(1000.0, 280.0))?.cue)
        repeat(5) { assertNull(announcer.onProgress(progress(1000.0, 250.0))) }
    }

    @Test
    fun `过了这个路口后下一个路口重新播报`() {
        val announcer = TurnAnnouncer()
        announcer.onProgress(progress(1000.0, 280.0))
        announcer.onProgress(progress(1000.0, 10.0))
        // 现在指向下一个路口
        assertEquals(TurnCue.FAR, announcer.onProgress(progress(2000.0, 250.0))?.cue)
    }

    @Test
    fun `距离很远时不播报`() {
        val announcer = TurnAnnouncer()
        assertNull(announcer.onProgress(progress(5000.0, 2000.0)))
    }

    @Test
    fun `没有转向点时返回 null`() {
        val announcer = TurnAnnouncer()
        val noTurn = RouteProgress(100.0, 900.0, 0.0, 0.0, 0.1, null, 0.0)
        assertNull(announcer.onProgress(noTurn))
    }

    @Test
    fun `左转的播报文本正确`() {
        val text = AnnouncementText.toSentence(
            Announcement(TurnCue.NEAR, TurnDirection.LEFT, 75),
        )
        assertTrue(text.contains("左转"))
        assertTrue(text.contains("75"))
    }

    @Test
    fun `远处距离按十米取整`() {
        val text = AnnouncementText.toSentence(
            Announcement(TurnCue.FAR, TurnDirection.RIGHT, 287),
        )
        assertTrue("text=$text", text.contains("280"))
    }

    @Test
    fun `立即转向时只说方向`() {
        val text = AnnouncementText.toSentence(
            Announcement(TurnCue.NOW, TurnDirection.RIGHT, 5),
        )
        assertEquals("右转", text)
    }
}
