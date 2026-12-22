package com.augists.bikecomputer.ui.stats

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.format.WeekBucket
import com.augists.bikecomputer.core.format.WeeklyStats
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberSmall
import com.augists.bikecomputer.ui.theme.LabelStyle
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 骑行统计：本周 Hero 摘要卡 + 本月/全部对比卡 + 个人最佳。 */
@Composable
fun StatsScreen(imperial: Boolean, onBack: () -> Unit) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }

    val weekStart = remember { startOfWeekMillis() }
    val monthStart = remember { startOfMonthMillis() }
    val yearStart = remember { WeeklyStats.startOfYearMillis() }

    val allRides by remember(dao) { dao.observeRides() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val weeklyBuckets = remember(allRides) { WeeklyStats.build(allRides, weeks = 8) }

    val weekCount by remember(dao) { dao.observeRideCountSince(weekStart) }.collectAsStateWithLifecycle(initialValue = 0)
    val weekDistance by remember(dao) { dao.observeDistanceSince(weekStart) }.collectAsStateWithLifecycle(initialValue = 0.0)
    val weekMoving by remember(dao) { dao.observeMovingMsSince(weekStart) }.collectAsStateWithLifecycle(initialValue = 0L)
    val weekAscent by remember(dao) { dao.observeAscentSince(weekStart) }.collectAsStateWithLifecycle(initialValue = 0.0)

    val monthCount by remember(dao) { dao.observeRideCountSince(monthStart) }.collectAsStateWithLifecycle(initialValue = 0)
    val monthDistance by remember(dao) { dao.observeDistanceSince(monthStart) }.collectAsStateWithLifecycle(initialValue = 0.0)
    val monthMoving by remember(dao) { dao.observeMovingMsSince(monthStart) }.collectAsStateWithLifecycle(initialValue = 0L)
    val monthAscent by remember(dao) { dao.observeAscentSince(monthStart) }.collectAsStateWithLifecycle(initialValue = 0.0)

    val yearCount by remember(dao) { dao.observeRideCountSince(yearStart) }.collectAsStateWithLifecycle(initialValue = 0)
    val yearDistance by remember(dao) { dao.observeDistanceSince(yearStart) }.collectAsStateWithLifecycle(initialValue = 0.0)
    val yearMoving by remember(dao) { dao.observeMovingMsSince(yearStart) }.collectAsStateWithLifecycle(initialValue = 0L)
    val yearAscent by remember(dao) { dao.observeAscentSince(yearStart) }.collectAsStateWithLifecycle(initialValue = 0.0)

    val allCount by remember(dao) { dao.observeRideCountSince(0L) }.collectAsStateWithLifecycle(initialValue = 0)
    val allDistance by remember(dao) { dao.observeDistanceSince(0L) }.collectAsStateWithLifecycle(initialValue = 0.0)
    val allMoving by remember(dao) { dao.observeMovingMsSince(0L) }.collectAsStateWithLifecycle(initialValue = 0L)
    val allAscent by remember(dao) { dao.observeAscentSince(0L) }.collectAsStateWithLifecycle(initialValue = 0.0)

    val bestDistance by remember(dao) { dao.observeBestDistance() }.collectAsStateWithLifecycle(initialValue = 0.0)
    val bestAscent by remember(dao) { dao.observeBestAscent() }.collectAsStateWithLifecycle(initialValue = 0.0)
    val bestSpeed by remember(dao) { dao.observeBestAvgSpeed() }.collectAsStateWithLifecycle(initialValue = 0.0)

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(title = "骑行统计", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部本周 Hero 卡
            HeroWeekCard(
                count = weekCount,
                distanceM = weekDistance,
                movingMs = weekMoving,
                ascentM = weekAscent,
                imperial = imperial,
            )

            // 近 8 周里程趋势柱状图
            WeeklyTrendCard(buckets = weeklyBuckets, imperial = imperial)

            // 本月 & 今年 对比卡
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CompactPeriodCard(
                    title = "本月",
                    kicker = "THIS MONTH",
                    count = monthCount,
                    distanceM = monthDistance,
                    movingMs = monthMoving,
                    ascentM = monthAscent,
                    imperial = imperial,
                    modifier = Modifier.weight(1f),
                )
                CompactPeriodCard(
                    title = "今年",
                    kicker = "THIS YEAR",
                    count = yearCount,
                    distanceM = yearDistance,
                    movingMs = yearMoving,
                    ascentM = yearAscent,
                    imperial = imperial,
                    modifier = Modifier.weight(1f),
                )
            }

            // 全部累计横卡
            CompactPeriodCard(
                title = "全部累计",
                kicker = "ALL TIME",
                count = allCount,
                distanceM = allDistance,
                movingMs = allMoving,
                ascentM = allAscent,
                imperial = imperial,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(4.dp))
            Text(
                text = "PERSONAL BEST · 个人最佳",
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderStrong, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                val distanceUnit = Formatters.distanceUnit(imperial)
                val elevationUnit = Formatters.elevationUnit(imperial)
                val speedUnit = Formatters.speedUnit(imperial)
                val minimumDistance = if (imperial) Formatters.distance(5_000.0, true) else "5"
                BestRow("最长单次", "${Formatters.distance(bestDistance, imperial)} $distanceUnit")
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
                BestRow("最大爬升", "${Formatters.elevation(bestAscent, imperial)} $elevationUnit")
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
                BestRow(
                    "最快均速",
                    "${Formatters.speed(bestSpeed, imperial)} $speedUnit",
                    subtitle = "$minimumDistance $distanceUnit 以上",
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun HeroWeekCard(
    count: Int,
    distanceM: Double,
    movingMs: Long,
    ascentM: Double,
    imperial: Boolean,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderStrong, shape),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "THIS WEEK · 本周骑行",
                    color = c.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(c.primaryActionBg)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "$count 次",
                        color = c.primaryActionText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = Formatters.distance(distanceM, imperial),
                    color = c.textPrimary,
                    fontSize = 50.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.Bold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
                Text(
                    text = " ${Formatters.distanceUnit(imperial)}",
                    color = c.accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(bottom = 7.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(c.surfaceSubtle),
        ) {
            HeroSubCell("移动时间", Formatters.duration(movingMs), "", Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            HeroSubCell(
                "累计爬升",
                Formatters.elevation(ascentM, imperial),
                Formatters.elevationUnit(imperial),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HeroSubCell(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = BikeTheme.colors
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(text = label, color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = value, style = HudNumberSmall.copy(fontSize = 20.sp), color = c.textPrimary)
            if (unit.isNotEmpty()) {
                Text(
                    text = " $unit",
                    color = c.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactPeriodCard(
    title: String,
    kicker: String,
    count: Int,
    distanceM: Double,
    movingMs: Long,
    ascentM: Double,
    imperial: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(text = "$count 次", color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(text = kicker, color = c.textSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = Formatters.distance(distanceM, imperial),
                style = HudNumberSmall.copy(fontSize = 26.sp),
                color = c.textPrimary,
                maxLines = 1,
            )
            Text(
                text = " ${Formatters.distanceUnit(imperial)}",
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        Spacer(Modifier.height(8.dp))
        Text(
            text = "时间 ${Formatters.duration(movingMs)}",
            color = c.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "爬升 ${Formatters.elevation(ascentM, imperial)} ${Formatters.elevationUnit(imperial)}",
            color = c.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun WeeklyTrendCard(
    buckets: List<WeekBucket>,
    imperial: Boolean,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val maxDistM = buckets.maxOfOrNull { it.distanceM }?.coerceAtLeast(1000.0) ?: 1000.0
    val avgDistM = if (buckets.isEmpty()) 0.0 else buckets.sumOf { it.distanceM } / buckets.size
    val unit = Formatters.distanceUnit(imperial)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "8-WEEK TREND · 近 8 周里程",
                    color = c.accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "周均 ${Formatters.distance(avgDistM, imperial)} $unit",
                    color = c.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Text(
                text = "峰值 ${Formatters.distance(buckets.maxOfOrNull { it.distanceM } ?: 0.0, imperial)} $unit",
                color = c.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.height(14.dp))

        val accentColor = c.accent
        val barColor = c.textPrimary.copy(alpha = if (c.isNight) 0.55f else 0.78f)
        val emptyBarColor = c.borderSubtle.copy(alpha = 0.55f)
        val axisColor = c.borderStrong
        val avgLineColor = c.accent.copy(alpha = 0.55f)

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp),
        ) {
            val slotW = size.width / buckets.size.coerceAtLeast(1)
            val barW = (slotW * 0.52f).coerceAtLeast(8.dp.toPx())
            val chartBottom = size.height - 2.dp.toPx()
            val usableH = size.height - 10.dp.toPx()

            // 基线
            drawLine(axisColor, Offset(0f, chartBottom), Offset(size.width, chartBottom), 1.2.dp.toPx())

            // 周均虚线
            if (avgDistM > 0.0) {
                val avgY = chartBottom - (avgDistM / maxDistM).toFloat().coerceIn(0f, 1f) * usableH
                drawLine(
                    color = avgLineColor,
                    start = Offset(0f, avgY),
                    end = Offset(size.width, avgY),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                )
            }

            buckets.forEachIndexed { idx, bucket ->
                val cx = slotW * idx + slotW / 2f
                val left = cx - barW / 2f
                val ratio = (bucket.distanceM / maxDistM).toFloat().coerceIn(0f, 1f)
                val barH = if (bucket.distanceM > 0.0) {
                    (ratio * usableH).coerceAtLeast(5.dp.toPx())
                } else {
                    3.dp.toPx()
                }
                val color = when {
                    bucket.distanceM <= 0.0 -> emptyBarColor
                    bucket.isCurrentWeek -> accentColor
                    else -> barColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, chartBottom - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.label,
                    color = if (bucket.isCurrentWeek) c.accent else c.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (bucket.isCurrentWeek) FontWeight.ExtraBold else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BestRow(label: String, value: String, subtitle: String? = null) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(text = label, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(text = subtitle, color = c.textSecondary, fontSize = 11.sp)
            }
        }
        Text(
            text = value,
            color = c.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

private fun startOfWeekMillis(): Long =
    LocalDate.now()
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

private fun startOfMonthMillis(): Long =
    LocalDate.now()
        .withDayOfMonth(1)
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
