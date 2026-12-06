package com.augists.bikecomputer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Alpine Precision 瑞士户外精密仪器配色与设计 Token 系统。
 *
 * - 日间模式（默认）：日光纸白 + 纯白表盘 + 碳墨硬边框 + 国际安全橙，正午烈日与墨水屏均清晰锐利。
 * - 夜间模式：OLED 深黑底 + 暖白数字 + 护眼琥珀橙，夜骑不刺眼、保留暗视力。
 */
@Immutable
data class BikePalette(
    val isNight: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val surfaceSubtle: Color,
    val borderStrong: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val info: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val dangerSoft: Color,
    val bannerBg: Color,
    val bannerText: Color,
    val bannerSubText: Color,
    val primaryActionBg: Color,
    val primaryActionText: Color,
)

val AlpineDayPalette = BikePalette(
    isNight = false,
    bg = Color(0xFFF4F5F0),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFE6E9E0),
    surfaceSubtle = Color(0xFFF8F9F5),
    borderStrong = Color(0xFF111315),
    borderSubtle = Color(0xFFD2D6CC),
    textPrimary = Color(0xFF111315),
    textSecondary = Color(0xFF5A636C),
    textDisabled = Color(0xFF9EA6AE),
    accent = Color(0xFFFF4D00),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x18FF4D00),
    info = Color(0xFF0A58FF),
    success = Color(0xFF0F9D58),
    warning = Color(0xFFD97706),
    danger = Color(0xFFE02828),
    dangerSoft = Color(0xFFFFEFEA),
    bannerBg = Color(0xFF111315),
    bannerText = Color(0xFFFFFFFF),
    bannerSubText = Color(0xFFFFB38A),
    primaryActionBg = Color(0xFF111315),
    primaryActionText = Color(0xFFFFFFFF),
)

val AlpineNightPalette = BikePalette(
    isNight = true,
    bg = Color(0xFF090B0D),
    surface = Color(0xFF13171C),
    surfaceMuted = Color(0xFF1D232A),
    surfaceSubtle = Color(0xFF0E1216),
    borderStrong = Color(0xFF3E4852),
    borderSubtle = Color(0xFF232B33),
    textPrimary = Color(0xFFF3EFE8),
    textSecondary = Color(0xFF919CA7),
    textDisabled = Color(0xFF505A64),
    accent = Color(0xFFFF9500),
    onAccent = Color(0xFF160B00),
    accentSoft = Color(0x26FF9500),
    info = Color(0xFF56A8FF),
    success = Color(0xFF34D399),
    warning = Color(0xFFFFB703),
    danger = Color(0xFFFF5C63),
    dangerSoft = Color(0x24FF5C63),
    bannerBg = Color(0xFF1C160E),
    bannerText = Color(0xFFFFEED6),
    bannerSubText = Color(0xFFFFB74D),
    primaryActionBg = Color(0xFFFF9500),
    primaryActionText = Color(0xFF160B00),
)

private val LocalBikePalette = staticCompositionLocalOf { AlpineDayPalette }

/** 统一尺寸与圆角设计 Token */
object BikeDimens {
    val CardRadius = 14.dp
    val PanelRadius = 16.dp
    val ControlRadius = 10.dp
    val ButtonRadius = 12.dp
    val BorderStrong = 1.5.dp
    val BorderSubtle = 1.dp
}

object BikeTheme {
    val colors: BikePalette
        @Composable
        @ReadOnlyComposable
        get() = LocalBikePalette.current
}

private val BikeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
)

private val BikeTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
)

private fun BikePalette.toMaterialColorScheme() = if (isNight) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = warning,
        onSecondary = Color(0xFF1A1000),
        background = bg,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        error = danger,
        onError = Color(0xFF1A0000),
        outline = borderSubtle,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = info,
        onSecondary = Color.White,
        background = bg,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        error = danger,
        onError = Color.White,
        outline = borderSubtle,
    )
}

val NumFont = FontFamily.SansSerif

/** 主表盘超大速度数字（粗体等宽，强光下也一扫即读） */
val HudNumber = TextStyle(
    fontFamily = NumFont,
    fontWeight = FontWeight.Bold,
    fontSize = 100.sp,
    lineHeight = 98.sp,
    letterSpacing = (-3).sp,
    fontFeatureSettings = "tnum",
)

/** 表盘主要数据格数字（距离 / 时间 / 均速 / 爬升） */
val HudNumberMedium = TextStyle(
    fontFamily = NumFont,
    fontWeight = FontWeight.Bold,
    fontSize = 44.sp,
    lineHeight = 46.sp,
    letterSpacing = (-1.2).sp,
    fontFeatureSettings = "tnum",
)

/** 表盘次级 / 传感器数字 */
val HudNumberSmall = TextStyle(
    fontFamily = NumFont,
    fontWeight = FontWeight.Bold,
    fontSize = 22.sp,
    lineHeight = 24.sp,
    fontFeatureSettings = "tnum",
)

val LabelStyle = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.4.sp,
)

@Composable
fun BikeComputerTheme(
    nightMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (nightMode) AlpineNightPalette else AlpineDayPalette
    CompositionLocalProvider(LocalBikePalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toMaterialColorScheme(),
            typography = BikeTypography,
            shapes = BikeShapes,
            content = content,
        )
    }
}
