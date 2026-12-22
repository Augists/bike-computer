package com.augists.bikecomputer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 轻量自绘矢量图标集，零额外依赖、高 DPI 下边缘锐利。
 */
object BikeIcons {

    @Composable
    fun Back(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.64f, h * 0.20f)
                lineTo(w * 0.34f, h * 0.50f)
                lineTo(w * 0.64f, h * 0.80f)
            }
            drawPath(path, color, style = Stroke(w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ChevronRight(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.36f, h * 0.22f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.36f, h * 0.78f)
            }
            drawPath(path, color, style = Stroke(w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Play(color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.30f, h * 0.18f)
                lineTo(w * 0.84f, h * 0.50f)
                lineTo(w * 0.30f, h * 0.82f)
                close()
            }
            drawPath(path, color)
        }
    }

    @Composable
    fun Pause(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val barW = w * 0.22f
            val r = CornerRadius(w * 0.06f, w * 0.06f)
            drawRoundRect(color, Offset(w * 0.22f, h * 0.18f), Size(barW, h * 0.64f), r)
            drawRoundRect(color, Offset(w * 0.56f, h * 0.18f), Size(barW, h * 0.64f), r)
        }
    }

    @Composable
    fun Stop(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.20f, h * 0.20f),
                size = Size(w * 0.60f, h * 0.60f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            )
        }
    }

    @Composable
    fun Flag(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(color, Offset(w * 0.25f, h * 0.18f), Offset(w * 0.25f, h * 0.86f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.25f, h * 0.22f)
                lineTo(w * 0.78f, h * 0.22f)
                lineTo(w * 0.66f, h * 0.41f)
                lineTo(w * 0.78f, h * 0.60f)
                lineTo(w * 0.25f, h * 0.60f)
            }
            drawPath(flag, color, style = stroke)
        }
    }

    @Composable
    fun Sun(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension * 0.22f
            val stroke = this.size.minDimension * 0.10f
            drawCircle(color, radius = r, center = c, style = Stroke(stroke))
            val inner = this.size.minDimension * 0.34f
            val outer = this.size.minDimension * 0.44f
            for (i in 0 until 8) {
                val a = i * (PI / 4.0)
                drawLine(
                    color = color,
                    start = Offset(c.x + (inner * cos(a)).toFloat(), c.y + (inner * sin(a)).toFloat()),
                    end = Offset(c.x + (outer * cos(a)).toFloat(), c.y + (outer * sin(a)).toFloat()),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }

    @Composable
    fun Moon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.62f, h * 0.18f)
                cubicTo(w * 0.36f, h * 0.22f, w * 0.22f, h * 0.48f, w * 0.32f, h * 0.70f)
                cubicTo(w * 0.42f, h * 0.88f, w * 0.68f, h * 0.88f, w * 0.82f, h * 0.72f)
                cubicTo(w * 0.64f, h * 0.74f, w * 0.48f, h * 0.62f, w * 0.48f, h * 0.44f)
                cubicTo(w * 0.48f, h * 0.33f, w * 0.54f, h * 0.24f, w * 0.62f, h * 0.18f)
                close()
            }
            drawPath(path, color, style = Stroke(w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Navigate(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.84f, h * 0.16f)
                lineTo(w * 0.16f, h * 0.48f)
                lineTo(w * 0.48f, h * 0.56f)
                lineTo(w * 0.56f, h * 0.86f)
                close()
            }
            drawPath(path, color, style = Stroke(w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Route(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path().apply {
                moveTo(w * 0.18f, h * 0.76f)
                lineTo(w * 0.38f, h * 0.34f)
                lineTo(w * 0.58f, h * 0.60f)
                lineTo(w * 0.82f, h * 0.24f)
            }
            drawPath(path, color, style = stroke)
            drawCircle(color, radius = w * 0.08f, center = Offset(w * 0.18f, h * 0.76f))
            drawCircle(color, radius = w * 0.08f, center = Offset(w * 0.82f, h * 0.24f))
        }
    }

    @Composable
    fun History(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            drawCircle(color, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(sw))
            val hand = Path().apply {
                moveTo(w * 0.50f, h * 0.30f)
                lineTo(w * 0.50f, h * 0.52f)
                lineTo(w * 0.66f, h * 0.60f)
            }
            drawPath(hand, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Settings(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            // 三条带圆点滑块的工业调参图标，小尺寸下比齿轮更清晰
            val ys = listOf(h * 0.26f, h * 0.50f, h * 0.74f)
            val xs = listOf(w * 0.36f, w * 0.66f, w * 0.44f)
            ys.forEachIndexed { idx, y ->
                drawLine(color, Offset(w * 0.16f, y), Offset(w * 0.84f, y), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(color, radius = w * 0.10f, center = Offset(xs[idx], y))
            }
        }
    }

    @Composable
    fun Stats(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val barW = w * 0.18f
            val r = CornerRadius(w * 0.05f, w * 0.05f)
            drawRoundRect(color, Offset(w * 0.16f, h * 0.52f), Size(barW, h * 0.32f), r)
            drawRoundRect(color, Offset(w * 0.42f, h * 0.24f), Size(barW, h * 0.60f), r)
            drawRoundRect(color, Offset(w * 0.68f, h * 0.38f), Size(barW, h * 0.46f), r)
        }
    }

    @Composable
    fun Lock(color: Color, modifier: Modifier = Modifier, size: Dp = 15.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.11f
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.20f, h * 0.46f),
                size = Size(w * 0.60f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = Stroke(sw),
            )
            val shackle = Path().apply {
                moveTo(w * 0.32f, h * 0.46f)
                lineTo(w * 0.32f, h * 0.32f)
                cubicTo(w * 0.32f, h * 0.16f, w * 0.68f, h * 0.16f, w * 0.68f, h * 0.32f)
                lineTo(w * 0.68f, h * 0.46f)
            }
            drawPath(shackle, color, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }

    @Composable
    fun Trash(color: Color, modifier: Modifier = Modifier, size: Dp = 17.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            drawLine(color, Offset(w * 0.18f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.38f, h * 0.18f), Offset(w * 0.62f, h * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
            val body = Path().apply {
                moveTo(w * 0.26f, h * 0.28f)
                lineTo(w * 0.32f, h * 0.84f)
                lineTo(w * 0.68f, h * 0.84f)
                lineTo(w * 0.74f, h * 0.28f)
            }
            drawPath(body, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Export(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.11f
            val arrow = Path().apply {
                moveTo(w * 0.50f, h * 0.18f)
                lineTo(w * 0.50f, h * 0.64f)
                moveTo(w * 0.32f, h * 0.46f)
                lineTo(w * 0.50f, h * 0.64f)
                lineTo(w * 0.68f, h * 0.46f)
            }
            drawPath(arrow, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val tray = Path().apply {
                moveTo(w * 0.20f, h * 0.66f)
                lineTo(w * 0.20f, h * 0.82f)
                lineTo(w * 0.80f, h * 0.82f)
                lineTo(w * 0.80f, h * 0.66f)
            }
            drawPath(tray, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Heart(color: Color, modifier: Modifier = Modifier, size: Dp = 15.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.50f, h * 0.82f)
                cubicTo(w * 0.14f, h * 0.56f, w * 0.10f, h * 0.22f, w * 0.34f, h * 0.20f)
                cubicTo(w * 0.44f, h * 0.20f, w * 0.48f, h * 0.28f, w * 0.50f, h * 0.33f)
                cubicTo(w * 0.52f, h * 0.28f, w * 0.56f, h * 0.20f, w * 0.66f, h * 0.20f)
                cubicTo(w * 0.90f, h * 0.22f, w * 0.86f, h * 0.56f, w * 0.50f, h * 0.82f)
                close()
            }
            drawPath(path, color)
        }
    }

    /** 地图定位准星图标（归位 / 跟随） */
    @Composable
    fun Crosshair(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            val c = Offset(w * 0.5f, h * 0.5f)
            drawCircle(color, radius = w * 0.28f, center = c, style = Stroke(sw))
            drawCircle(color, radius = w * 0.08f, center = c)
            drawLine(color, Offset(w * 0.5f, h * 0.08f), Offset(w * 0.5f, h * 0.24f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.5f, h * 0.76f), Offset(w * 0.5f, h * 0.92f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.24f, h * 0.5f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.76f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), sw, StrokeCap.Round)
        }
    }

    /** 地图全景框选图标（一键看全路线） */
    @Composable
    fun FitBounds(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.11f
            val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val corners = Path().apply {
                moveTo(w * 0.18f, h * 0.36f); lineTo(w * 0.18f, h * 0.18f); lineTo(w * 0.36f, h * 0.18f)
                moveTo(w * 0.64f, h * 0.18f); lineTo(w * 0.82f, h * 0.18f); lineTo(w * 0.82f, h * 0.36f)
                moveTo(w * 0.18f, h * 0.64f); lineTo(w * 0.18f, h * 0.82f); lineTo(w * 0.36f, h * 0.82f)
                moveTo(w * 0.64f, h * 0.82f); lineTo(w * 0.82f, h * 0.82f); lineTo(w * 0.82f, h * 0.64f)
            }
            drawPath(corners, color, style = st)
            val route = Path().apply {
                moveTo(w * 0.34f, h * 0.64f)
                lineTo(w * 0.48f, h * 0.42f)
                lineTo(w * 0.66f, h * 0.54f)
            }
            drawPath(route, color, style = st)
        }
    }

    /** 搜索放大镜图标 */
    @Composable
    fun Search(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.11f
            drawCircle(color, radius = w * 0.28f, center = Offset(w * 0.44f, h * 0.44f), style = Stroke(sw))
            drawLine(color, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
        }
    }

    /** 清空 / 关闭叉号图标 */
    @Composable
    fun Close(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.12f
            drawLine(color, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), sw, StrokeCap.Round)
        }
    }

    /** 编辑 / 重命名铅笔图标 */
    @Composable
    fun Edit(color: Color, modifier: Modifier = Modifier, size: Dp = 17.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val body = Path().apply {
                moveTo(w * 0.22f, h * 0.78f)
                lineTo(w * 0.28f, h * 0.56f)
                lineTo(w * 0.68f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.32f)
                lineTo(w * 0.44f, h * 0.72f)
                close()
            }
            drawPath(body, color, style = st)
            drawLine(color, Offset(w * 0.20f, h * 0.84f), Offset(w * 0.82f, h * 0.84f), sw, StrokeCap.Round)
        }
    }

    /** 分享海报 / 图片卡片图标 */
    @Composable
    fun ShareImage(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.16f, h * 0.18f),
                size = Size(w * 0.68f, h * 0.64f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = st,
            )
            drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.35f, h * 0.38f))
            val hills = Path().apply {
                moveTo(w * 0.22f, h * 0.72f)
                lineTo(w * 0.44f, h * 0.50f)
                lineTo(w * 0.58f, h * 0.64f)
                lineTo(w * 0.70f, h * 0.52f)
                lineTo(w * 0.80f, h * 0.72f)
            }
            drawPath(hills, color, style = st)
        }
    }

    /** 收藏五角星图标（支持实心 / 描边） */
    @Composable
    fun Star(color: Color, filled: Boolean, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.52f
            val outer = w * 0.38f
            val inner = w * 0.16f
            val path = Path()
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) outer else inner
                val angle = Math.toRadians(-90.0 + i * 36.0)
                val x = cx + (r * kotlin.math.cos(angle)).toFloat()
                val y = cy + (r * kotlin.math.sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            if (filled) {
                drawPath(path, color)
            } else {
                drawPath(path, color, style = Stroke(w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    /** 双向反转图标（路线返程） */
    @Composable
    fun Reverse(color: Color, modifier: Modifier = Modifier, size: Dp = 17.dp) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.10f
            val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.34f); lineTo(w * 0.78f, h * 0.34f)
                moveTo(w * 0.62f, h * 0.18f); lineTo(w * 0.78f, h * 0.34f); lineTo(w * 0.62f, h * 0.50f)
                moveTo(w * 0.78f, h * 0.66f); lineTo(w * 0.22f, h * 0.66f)
                moveTo(w * 0.38f, h * 0.50f); lineTo(w * 0.22f, h * 0.66f); lineTo(w * 0.38f, h * 0.82f)
            }
            drawPath(p, color, style = st)
        }
    }
}
