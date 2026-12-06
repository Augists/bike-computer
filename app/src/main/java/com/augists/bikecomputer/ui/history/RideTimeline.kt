package com.augists.bikecomputer.ui.history

import com.augists.bikecomputer.core.data.TrackPointEntity
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal class RideTimeline(points: List<TrackPointEntity>) {
    private val offsets = LongArray(points.size)
    val durationMs: Long
        get() = offsets.last()

    init {
        val startMs = points.first().elapsedMs
        for (index in 1..points.lastIndex) {
            offsets[index] = (points[index].elapsedMs - startMs).coerceAtLeast(offsets[index - 1])
        }
    }

    fun elapsedMs(index: Int): Long = offsets[index]

    fun progressAt(index: Int): Float =
        if (durationMs == 0L) index.toFloat() / offsets.lastIndex
        else (offsets[index].toDouble() / durationMs).toFloat()

    fun nearestPoint(progress: Float): Int {
        if (progress <= 0f) return 0
        if (progress >= 1f) return offsets.lastIndex
        if (durationMs == 0L) return (progress * offsets.lastIndex).roundToInt()

        val timeMs = (progress.toDouble() * durationMs).roundToLong()
        val match = offsets.binarySearch(timeMs)
        if (match >= 0) return match

        val next = -match - 1
        val previous = next - 1
        return if (timeMs - offsets[previous] <= offsets[next] - timeMs) previous else next
    }
}
