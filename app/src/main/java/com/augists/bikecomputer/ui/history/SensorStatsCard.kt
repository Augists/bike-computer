package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.format.HeartRateZones
import com.augists.bikecomputer.core.format.SensorStats
import com.augists.bikecomputer.ui.record.MetricCell
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberSmall
import com.augists.bikecomputer.ui.theme.LabelStyle

/** 传感器统计卡片：本次骑行的平均/最高心率、心率 5 区间分布条、平均/最高踏频。 */
@Composable
internal fun SensorStatsCard(
    points: List<TrackPointEntity>,
    maxHrBpm: Int = HeartRateZones.DEFAULT_MAX_HR,
) {
    val summary = remember(points) { SensorStats.summarize(points) }
    if (!summary.hasHeartRate && !summary.hasCadence) return
    val zones = remember(points, maxHrBpm) { HeartRateZones.analyze(points, maxHrBpm) }

    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val zoneColors = listOf(
        c.textSecondary.copy(alpha = 0.7f), // Z1
        c.info,                             // Z2
        c.success,                          // Z3
        c.warning,                          // Z4
        c.danger,                           // Z5
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(text = "传感器数据", color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (summary.hasHeartRate) {
                MetricCell(
                    label = "平均心率",
                    value = "${summary.avgHeartRate}",
                    unit = "bpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.danger,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "最高心率",
                    value = "${summary.maxHeartRate}",
                    unit = "bpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.danger,
                    modifier = Modifier.weight(1f),
                )
            }
            if (summary.hasCadence) {
                MetricCell(
                    label = "平均踏频",
                    value = "${summary.avgCadence}",
                    unit = "rpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.info,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "最高踏频",
                    value = "${summary.maxCadence}",
                    unit = "rpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.info,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (zones.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "心率区间分布", color = c.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "最大心率基准 $maxHrBpm bpm",
                    color = c.textSecondary,
                    fontSize = 11.sp,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.height(8.dp))
            // 5 段堆叠分布横条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(c.surfaceMuted),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                zones.forEachIndexed { idx, stat ->
                    if (stat.fraction > 0.005f) {
                        Box(
                            modifier = Modifier
                                .weight(stat.fraction)
                                .fillMaxHeight()
                                .background(zoneColors[idx]),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                zones.forEachIndexed { idx, stat ->
                    ZoneRow(
                        color = zoneColors[idx],
                        name = stat.name,
                        rangeLabel = "${stat.rangeLabel} bpm",
                        percent = (stat.fraction * 100f).toInt(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoneRow(
    color: Color,
    name: String,
    rangeLabel: String,
    percent: Int,
) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(7.dp))
        Text(
            text = name,
            color = c.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(66.dp),
        )
        Text(
            text = rangeLabel,
            color = c.textSecondary,
            fontSize = 11.sp,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$percent%",
            color = if (percent > 0) c.textPrimary else c.textDisabled,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}
