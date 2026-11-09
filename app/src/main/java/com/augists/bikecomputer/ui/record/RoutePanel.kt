package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.route.RoutePoint
import com.augists.bikecomputer.core.route.RouteProgress
import com.augists.bikecomputer.core.route.TurnDirection
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.min

/** 表盘第三页：路线跟随。没选路线时给出引导。 */
@Composable
internal fun RoutePage(state: UiRideState, imperial: Boolean) {
    val progress = state.routeProgress
    if (progress == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "未选择路线", color = TextPrimary, fontSize = 18.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "在「路线」里导入 GPX 并选中一条，\n开始骑行后这里会显示剩余距离和偏航提醒。",
                style = LabelStyle.copy(fontSize = 13.sp),
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = state.routeName ?: "路线",
            style = LabelStyle,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        NextTurnBanner(progress)

        Spacer(Modifier.height(12.dp))

        RouteMiniMap(
            points = state.routePoints,
            fraction = progress.fraction,
            modifier = Modifier.fillMaxWidth().height(160.dp),
        )

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            MetricCell(
                label = "剩余距离",
                value = Formatters.distance(progress.remainingM, imperial),
                unit = Formatters.distanceUnit(imperial),
            )
            MetricCell(
                label = "剩余爬升",
                value = Formatters.elevation(progress.remainingAscentM, imperial),
                unit = Formatters.elevationUnit(imperial),
            )
            MetricCell(
                label = "完成",
                value = "${(progress.fraction * 100).toInt()}",
                unit = "%",
            )
        }

        Spacer(Modifier.height(16.dp))
        DeviationBadge(progress)
    }
}

/** 常驻在主表盘顶部的转向条：骑行时不用翻页就能看到下一个转弯。 */
@Composable
internal fun TurnStrip(progress: RouteProgress) {
    val maneuver = progress.nextManeuver ?: return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TurnArrow(direction = maneuver.direction, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = "${progress.distanceToNextM.toInt()} m",
            color = TextPrimary,
            fontSize = 15.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (maneuver.direction == TurnDirection.RIGHT) "右转" else "左转",
            color = Accent,
            fontSize = 15.sp,
        )
    }
}

/** 下一个转向点的提示：箭头 + 距离 + 左/右转。 */
@Composable
private fun NextTurnBanner(progress: RouteProgress) {
    val maneuver = progress.nextManeuver
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (maneuver == null) {
            Text(text = "前方无转向 · 沿路线骑行", color = TextSecondary, fontSize = 14.sp)
            return@Row
        }
        TurnArrow(direction = maneuver.direction, modifier = Modifier.size(38.dp))
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = "前方 ${progress.distanceToNextM.toInt()} m",
                color = TextPrimary,
                fontSize = 18.sp,
            )
            Text(
                text = if (maneuver.direction == TurnDirection.RIGHT) "右转" else "左转",
                color = Accent,
                fontSize = 14.sp,
            )
        }
    }
}

/** 用 Canvas 画转向箭头，避免依赖字体里的箭头字符。 */
@Composable
private fun TurnArrow(direction: TurnDirection, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.13f
        val path = Path()
        if (direction == TurnDirection.RIGHT) {
            path.moveTo(w * 0.32f, h * 0.88f)
            path.lineTo(w * 0.32f, h * 0.45f)
            path.lineTo(w * 0.72f, h * 0.45f)
            path.moveTo(w * 0.55f, h * 0.26f)
            path.lineTo(w * 0.76f, h * 0.45f)
            path.lineTo(w * 0.55f, h * 0.64f)
        } else {
            path.moveTo(w * 0.68f, h * 0.88f)
            path.lineTo(w * 0.68f, h * 0.45f)
            path.lineTo(w * 0.28f, h * 0.45f)
            path.moveTo(w * 0.45f, h * 0.26f)
            path.lineTo(w * 0.24f, h * 0.45f)
            path.lineTo(w * 0.45f, h * 0.64f)
        }
        drawPath(
            path = path,
            color = Accent,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun DeviationBadge(progress: RouteProgress) {    val off = progress.offRouteM
    val (text, color) = when {
        progress.onRoute -> "在路线上" to Accent
        off < 150 -> "偏离 ${off.toInt()} m" to Color(0xFFFFB300)
        else -> "已偏离 ${off.toInt()} m，请返回路线" to Danger
    }
    Text(text = text, color = color, fontSize = 15.sp)
}

/** 路线缩略图：灰色是全程，青色是已骑部分，圆点是当前位置。 */
@Composable
internal fun RouteMiniMap(
    points: List<RoutePoint>,
    fraction: Double,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas

        val sampled = downsampleRoute(points, 400)
        val minLat = sampled.minOf { it.lat }
        val maxLat = sampled.maxOf { it.lat }
        val minLon = sampled.minOf { it.lon }
        val maxLon = sampled.maxOf { it.lon }
        val midLat = (minLat + maxLat) / 2.0

        val spanX = ((maxLon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
        val scale = min(size.width / spanX, size.height / spanY).toFloat()
        val dx = (size.width - spanX.toFloat() * scale) / 2f
        val dy = (size.height - spanY.toFloat() * scale) / 2f

        fun project(p: RoutePoint): Offset = Offset(
            dx + ((p.lon - minLon) * 111_320.0 * cos(Math.toRadians(midLat))).toFloat() * scale,
            dy + ((maxLat - p.lat) * 110_540.0).toFloat() * scale,
        )

        val fullPath = Path()
        sampled.forEachIndexed { i, p ->
            val o = project(p)
            if (i == 0) fullPath.moveTo(o.x, o.y) else fullPath.lineTo(o.x, o.y)
        }
        drawPath(fullPath, Color(0x40FFFFFF), style = Stroke(width = 3f, cap = StrokeCap.Round))

        val upto = (fraction.coerceIn(0.0, 1.0) * (sampled.size - 1)).toInt()
            .coerceIn(1, sampled.size - 1)
        val riddenPath = Path()
        for (i in 0..upto) {
            val o = project(sampled[i])
            if (i == 0) riddenPath.moveTo(o.x, o.y) else riddenPath.lineTo(o.x, o.y)
        }
        drawPath(riddenPath, Accent, style = Stroke(width = 4f, cap = StrokeCap.Round))

        drawCircle(color = Accent, radius = 8f, center = project(sampled[upto]))
        drawCircle(color = Color(0xFF00121A), radius = 3f, center = project(sampled[upto]))
    }
}

private fun downsampleRoute(points: List<RoutePoint>, target: Int): List<RoutePoint> {
    if (points.size <= target) return points
    val step = points.size.toFloat() / target
    return (0 until target).map { i ->
        points[(i * step).toInt().coerceAtMost(points.lastIndex)]
    } + points.last()
}
