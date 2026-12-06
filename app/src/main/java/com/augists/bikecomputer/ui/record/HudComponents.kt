package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberMedium
import com.augists.bikecomputer.ui.theme.LabelStyle

/**
 * 单行自适应字号文本：正常保持大号冲击力，遇到长途小时数（1:49:06）、百公里里程
 * 或系统大字体导致横向溢出时温和缩档，绝不硬裁切。
 */
@Composable
fun AutoFitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minScale: Float = 0.62f,
) {
    var scale by remember(text, style.fontSize) { mutableFloatStateOf(1f) }
    val effectiveSize = style.fontSize * scale
    val effectiveLine = if (style.lineHeight.isSp) style.lineHeight * scale else style.lineHeight

    Text(
        text = text,
        style = style.copy(fontSize = effectiveSize, lineHeight = effectiveLine),
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = modifier,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && scale > minScale) {
                scale = (scale * 0.90f).coerceAtLeast(minScale)
            }
        },
    )
}

/**
 * 单个精密数据格：清晰中文标签 + 大号自适应等宽数字 + 基线对齐单位。
 * 数字和单位保持独立 Text，既像素级对齐也便于无障碍与自动化读取。
 */
@Composable
fun MetricCell(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    valueStyle: TextStyle = HudNumberMedium,
    valueColor: Color = Color.Unspecified,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
) {
    val c = BikeTheme.colors
    val resolvedColor = if (valueColor == Color.Unspecified) c.textPrimary else valueColor
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
    ) {
        Text(
            text = label,
            style = LabelStyle,
            color = c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            AutoFitText(
                text = value,
                style = valueStyle,
                color = resolvedColor,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline(),
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    style = LabelStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    color = c.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .alignByBaseline()
                        .padding(start = 4.dp),
                )
            }
        }
    }
}

/** 统一的瑞士风空状态卡片：线框图标徽章 + 主副提示文案。 */
@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    val c = BikeTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.surface)
                .border(1.5.dp, c.borderSubtle, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            icon(c.accent)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            color = c.textPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            color = c.textSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
    }
}

/** GPS 信号格：4 格，强光下也清晰可辨。 */
@Composable
fun GpsBars(
    status: GpsStatus,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.Unspecified,
) {
    val c = BikeTheme.colors
    val bars = status.bars
    val fill = when {
        activeColor != Color.Unspecified -> activeColor
        status.hasFix -> c.success
        else -> c.textDisabled
    }
    val inactive = c.textDisabled.copy(alpha = 0.32f)
    Canvas(modifier = modifier.size(width = 22.dp, height = 14.dp)) {
        val slot = size.width / 4f
        val barWidth = slot * 0.64f
        for (i in 0 until 4) {
            val height = size.height * (0.28f + 0.72f * (i + 1) / 4f)
            val left = i * slot
            val active = i < bars
            drawRoundRect(
                color = if (active) fill else inactive,
                topLeft = Offset(left, size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
            )
        }
    }
}

/** 速度区段刻度条：5 格直观反映当前速度区间（0 ~ 45+ km/h）。 */
@Composable
fun SpeedZoneBars(
    speedMps: Double,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    val kmh = (speedMps * 3.6).coerceAtLeast(0.0)
    val lit = when {
        kmh < 2.0 -> 0
        kmh < 12.0 -> 1
        kmh < 22.0 -> 2
        kmh < 30.0 -> 3
        kmh < 38.0 -> 4
        else -> 5
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 1..5) {
            val color = when {
                i > lit -> c.borderSubtle
                i >= 4 -> c.accent
                else -> c.textPrimary
            }
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}

/** 骑行中的硬件手感矩形大按键（高 56dp，戴手套零误触）。 */
@Composable
fun HardwareActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    icon: (@Composable (Color) -> Unit)? = null,
    enabled: Boolean = true,
) {
    val c = BikeTheme.colors
    val bg = if (background == Color.Unspecified) c.surface else background
    val fg = if (contentColor == Color.Unspecified) c.textPrimary else contentColor
    val border = if (borderColor == Color.Unspecified) c.borderStrong else borderColor
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .height(56.dp)
            .clip(shape)
            .background(if (enabled) bg else c.surfaceMuted)
            .border(1.5.dp, if (enabled) border else c.borderSubtle, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            icon(if (enabled) fg else c.textDisabled)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = if (enabled) fg else c.textDisabled,
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** 骑行页清晰分段页签，支持左右滑动也支持直接点按切换。 */
@Composable
fun SegmentedPageTabs(
    labels: List<String>,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceMuted)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) c.surface else Color.Transparent)
                    .then(
                        if (selected) Modifier.border(1.dp, c.borderSubtle, RoundedCornerShape(9.dp))
                        else Modifier
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) c.textPrimary else c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 骑行中的醒目提示条。 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    actionLabel: String? = null,
) {
    val c = BikeTheme.colors
    val tint = if (color == Color.Unspecified) c.danger else color
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tint.copy(alpha = if (c.isNight) 0.18f else 0.10f))
            .border(1.5.dp, tint, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Text(
            text = text,
            color = if (c.isNight) tint else c.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        if (actionLabel != null && onClick != null) {
            Text(
                text = actionLabel,
                color = tint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
