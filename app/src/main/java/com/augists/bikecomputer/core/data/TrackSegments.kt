package com.augists.bikecomputer.core.data

fun List<TrackPointEntity>.trackSegmentStarts(): List<Int> =
    indices.drop(1).filter { this[it].startsSegment }

fun trackSegmentRanges(pointCount: Int, segmentStarts: List<Int>): List<IntRange> =
    (listOf(0) + segmentStarts + pointCount).zipWithNext { start, end -> start until end }
