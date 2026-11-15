package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.HudNumberMedium
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceElevated
import com.augists.bikecomputer.ui.theme.TextDisabled
import com.augists.bikecomputer.ui.theme.TextSecondary

/** 单个数据格：小标签 + 大数字 + 单位。 */
@Composable
fun MetricCell(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    valueStyle: TextStyle = HudNumberMedium,
    valueColor: Color = Color.Unspecified,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = LabelStyle, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = valueStyle,
                color = valueColor,
                maxLines = 1,
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    style = LabelStyle,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
        }
    }
}

/** GPS 信号格：4 格，格数由参与定位的卫星数决定。 */
@Composable
fun GpsBars(status: GpsStatus, modifier: Modifier = Modifier) {
    val bars = status.bars
    val color = if (status.hasFix) Accent else TextDisabled
    Canvas(modifier = modifier.size(width = 26.dp, height = 16.dp)) {
        val slot = size.width / 4f
        val barWidth = slot * 0.62f
        for (i in 0 until 4) {
            val height = size.height * (0.3f + 0.7f * (i + 1) / 4f)
            val left = i * slot
            val active = i < bars
            drawRoundRect(
                color = if (active) color else TextDisabled.copy(alpha = 0.35f),
                topLeft = Offset(left, size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(1.5f, 1.5f),
            )
        }
    }
}

/** 骑行中的圆形控制按钮。 */
@Composable
fun RoundButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Int = 76,
    background: Color = SurfaceElevated,
    contentColor: Color = Color.White,
    borderColor: Color? = null,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (enabled) background else SurfaceElevated.copy(alpha = 0.5f))
            .then(
                if (borderColor != null) Modifier.border(1.5.dp, borderColor, CircleShape)
                else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) contentColor else TextDisabled,
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** 页面指示点。 */
@Composable
fun PageDots(count: Int, current: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            Box(
                modifier = Modifier
                    .size(if (i == current) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (i == current) Accent else TextSecondary.copy(alpha = 0.4f)),
            )
        }
    }
}

/** 危险动作（结束骑行）。 */
@Composable
fun DangerButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(SurfaceElevated)
            .border(1.5.dp, Danger.copy(alpha = 0.7f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Danger,
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * 骑行中的醒目提示条。
 *
 * 定位出问题时必须让人一眼看到——否则用户骑完一圈才发现轨迹是空的，
 * 这时候已经没法补救了。
 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Danger,
    onClick: (() -> Unit)? = null,
    actionLabel: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            maxLines = 2,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        if (actionLabel != null && onClick != null) {
            Text(
                text = actionLabel,
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
