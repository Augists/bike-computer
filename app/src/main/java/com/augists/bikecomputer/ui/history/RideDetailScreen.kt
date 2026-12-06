package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.R
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.data.trackSegmentRanges
import com.augists.bikecomputer.core.data.trackSegmentStarts
import com.augists.bikecomputer.core.export.GpxExport
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.map.TiandituStyle
import com.augists.bikecomputer.core.model.GpsHints
import com.augists.bikecomputer.ui.map.BaseMap
import com.augists.bikecomputer.ui.record.WarningBanner
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Amber
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng

@Composable
fun RideDetailScreen(rideId: String, imperial: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val scope = rememberCoroutineScope()

    val ride by dao.observeRide(rideId).collectAsStateWithLifecycle(initialValue = null)
    val loadedPoints by dao.observePoints(rideId).collectAsStateWithLifecycle(initialValue = null)
    val points = loadedPoints.orEmpty()
    val laps by dao.observeLaps(rideId).collectAsStateWithLifecycle(initialValue = emptyList())
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = ride?.name?.ifEmpty { "骑行详情" } ?: "骑行详情", onBack = onBack)

        val current = ride
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "记录不存在", color = TextSecondary)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = Formatters.rideSubtitle(current.startedAtMs),
                style = LabelStyle,
            )
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = Formatters.distance(current.distanceM, imperial),
                    color = TextPrimary,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Light,
                )
                Text(
                    text = Formatters.distanceUnit(imperial),
                    style = LabelStyle,
                    modifier = Modifier.padding(start = 6.dp, bottom = 12.dp),
                )
            }
            Spacer(Modifier.height(20.dp))

            StatsGrid(
                movingMs = current.movingMs,
                elapsedMs = current.elapsedMs,
                avgSpeedMps = current.avgMovingSpeedMps,
                maxSpeedMps = current.maxSpeedMps,
                ascentM = current.ascentM,
                caloriesKcal = current.caloriesKcal,
                imperial = imperial,
            )

            SensorStatsCard(points)

            Spacer(Modifier.height(20.dp))
            // 没有轨迹点时必须解释清楚，否则用户只看到一堆 0，以为是 app 坏了
            loadedPoints?.let { GpsHints.finishedWarning(current.distanceM, it.size) }?.let { warning ->
                WarningBanner(
                    text = warning,
                    color = Amber,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
            }

            if (points.size > 1) {
                RideTrackReview(rideId, points, imperial)
                Spacer(Modifier.height(20.dp))
            }

            if (laps.isNotEmpty()) {
                LapList(laps, imperial)
                Spacer(Modifier.height(20.dp))
            }

            if (loadedPoints != null) {
                ExportButton(
                    onExport = {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                GpxExport.buildFile(context, current, points)
                            }
                            GpxExport.share(context, file)
                        }
                    },
                )
            }
            // 没有轨迹点时导出的 GPX 只有统计信息，导入 Strava 后是空的，
            // 先说清楚，免得用户以为是导出失败
            if (loadedPoints != null && points.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "这条记录没有轨迹点，导出的 GPX 不包含路线",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(12.dp))
            DeleteButton(onClick = { showDeleteConfirm = true })
            Spacer(Modifier.height(32.dp))
        }
    }

    if (showDeleteConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这条记录？") },
            text = { Text("轨迹点、分段和统计数据都会一起删除，无法恢复。") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.deletePoints(rideId)
                                dao.deleteLaps(rideId)
                                dao.deleteRide(rideId)
                            }
                            onBack()
                        }
                    },
                ) { Text("删除", color = Danger) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun StatsGrid(
    movingMs: Long,
    elapsedMs: Long,
    avgSpeedMps: Double,
    maxSpeedMps: Double,
    ascentM: Double,
    caloriesKcal: Double,
    imperial: Boolean,
) {
    val speedUnit = Formatters.speedUnit(imperial)
    val elevationUnit = Formatters.elevationUnit(imperial)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatBox("移动时间", Formatters.duration(movingMs), Modifier.weight(1f))
        StatBox("总时间", Formatters.duration(elapsedMs), Modifier.weight(1f))
        StatBox("均速", "${Formatters.speed(avgSpeedMps, imperial)} $speedUnit", Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatBox("最大速度", "${Formatters.speed(maxSpeedMps, imperial)} $speedUnit", Modifier.weight(1f))
        StatBox("爬升", "${Formatters.elevation(ascentM, imperial)} $elevationUnit", Modifier.weight(1f))
        StatBox("消耗", "${Formatters.calories(caloriesKcal)} kcal", Modifier.weight(1f))
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceDark)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(text = label, style = LabelStyle, fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        Text(text = value, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RideTrackReview(rideId: String, points: List<TrackPointEntity>, imperial: Boolean) {
    val timeline = remember(points) { RideTimeline(points) }
    var progress by rememberSaveable(rideId) { mutableStateOf(0f) }
    val selectedIndex = timeline.nearestPoint(progress)
    val selectedPoint = points[selectedIndex]
    val selectedTime = Formatters.duration(timeline.elapsedMs(selectedIndex))
    val selectedSpeed = "${Formatters.speed(selectedPoint.speedMps, imperial)} ${Formatters.speedUnit(imperial)}"
    val segmentStarts = remember(points) { points.trackSegmentStarts() }

    if (TiandituStyle.hasKey(BuildConfig.TIANDITU_TK)) {
        BaseMap(
            modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(14.dp)),
            center = null,
            zoom = 16.0,
            track = remember(points) { points.map { it.lat to it.lon } },
            trackSegmentStarts = segmentStarts,
            interactive = false,
            fitTrack = true,
            position = LatLng(selectedPoint.lat, selectedPoint.lon),
        )
    } else {
        TrackPreviewCard(points = points, selectedPoint = selectedPoint)
    }
    Spacer(Modifier.height(12.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "速度曲线", style = LabelStyle)
            Text(text = "$selectedTime · $selectedSpeed", color = TextPrimary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        val selection = rememberUpdatedState(selectedIndex)
        Box(Modifier.fillMaxWidth().height(120.dp).drawWithCache {
            val maxSpeed = points.maxOf { it.speedMps }.coerceAtLeast(1.0)
            fun plot(index: Int) = Offset(
                x = timeline.progressAt(index) * size.width,
                y = size.height * (1f - 0.92f * (points[index].speedMps / maxSpeed).toFloat()),
            )
            val path = Path()
            for (range in trackSegmentRanges(points.size, segmentStarts)) {
                val steps = (range.last - range.first).coerceAtMost(399)
                val first = plot(range.first)
                path.moveTo(first.x, first.y)
                for (sample in 1..steps) {
                    val index = range.first + (sample.toLong() * (range.last - range.first) / steps).toInt()
                    val plotted = plot(index)
                    path.lineTo(plotted.x, plotted.y)
                }
            }
            onDrawBehind {
                drawLine(TextSecondary.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height))
                drawPath(path, Accent, style = Stroke(width = 2.dp.toPx()))
                val cursor = plot(selection.value)
                drawLine(TextSecondary, Offset(cursor.x, 0f), Offset(cursor.x, size.height))
                drawCircle(TextPrimary, radius = 4.dp.toPx(), center = cursor)
            }
        })
        Slider(
            value = progress,
            onValueChange = { progress = it },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "轨迹回看进度"
                stateDescription = "$selectedTime，$selectedSpeed"
            },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0:00", style = LabelStyle.copy(fontSize = 10.sp))
            Text(
                Formatters.duration(timeline.durationMs),
                style = LabelStyle.copy(fontSize = 10.sp),
            )
        }
    }
}

@Composable
private fun LapList(laps: List<LapEntity>, imperial: Boolean) {
    val distanceUnit = Formatters.distanceUnit(imperial)
    val speedUnit = Formatters.speedUnit(imperial)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = "分段", style = LabelStyle)
        Spacer(Modifier.height(8.dp))
        laps.forEach { lap ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "第 ${lap.lapIndex} 圈",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${Formatters.distance(lap.distanceM, imperial)} $distanceUnit",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = Formatters.duration(lap.durationMs),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${Formatters.speed(lap.avgSpeedMps, imperial)} $speedUnit",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun ExportButton(onExport: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Accent.copy(alpha = 0.12f))
            .clickable(onClick = onExport)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.export_gpx),
            color = Accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DeleteButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Danger.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "删除这条记录",
            color = Danger,
            fontSize = 15.sp,
        )
    }
}
