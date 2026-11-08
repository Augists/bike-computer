package com.augists.bikecomputer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// 配色只有一套：深色 + 高对比。骑在太阳下能看清，夜里不刺眼。
val Bg = Color(0xFF070A0D)
val SurfaceDark = Color(0xFF12181E)
val SurfaceElevated = Color(0xFF1A222A)
val Accent = Color(0xFF00E5FF)
val AccentDim = Color(0xFF00697A)
val Amber = Color(0xFFFFB300)
val TextPrimary = Color(0xFFF2F6F8)
val TextSecondary = Color(0xFF8FA3B0)
val TextDisabled = Color(0xFF4A5A66)
val Danger = Color(0xFFFF5252)

private val BikeColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00121A),
    secondary = Amber,
    onSecondary = Color(0xFF1A1200),
    background = Bg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = Danger,
    onError = Color(0xFF1A0000),
    outline = Color(0xFF2A3640),
)

val Mono = FontFamily.Monospace

/** 表盘大数字 */
val HudNumber = TextStyle(
    fontFamily = Mono,
    fontWeight = FontWeight.Light,
    fontSize = 88.sp,
    letterSpacing = (-2).sp,
    color = TextPrimary,
)

/** 表盘中等数字 */
val HudNumberMedium = TextStyle(
    fontFamily = Mono,
    fontWeight = FontWeight.Light,
    fontSize = 40.sp,
    letterSpacing = (-1).sp,
    color = TextPrimary,
)

/** 表盘小数字 */
val HudNumberSmall = TextStyle(
    fontFamily = Mono,
    fontWeight = FontWeight.Normal,
    fontSize = 24.sp,
    color = TextPrimary,
)

val LabelStyle = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 1.sp,
    color = TextSecondary,
)

@Composable
fun BikeComputerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = BikeColors, content = content)
}
