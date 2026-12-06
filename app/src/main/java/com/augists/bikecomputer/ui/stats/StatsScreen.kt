package com.augists.bikecomputer.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 骑行统计：本周 / 本月 / 全部，外加个人最佳。 */
@Composable
fun StatsScreen(imperial: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }

    val weekStart = remember { startOfWeekMillis() }
    val monthStart = remember { startOfMonthMillis() }

    val weekCount by dao.observeRideCountSince(weekStart).collectAsStateWithLifecycle(initialValue = 0)
    val weekDistance by dao.observeDistanceSince(weekStart).collectAsStateWithLifecycle(initialValue = 0.0)
    val weekMoving by dao.observeMovingMsSince(weekStart).collectAsStateWithLifecycle(initialValue = 0L)
    val weekAscent by dao.observeAscentSince(weekStart).collectAsStateWithLifecycle(initialValue = 0.0)

    val monthCount by dao.observeRideCountSince(monthStart).collectAsStateWithLifecycle(initialValue = 0)
    val monthDistance by dao.observeDistanceSince(monthStart).collectAsStateWithLifecycle(initialValue = 0.0)
    val monthMoving by dao.observeMovingMsSince(monthStart).collectAsStateWithLifecycle(initialValue = 0L)
    val monthAscent by dao.observeAscentSince(monthStart).collectAsStateWithLifecycle(initialValue = 0.0)

    val allCount by dao.observeRideCountSince(0L).collectAsStateWithLifecycle(initialValue = 0)
    val allDistance by dao.observeDistanceSince(0L).collectAsStateWithLifecycle(initialValue = 0.0)
    val allMoving by dao.observeMovingMsSince(0L).collectAsStateWithLifecycle(initialValue = 0L)
    val allAscent by dao.observeAscentSince(0L).collectAsStateWithLifecycle(initialValue = 0.0)

    val bestDistance by dao.observeBestDistance().collectAsStateWithLifecycle(initialValue = 0.0)
    val bestAscent by dao.observeBestAscent().collectAsStateWithLifecycle(initialValue = 0.0)
    val bestSpeed by dao.observeBestAvgSpeed().collectAsStateWithLifecycle(initialValue = 0.0)

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "统计", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            PeriodCard(
                title = "本周",
                count = weekCount,
                distanceM = weekDistance,
                movingMs = weekMoving,
                ascentM = weekAscent,
                imperial = imperial,
            )
            Spacer(Modifier.height(12.dp))
            PeriodCard(
                title = "本月",
                count = monthCount,
                distanceM = monthDistance,
                movingMs = monthMoving,
                ascentM = monthAscent,
                imperial = imperial,
            )
            Spacer(Modifier.height(12.dp))
            PeriodCard(
                title = "全部",
                count = allCount,
                distanceM = allDistance,
                movingMs = allMoving,
                ascentM = allAscent,
                imperial = imperial,
            )

            Spacer(Modifier.height(24.dp))
            Text(text = "个人最佳", style = LabelStyle, modifier = Modifier.padding(bottom = 8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDark)
                    .padding(16.dp),
            ) {
                val distanceUnit = Formatters.distanceUnit(imperial)
                val elevationUnit = Formatters.elevationUnit(imperial)
                val speedUnit = Formatters.speedUnit(imperial)
                val minimumDistance = if (imperial) Formatters.distance(5_000.0, true) else "5"
                BestRow("最长单次", "${Formatters.distance(bestDistance, imperial)} $distanceUnit")
                BestRow("最大爬升", "${Formatters.elevation(bestAscent, imperial)} $elevationUnit")
                BestRow(
                    "最快均速",
                    "${Formatters.speed(bestSpeed, imperial)} $speedUnit",
                    subtitle = "$minimumDistance $distanceUnit 以上",
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun PeriodCard(
    title: String,
    count: Int,
    distanceM: Double,
    movingMs: Long,
    ascentM: Double,
    imperial: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(text = "$count 次", color = TextSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            StatColumn(
                "距离",
                Formatters.distance(distanceM, imperial),
                Formatters.distanceUnit(imperial),
                Modifier.weight(1f),
            )
            StatColumn("时间", Formatters.duration(movingMs), "", Modifier.weight(1f))
            StatColumn(
                "爬升",
                Formatters.elevation(ascentM, imperial),
                Formatters.elevationUnit(imperial),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Row {
            Text(text = value, color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Light)
            if (unit.isNotEmpty()) {
                Text(
                    text = " $unit",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun BestRow(label: String, value: String, subtitle: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(text = label, color = TextPrimary, fontSize = 14.sp)
            if (subtitle != null) {
                Text(text = subtitle, color = TextSecondary, fontSize = 11.sp)
            }
        }
        Text(text = value, color = Accent, fontSize = 15.sp)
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
