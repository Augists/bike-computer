package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.format.SensorStats
import com.augists.bikecomputer.ui.record.MetricCell
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberSmall

/** 传感器统计卡片：本次骑行的平均/最高心率、平均/最高踏频。 */
@Composable
internal fun SensorStatsCard(points: List<TrackPointEntity>) {
    val summary = SensorStats.summarize(points)
    if (!summary.hasHeartRate && !summary.hasCadence) return

    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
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
                )
                MetricCell(
                    label = "最高心率",
                    value = "${summary.maxHeartRate}",
                    unit = "bpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.danger,
                )
            }
            if (summary.hasCadence) {
                MetricCell(
                    label = "平均踏频",
                    value = "${summary.avgCadence}",
                    unit = "rpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.info,
                )
                MetricCell(
                    label = "最高踏频",
                    value = "${summary.maxCadence}",
                    unit = "rpm",
                    valueStyle = HudNumberSmall.copy(fontSize = 24.sp),
                    valueColor = c.info,
                )
            }
        }
    }
}
