package com.augists.bikecomputer.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.theme.BikeTheme

/**
 * 地图右侧悬浮操作组：放大（+）、缩小（−）、全景（矢量框选 + 标签）、归位（准星 + 标签）。
 * 图标化设计兼顾车把余光辨识与墨水屏清晰度。
 */
@Composable
fun MapControlStack(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    modifier: Modifier = Modifier,
    showFitRoute: Boolean = false,
    onFitRoute: () -> Unit = {},
    showRecenter: Boolean = false,
    isFollowing: Boolean = true,
    onRecenter: () -> Unit = {},
) {
    val c = BikeTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        MapZoomButton(label = "+", contentDesc = "放大地图", onClick = onZoomIn)
        MapZoomButton(label = "−", contentDesc = "缩小地图", onClick = onZoomOut)
        if (showFitRoute) {
            MapIconButton(
                label = "全景",
                onClick = onFitRoute,
                icon = { color -> BikeIcons.FitBounds(color = color, size = 16.dp) },
            )
        }
        if (showRecenter) {
            MapIconButton(
                label = if (isFollowing) "跟随" else "归位",
                background = if (isFollowing) c.surface.copy(alpha = 0.96f) else c.accent,
                contentColor = if (isFollowing) c.textPrimary else c.onAccent,
                borderColor = if (isFollowing) c.borderStrong else c.accent,
                onClick = onRecenter,
                icon = { color -> BikeIcons.Crosshair(color = color, size = 16.dp) },
            )
        }
    }
}

@Composable
private fun MapZoomButton(
    label: String,
    contentDesc: String,
    onClick: () -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(42.dp)
            .clip(shape)
            .background(c.surface.copy(alpha = 0.96f))
            .border(1.5.dp, c.borderStrong, shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = c.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun MapIconButton(
    label: String,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
    background: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val bg = if (background == Color.Unspecified) c.surface.copy(alpha = 0.96f) else background
    val fg = if (contentColor == Color.Unspecified) c.textPrimary else contentColor
    val border = if (borderColor == Color.Unspecified) c.borderStrong else borderColor

    Column(
        modifier = Modifier
            .width(46.dp)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(fg)
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}
