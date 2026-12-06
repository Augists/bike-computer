package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.data.trackSegmentRanges
import com.augists.bikecomputer.core.data.trackSegmentStarts
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlin.math.cos
import kotlin.math.min

/**
 * 把轨迹点投影成一张瑞士风格网格形状预览图。
 * 不依赖任何地图 SDK：按经纬度跨度的实际米数等比缩放，画出安全橙/琥珀轨迹与起终点。
 */
@Composable
fun TrackPreviewCard(
    points: List<TrackPointEntity>,
    modifier: Modifier = Modifier,
    selectedPoint: TrackPointEntity? = null,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(shape)
            .background(c.surfaceSubtle)
            .border(1.5.dp, c.borderStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (points.size < 2) {
            Text(text = "没有足够的轨迹点", style = LabelStyle, color = c.textSecondary)
        } else {
            TrackPreview(points, Modifier.fillMaxSize().padding(20.dp), selectedPoint)
        }
    }
}

@Composable
internal fun TrackPreview(
    points: List<TrackPointEntity>,
    modifier: Modifier = Modifier,
    selectedPoint: TrackPointEntity? = null,
) {
    val c = BikeTheme.colors
    val selection = rememberUpdatedState(selectedPoint)
    Box(modifier = modifier.drawWithCache {
        if (points.size < 2) return@drawWithCache onDrawBehind {}

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLon = points.minOf { it.lon }
        val maxLon = points.maxOf { it.lon }
        val midLat = (minLat + maxLat) / 2.0

        val metersPerDegree = 111_320.0 * cos(Math.toRadians(midLat))
        val spanX = ((maxLon - minLon) * metersPerDegree).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
        val scale = min(size.width / spanX, size.height / spanY).toFloat()

        val offsetX = (size.width - spanX.toFloat() * scale) / 2f
        val offsetY = (size.height - spanY.toFloat() * scale) / 2f

        fun project(p: TrackPointEntity): Offset {
            val x = ((p.lon - minLon) * metersPerDegree).toFloat() * scale
            val y = ((maxLat - p.lat) * 110_540.0).toFloat() * scale
            return Offset(offsetX + x, offsetY + y)
        }

        val path = Path()
        for (range in trackSegmentRanges(points.size, points.trackSegmentStarts())) {
            val sampled = simplify(points.subList(range.first, range.last + 1), 600)
            sampled.forEachIndexed { index, point ->
                val position = project(point)
                if (index == 0) path.moveTo(position.x, position.y) else path.lineTo(position.x, position.y)
            }
        }

        val start = project(points.first())
        val end = project(points.last())
        val grid = c.borderSubtle.copy(alpha = 0.55f)
        onDrawBehind {
            drawLine(grid, Offset(0f, size.height * 0.33f), Offset(size.width, size.height * 0.33f), 1.dp.toPx())
            drawLine(grid, Offset(0f, size.height * 0.66f), Offset(size.width, size.height * 0.66f), 1.dp.toPx())
            drawLine(grid, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), 1.dp.toPx())
            drawLine(grid, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), 1.dp.toPx())

            drawPath(
                path,
                c.accent,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(color = c.surface, radius = 6.5.dp.toPx(), center = start)
            drawCircle(color = c.success, radius = 4.5.dp.toPx(), center = start)
            drawCircle(color = c.surface, radius = 6.5.dp.toPx(), center = end)
            drawCircle(color = c.textPrimary, radius = 4.5.dp.toPx(), center = end)
            selection.value?.let { point ->
                val position = project(point)
                drawCircle(color = c.surface, radius = 7.5.dp.toPx(), center = position)
                drawCircle(color = c.info, radius = 5.dp.toPx(), center = position)
            }
        }
    })
}

private fun simplify(points: List<TrackPointEntity>, target: Int): List<TrackPointEntity> {
    if (points.size <= target) return points
    val step = points.size.toFloat() / target
    return (0 until target).map { i ->
        points[(i * step).toInt().coerceAtMost(points.lastIndex)]
    } + points.last()
}
