package com.augists.bikecomputer.core.voice

import com.augists.bikecomputer.core.route.RouteProgress
import com.augists.bikecomputer.core.route.TurnDirection

/** 播报时机。 */
enum class TurnCue { FAR, NEAR, NOW }

data class Announcement(
    val cue: TurnCue,
    val direction: TurnDirection,
    /** 播报瞬间距转向点还有多少米 */
    val meters: Int,
)

/**
 * 决定"什么时候该说话"。
 *
 * 纯逻辑：输入是每次定位算出的路线进度，输出是这次要不要播报。
 * 同一次转弯的三个时机（远/近/现在）各只播一次，过了这个路口自动重置。
 */
class TurnAnnouncer(
    private val farM: Double = 300.0,
    private val nearM: Double = 80.0,
    private val nowM: Double = 20.0,
) {
    /** 当前正在播报的转向点（用距起点的距离标识），换了就重置 */
    private var currentManeuverAt = Double.NaN
    private val announced = mutableSetOf<TurnCue>()

    fun onProgress(progress: RouteProgress): Announcement? {
        val maneuver = progress.nextManeuver ?: return null

        if (maneuver.distanceFromStartM != currentManeuverAt) {
            currentManeuverAt = maneuver.distanceFromStartM
            announced.clear()
        }

        val remaining = progress.distanceToNextM
        val cue = when {
            remaining <= nowM && TurnCue.NOW !in announced -> TurnCue.NOW
            remaining <= nearM && TurnCue.NEAR !in announced -> TurnCue.NEAR
            remaining <= farM && TurnCue.FAR !in announced -> TurnCue.FAR
            else -> return null
        }
        announced += cue
        return Announcement(
            cue = cue,
            direction = maneuver.direction,
            meters = remaining.toInt(),
        )
    }

    fun reset() {
        currentManeuverAt = Double.NaN
        announced.clear()
    }
}

/** 把播报内容转成一句话。单独拆出来方便测试和以后接多语言。 */
object AnnouncementText {
    fun toSentence(announcement: Announcement): String {
        val turn = if (announcement.direction == TurnDirection.RIGHT) "右转" else "左转"
        return when (announcement.cue) {
            TurnCue.FAR -> "前方 ${roundToTen(announcement.meters)} 米$turn"
            TurnCue.NEAR -> "注意，前方 ${announcement.meters} 米$turn"
            TurnCue.NOW -> turn
        }
    }

    private fun roundToTen(meters: Int): Int {
        if (meters < 50) return meters
        return (meters / 10) * 10
    }
}
