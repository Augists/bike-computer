package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.format.SensorStats
import com.augists.bikecomputer.ui.record.MetricCell
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextSecondary

/**
 * 传感器统计卡片：本次骑行的平均/最高心率、平均/最高踏频。
 *
 * 没连传感器就整块不显示，不占地方。
 */
@Composable
internal fun SensorStatsCard(points: List<TrackPointEntity>) {
    val summary = SensorStats.summarize(points)
    if (!summary.hasHeartRate && !summary.hasCadence) return

    Spacer(Modifier.height(12.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(text = "传感器数据", color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (summary.hasHeartRate) {
                MetricCell(
                    label = "平均心率",
                    value = "${summary.avgHeartRate}",
                    unit = "bpm",
                    valueColor = Danger,
                )
                MetricCell(
                    label = "最高心率",
                    value = "${summary.maxHeartRate}",
                    unit = "bpm",
                    valueColor = Danger,
                )
            }
            if (summary.hasCadence) {
                MetricCell(
                    label = "平均踏频",
                    value = "${summary.avgCadence}",
                    unit = "rpm",
                )
                MetricCell(
                    label = "最高踏频",
                    value = "${summary.maxCadence}",
                    unit = "rpm",
                )
            }
        }
    }
}
