package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.route.RoutePoint
import com.augists.bikecomputer.core.route.RouteProgress
import com.augists.bikecomputer.core.route.TurnDirection
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberSmall
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlin.math.cos
import kotlin.math.min

/** 表盘第四页：路线跟随。没选路线时给出清晰引导。 */
@Composable
internal fun RoutePage(state: UiRideState, imperial: Boolean) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val progress = state.routeProgress

    if (progress == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(c.surface)
                .border(1.5.dp, c.borderStrong, shape),
            contentAlignment = Alignment.Center,
        ) {
            EmptyStateCard(
                title = "未选择路线",
                subtitle = "在「路线」导入 GPX 或在「导航」规划目的地，\n开始骑行后这里会显示剩余距离、爬升与偏航提醒",
                icon = { color -> BikeIcons.Route(color = color, size = 26.dp) },
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderStrong, shape),
    ) {
        // 顶部路线名 + 偏航状态徽章
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = state.routeName ?: "跟随路线",
                color = c.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            DeviationBadge(progress, imperial = imperial)
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))

        // 路线缩略图
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(c.surfaceSubtle)
                .padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            RouteMiniMap(
                points = state.routePoints,
                fraction = progress.fraction,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))

        // 底部三格路线进度数据
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                MetricCell(
                    label = "剩余距离",
                    value = Formatters.distance(progress.remainingM, imperial),
                    unit = Formatters.distanceUnit(imperial),
                    valueStyle = HudNumberSmall.copy(fontSize = 26.sp),
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            Box(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                MetricCell(
                    label = "剩余爬升",
                    value = Formatters.elevation(progress.remainingAscentM, imperial),
                    unit = Formatters.elevationUnit(imperial),
                    valueStyle = HudNumberSmall.copy(fontSize = 26.sp),
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            Box(
                modifier = Modifier.weight(0.85f).padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                MetricCell(
                    label = "完成度",
                    value = "${(progress.fraction * 100).toInt()}",
                    unit = "%",
                    valueStyle = HudNumberSmall.copy(fontSize = 26.sp),
                    valueColor = c.accent,
                )
            }
        }
    }
}

/** 常驻在表盘顶部的高反差转向横幅：强光下余光一扫即知左/右转。 */
@Composable
internal fun TurnStrip(
    progress: RouteProgress,
    routeName: String? = null,
    imperial: Boolean = false,
) {
    val maneuver = progress.nextManeuver ?: return
    val c = BikeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.bannerBg)
            .then(
                if (c.isNight) Modifier.border(1.dp, c.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            TurnArrow(
                direction = maneuver.direction,
                color = c.onAccent,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = Formatters.elevation(progress.distanceToNextM, imperial),
                    color = c.bannerText,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
                Text(
                    text = " ${Formatters.elevationUnit(imperial)}",
                    color = c.bannerText.copy(alpha = 0.75f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Text(
                text = buildString {
                    append(if (maneuver.direction == TurnDirection.RIGHT) "前方右转" else "前方左转")
                    if (!routeName.isNullOrBlank()) append(" · $routeName")
                },
                color = c.bannerSubText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "剩余",
                color = c.bannerText.copy(alpha = 0.65f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${Formatters.distance(progress.remainingM, imperial)} ${Formatters.distanceUnit(imperial)}",
                color = c.bannerText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

/** 用 Canvas 画转向箭头，避免依赖字体里的箭头字符。 */
@Composable
private fun TurnArrow(direction: TurnDirection, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.14f
        val path = Path()
        if (direction == TurnDirection.RIGHT) {
            path.moveTo(w * 0.30f, h * 0.86f)
            path.lineTo(w * 0.30f, h * 0.44f)
            path.lineTo(w * 0.74f, h * 0.44f)
            path.moveTo(w * 0.56f, h * 0.24f)
            path.lineTo(w * 0.78f, h * 0.44f)
            path.lineTo(w * 0.56f, h * 0.64f)
        } else {
            path.moveTo(w * 0.70f, h * 0.86f)
            path.lineTo(w * 0.70f, h * 0.44f)
            path.lineTo(w * 0.26f, h * 0.44f)
            path.moveTo(w * 0.44f, h * 0.24f)
            path.lineTo(w * 0.22f, h * 0.44f)
            path.lineTo(w * 0.44f, h * 0.64f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun DeviationBadge(progress: RouteProgress, imperial: Boolean = false) {
    val c = BikeTheme.colors
    val off = progress.offRouteM
    val offText = "${Formatters.elevation(off, imperial)} ${Formatters.elevationUnit(imperial)}"
    val (text, color) = when {
        progress.onRoute -> "在路线上" to c.success
        off < 150 -> "偏离 $offText" to c.warning
        else -> "偏离 $offText" to c.danger
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = if (c.isNight) 0.22f else 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text = text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** 路线缩略图：柔和灰线是全程，安全橙/琥珀色是已骑部分，圆点是当前位置。 */
@Composable
internal fun RouteMiniMap(
    points: List<RoutePoint>,
    fraction: Double,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas

        // 细网格参考背景
        val gridColor = c.borderSubtle.copy(alpha = 0.45f)
        drawLine(gridColor, Offset(0f, size.height * 0.33f), Offset(size.width, size.height * 0.33f), 1.dp.toPx())
        drawLine(gridColor, Offset(0f, size.height * 0.66f), Offset(size.width, size.height * 0.66f), 1.dp.toPx())
        drawLine(gridColor, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), 1.dp.toPx())
        drawLine(gridColor, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), 1.dp.toPx())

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
        drawPath(
            fullPath,
            c.textSecondary.copy(alpha = 0.38f),
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val upto = (fraction.coerceIn(0.0, 1.0) * (sampled.size - 1)).toInt()
            .coerceIn(1, sampled.size - 1)
        val riddenPath = Path()
        for (i in 0..upto) {
            val o = project(sampled[i])
            if (i == 0) riddenPath.moveTo(o.x, o.y) else riddenPath.lineTo(o.x, o.y)
        }
        drawPath(
            riddenPath,
            c.accent,
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val pos = project(sampled[upto])
        drawCircle(color = c.accent.copy(alpha = 0.22f), radius = 12.dp.toPx(), center = pos)
        drawCircle(color = c.accent, radius = 6.dp.toPx(), center = pos)
        drawCircle(color = c.surface, radius = 2.5.dp.toPx(), center = pos)
    }
}

private fun downsampleRoute(points: List<RoutePoint>, target: Int): List<RoutePoint> {
    if (points.size <= target) return points
    val step = points.size.toFloat() / target
    return (0 until target).map { i ->
        points[(i * step).toInt().coerceAtMost(points.lastIndex)]
    } + points.last()
}
