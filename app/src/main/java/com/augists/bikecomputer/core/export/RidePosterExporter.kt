package com.augists.bikecomputer.core.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.data.trackSegmentRanges
import com.augists.bikecomputer.core.data.trackSegmentStarts
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.format.SensorStats
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min

/**
 * 瑞士精密仪器风格「骑行分享海报」生成器（1080 × 1440 PNG，纯本地 Canvas 渲染，零依赖）。
 */
object RidePosterExporter {

    private const val WIDTH = 1080
    private const val HEIGHT = 1440

    fun buildPoster(
        context: Context,
        ride: RideEntity,
        points: List<TrackPointEntity>,
        imperial: Boolean,
        nightMode: Boolean = false,
    ): File {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bg = if (nightMode) Color.parseColor("#090B0D") else Color.parseColor("#F4F5F0")
        val cardBg = if (nightMode) Color.parseColor("#13171C") else Color.parseColor("#FFFFFF")
        val subtleBg = if (nightMode) Color.parseColor("#0E1216") else Color.parseColor("#F8F9F5")
        val borderStrong = if (nightMode) Color.parseColor("#3E4852") else Color.parseColor("#111315")
        val borderSubtle = if (nightMode) Color.parseColor("#232B33") else Color.parseColor("#D2D6CC")
        val ink = if (nightMode) Color.parseColor("#F3EFE8") else Color.parseColor("#111315")
        val muted = if (nightMode) Color.parseColor("#919CA7") else Color.parseColor("#5A636C")
        val accent = if (nightMode) Color.parseColor("#FF9500") else Color.parseColor("#FF4D00")
        val startDot = if (nightMode) Color.parseColor("#34D399") else Color.parseColor("#0F9D58")

        canvas.drawColor(bg)

        val pad = 64f
        val contentW = WIDTH - pad * 2

        val kickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // 1. 顶部瑞士标题栏
        var y = 86f
        canvas.drawText("BIKE COMPUTER · 骑行记录", pad, y, kickerPaint)
        y += 62f
        val title = ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) }
        canvas.drawText(title.take(18), pad, y, titlePaint)
        y += 40f
        canvas.drawText(Formatters.rideSubtitle(ride.startedAtMs), pad, y, subPaint)
        y += 24f

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderStrong
            strokeWidth = 4f
        }
        canvas.drawLine(pad, y, WIDTH - pad, y, rulePaint)
        y += 32f

        // 2. Hero 总里程卡
        val heroRect = RectF(pad, y, WIDTH - pad, y + 176f)
        drawRoundedCard(canvas, heroRect, 28f, cardBg, borderStrong, 4f)

        canvas.drawText("TOTAL DISTANCE", pad + 40f, y + 50f, kickerPaint.apply { textSize = 22f })
        val distNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 100f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val distStr = Formatters.distance(ride.distanceM, imperial)
        val distUnit = Formatters.distanceUnit(imperial)
        canvas.drawText(distStr, pad + 40f, y + 144f, distNumPaint)
        val distW = distNumPaint.measureText(distStr)
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(distUnit, pad + 52f + distW, y + 140f, unitPaint)

        // 右侧移动时间
        val rightLabel = Paint(subPaint).apply {
            textAlign = Paint.Align.RIGHT
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rightVal = Paint(distNumPaint).apply {
            textAlign = Paint.Align.RIGHT
            textSize = 52f
        }
        canvas.drawText("移动时间", WIDTH - pad - 40f, y + 78f, rightLabel)
        canvas.drawText(Formatters.duration(ride.movingMs), WIDTH - pad - 40f, y + 140f, rightVal)
        y += 206f

        // 3. 轨迹形状卡片
        val trackRect = RectF(pad, y, WIDTH - pad, y + 380f)
        drawRoundedCard(canvas, trackRect, 28f, subtleBg, borderStrong, 4f)
        drawTrackIntoRect(canvas, trackRect, points, borderSubtle, accent, startDot, ink, cardBg)
        y += 410f

        // 4. 3×2 核心指标网格
        val sensorSummary = SensorStats.summarize(points)
        val speedUnit = Formatters.speedUnit(imperial)
        val elevUnit = Formatters.elevationUnit(imperial)
        val cells = listOf(
            Triple("移动均速", Formatters.speed(ride.avgMovingSpeedMps, imperial), speedUnit),
            Triple("最大速度", Formatters.speed(ride.maxSpeedMps, imperial), speedUnit),
            Triple("累计爬升", Formatters.elevation(ride.ascentM, imperial), elevUnit),
            Triple("总用时", Formatters.duration(ride.elapsedMs), ""),
            if (sensorSummary.hasHeartRate) {
                Triple("平均心率", "${sensorSummary.avgHeartRate}", "bpm")
            } else {
                Triple("累计下降", Formatters.elevation(ride.descentM, imperial), elevUnit)
            },
            Triple("消耗热量", Formatters.calories(ride.caloriesKcal), "kcal"),
        )
        val gap = 18f
        val cellW = (contentW - gap * 2) / 3f
        val cellH = 120f
        val cellLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val cellUnitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        cells.forEachIndexed { idx, (lbl, v, u) ->
            val col = idx % 3
            val row = idx / 3
            val left = pad + col * (cellW + gap)
            val top = y + row * (cellH + gap)
            val r = RectF(left, top, left + cellW, top + cellH)
            drawRoundedCard(canvas, r, 22f, cardBg, borderSubtle, 2.5f)
            canvas.drawText(lbl, left + 26f, top + 42f, cellLblPaint)
            canvas.drawText(v, left + 26f, top + 96f, cellValPaint)
            if (u.isNotEmpty()) {
                val vw = cellValPaint.measureText(v)
                canvas.drawText(u, left + 34f + vw, top + 94f, cellUnitPaint)
            }
        }
        y += cellH * 2 + gap + 26f

        // 5. 底部迷你速度曲线
        val chartRect = RectF(pad, y, WIDTH - pad, y + 190f)
        drawRoundedCard(canvas, chartRect, 24f, cardBg, borderSubtle, 2.5f)
        canvas.drawText("速度曲线 · SPEED PROFILE", pad + 30f, y + 42f, cellLblPaint)
        drawSpeedCurveIntoRect(
            canvas = canvas,
            rect = RectF(pad + 30f, y + 58f, WIDTH - pad - 30f, y + 164f),
            points = points,
            accent = accent,
            axisColor = borderStrong,
        )

        // 6. 底部品牌落款
        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 24f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        canvas.drawText("CYCLE INSTRUMENT · 纯本地离线骑行码表", WIDTH / 2f, HEIGHT - 44f, footPaint)

        try {
            val rawName = ride.name.ifEmpty { "ride_${ride.startedAtMs}" }
            val file = GpxExport.newExportFile(context, rawName, "_poster.png")
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 96, out)) { "无法写入骑行海报" }
            }
            return file
        } finally {
            bitmap.recycle()
        }
    }

    fun share(context: Context, file: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "分享骑行海报").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun drawRoundedCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        fill: Int,
        stroke: Int,
        strokeWidth: Float,
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fill
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun drawTrackIntoRect(
        canvas: Canvas,
        rect: RectF,
        points: List<TrackPointEntity>,
        gridColor: Int,
        trackColor: Int,
        startColor: Int,
        endColor: Int,
        ringColor: Int,
    ) {
        // 细参考网格
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridColor
            strokeWidth = 2f
            alpha = 150
        }
        for (i in 1..2) {
            val gx = rect.left + rect.width() * i / 3f
            val gy = rect.top + rect.height() * i / 3f
            canvas.drawLine(gx, rect.top + 8f, gx, rect.bottom - 8f, gridPaint)
            canvas.drawLine(rect.left + 8f, gy, rect.right - 8f, gy, gridPaint)
        }

        if (points.size < 2) return
        val innerPad = 48f
        val drawW = rect.width() - innerPad * 2
        val drawH = rect.height() - innerPad * 2

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLon = points.minOf { it.lon }
        val maxLon = points.maxOf { it.lon }
        val midLat = (minLat + maxLat) / 2.0

        val metersPerDeg = 111_320.0 * cos(Math.toRadians(midLat))
        val spanX = ((maxLon - minLon) * metersPerDeg).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
        val scale = min(drawW / spanX, drawH / spanY).toFloat()
        val ox = rect.left + innerPad + (drawW - spanX.toFloat() * scale) / 2f
        val oy = rect.top + innerPad + (drawH - spanY.toFloat() * scale) / 2f

        fun px(p: TrackPointEntity) = ox + ((p.lon - minLon) * metersPerDeg).toFloat() * scale
        fun py(p: TrackPointEntity) = oy + ((maxLat - p.lat) * 110_540.0).toFloat() * scale

        val path = Path()
        for (range in trackSegmentRanges(points.size, points.trackSegmentStarts())) {
            val sub = points.subList(range.first, range.last + 1)
            val step = (sub.size / 400).coerceAtLeast(1)
            sub.forEachIndexed { idx, p ->
                if (idx % step == 0 || idx == sub.lastIndex) {
                    if (idx == 0) path.moveTo(px(p), py(p)) else path.lineTo(px(p), py(p))
                }
            }
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = trackColor
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, linePaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ringColor }
        val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = startColor }
        val endPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = endColor }

        val first = points.first()
        val last = points.last()
        canvas.drawCircle(px(first), py(first), 16f, ringPaint)
        canvas.drawCircle(px(first), py(first), 11f, startPaint)
        canvas.drawCircle(px(last), py(last), 16f, ringPaint)
        canvas.drawCircle(px(last), py(last), 11f, endPaint)
    }

    private fun drawSpeedCurveIntoRect(
        canvas: Canvas,
        rect: RectF,
        points: List<TrackPointEntity>,
        accent: Int,
        axisColor: Int,
    ) {
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = axisColor
            strokeWidth = 2.5f
        }
        canvas.drawLine(rect.left, rect.bottom, rect.right, rect.bottom, axisPaint)
        if (points.size < 2) return

        val maxSpeed = points.maxOf { it.speedMps }.coerceAtLeast(1.0)
        val samples = min(points.size, 220)
        val strokePath = Path()
        val areaPath = Path()
        for (i in 0 until samples) {
            val idx = (i.toLong() * (points.size - 1) / (samples - 1)).toInt()
            val x = rect.left + rect.width() * i / (samples - 1).toFloat()
            val y = rect.bottom - rect.height() * 0.90f * (points[idx].speedMps / maxSpeed).toFloat()
            if (i == 0) {
                strokePath.moveTo(x, y)
                areaPath.moveTo(x, rect.bottom)
                areaPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                areaPath.lineTo(x, y)
            }
        }
        areaPath.lineTo(rect.right, rect.bottom)
        areaPath.close()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                rect.top,
                0f,
                rect.bottom,
                Color.argb(80, Color.red(accent), Color.green(accent), Color.blue(accent)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(areaPath, fillPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(strokePath, linePaint)
    }
}
