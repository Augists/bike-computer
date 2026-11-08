package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import kotlin.math.cos
import kotlin.math.min

/**
 * 把轨迹点投影成一张形状预览图。
 *
 * 不依赖任何地图 SDK：按经纬度跨度的实际米数等比缩放，
 * 只画折线 + 起终点，足够看出"今天骑了个什么形状"。
 */
@Composable
fun TrackPreviewCard(points: List<TrackPointEntity>, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark),
        contentAlignment = Alignment.Center,
    ) {
        if (points.size < 2) {
            Text(text = "没有足够的轨迹点", style = LabelStyle)
        } else {
            TrackPreview(points = points, modifier = Modifier.fillMaxSize().padding(20.dp))
        }
    }
}

@Composable
internal fun TrackPreview(points: List<TrackPointEntity>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val sampled = simplify(points, 600)
        if (sampled.size < 2) return@Canvas

        val minLat = sampled.minOf { it.lat }
        val maxLat = sampled.maxOf { it.lat }
        val minLon = sampled.minOf { it.lon }
        val maxLon = sampled.maxOf { it.lon }
        val midLat = (minLat + maxLat) / 2.0

        // 换算成米，保证形状不被拉伸
        val spanX = ((maxLon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
        val scale = min(size.width / spanX, size.height / spanY).toFloat()

        val offsetX = (size.width - spanX.toFloat() * scale) / 2f
        val offsetY = (size.height - spanY.toFloat() * scale) / 2f

        fun project(p: TrackPointEntity): Offset {
            val x = ((p.lon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).toFloat() * scale
            val y = ((maxLat - p.lat) * 110_540.0).toFloat() * scale
            return Offset(offsetX + x, offsetY + y)
        }

        val path = Path()
        sampled.forEachIndexed { index, p ->
            val o = project(p)
            if (index == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }

        drawPath(
            path = path,
            color = Accent,
            style = Stroke(width = 3f, cap = StrokeCap.Round),
        )

        // 起点绿、终点红，方便快速判断方向
        val start = project(sampled.first())
        val end = project(sampled.last())
        drawCircle(color = Color(0xFF3DDC84), radius = 7f, center = start)
        drawCircle(color = Color(0xFFFF5252), radius = 7f, center = end)
    }
}

private fun simplify(points: List<TrackPointEntity>, target: Int): List<TrackPointEntity> {
    if (points.size <= target) return points
    val step = points.size.toFloat() / target
    return (0 until target).map { i ->
        points[(i * step).toInt().coerceAtMost(points.lastIndex)]
    } + points.last()
}
