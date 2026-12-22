package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import com.augists.bikecomputer.core.data.trackSegmentRanges
import com.augists.bikecomputer.core.data.trackSegmentStarts
import com.augists.bikecomputer.core.export.GpxExport
import com.augists.bikecomputer.core.export.RidePosterExporter
import com.augists.bikecomputer.core.export.TcxExport
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.map.TiandituStyle
import com.augists.bikecomputer.core.model.GpsHints
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.core.route.Route
import com.augists.bikecomputer.core.route.RouteImportResult
import com.augists.bikecomputer.core.route.RouteImporter
import com.augists.bikecomputer.core.route.RoutePoint
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.map.BaseMap
import com.augists.bikecomputer.ui.map.MapControlStack
import com.augists.bikecomputer.ui.map.rememberMapCameraController
import com.augists.bikecomputer.ui.record.WarningBanner
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng

@Composable
fun RideDetailScreen(rideId: String, imperial: Boolean, onBack: () -> Unit) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val settingsRepo = remember { SettingsRepository(context) }
    val settings by settingsRepo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()

    // 用 Pair(loaded, ride) 区分初始查询加载中与确实不存在，消除进入页面时的文字闪屏
    val rideStateFlow = remember(rideId) { dao.observeRide(rideId).map { true to it } }
    val rideState by rideStateFlow.collectAsStateWithLifecycle(initialValue = false to null)
    val rideLoaded = rideState.first
    val ride = rideState.second
    val loadedPoints by dao.observePoints(rideId).collectAsStateWithLifecycle(initialValue = null)
    val points = loadedPoints.orEmpty()
    val laps by dao.observeLaps(rideId).collectAsStateWithLifecycle(initialValue = emptyList())
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var sharingPoster by remember { mutableStateOf(false) }
    var exportingFile by remember { mutableStateOf(false) }
    var savingRoute by remember { mutableStateOf(false) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var actionFeedbackIsError by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(
            title = ride?.name?.ifEmpty { "骑行详情" } ?: "骑行详情",
            subtitle = ride?.let { Formatters.rideSubtitle(it.startedAtMs) },
            onBack = onBack,
            action = if (ride != null) {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surface)
                                .border(1.5.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                                .semantics { contentDescription = "重命名骑行" }
                                .clickable(role = Role.Button) {
                                    renameInput = ride?.name.orEmpty()
                                    showRenameDialog = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BikeIcons.Edit(color = c.textPrimary, size = 17.dp)
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surface)
                                .border(1.5.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                                .semantics { contentDescription = "删除骑行" }
                                .clickable(role = Role.Button) { showDeleteConfirm = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            BikeIcons.Trash(color = c.danger, size = 17.dp)
                        }
                    }
                }
            } else null,
        )

        val current = ride
        if (!rideLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            return@Column
        }
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "记录不存在", color = c.textSecondary)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部总里程瑞士仪表横卡
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderStrong, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "TOTAL DISTANCE",
                        color = c.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = Formatters.distance(current.distanceM, imperial),
                            color = c.textPrimary,
                            fontSize = 46.sp,
                            lineHeight = 48.sp,
                            fontWeight = FontWeight.Bold,
                            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            text = " ${Formatters.distanceUnit(imperial)}",
                            color = c.textSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 7.dp),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "移动时间", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = Formatters.duration(current.movingMs),
                        color = c.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }

            // 无轨迹提醒
            loadedPoints?.let { GpsHints.finishedWarning(current.distanceM, it.size) }?.let { warning ->
                WarningBanner(
                    text = warning,
                    color = c.warning,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 轨迹预览与速度曲线
            if (points.size > 1) {
                RideTrackReview(
                    rideId = rideId,
                    points = points,
                    imperial = imperial,
                    satellite = settings.satelliteMap,
                    onToggleSatellite = {
                        scope.launch { settingsRepo.setSatelliteMap(!settings.satelliteMap) }
                    },
                )
            }

            // 3×2 精密指标格
            StatsGrid(
                movingMs = current.movingMs,
                elapsedMs = current.elapsedMs,
                avgSpeedMps = current.avgMovingSpeedMps,
                maxSpeedMps = current.maxSpeedMps,
                ascentM = current.ascentM,
                caloriesKcal = current.caloriesKcal,
                imperial = imperial,
            )

            SensorStatsCard(points, maxHrBpm = settings.maxHeartRateBpm)

            if (laps.isNotEmpty()) {
                LapList(laps, imperial)
            }

            if (loadedPoints != null) {
                actionFeedback?.let { feedback ->
                    WarningBanner(
                        text = feedback,
                        color = if (actionFeedbackIsError) c.danger else c.success,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PosterShareButton(
                        busy = sharingPoster,
                        modifier = Modifier.weight(1f),
                        onShare = {
                            if (sharingPoster || exportingFile || savingRoute) return@PosterShareButton
                            sharingPoster = true
                            actionFeedback = null
                            scope.launch {
                                val res = runCatching {
                                    withContext(Dispatchers.IO) {
                                        RidePosterExporter.buildPoster(
                                            context = context,
                                            ride = current,
                                            points = points,
                                            imperial = imperial,
                                            nightMode = c.isNight,
                                        )
                                    }
                                }.mapCatching { file ->
                                    RidePosterExporter.share(context, file).getOrThrow()
                                }
                                sharingPoster = false
                                res.onFailure {
                                    actionFeedbackIsError = true
                                    actionFeedback = "生成或分享海报失败：${it.message ?: "请重试"}"
                                }
                            }
                        },
                    )
                    ExportButton(
                        busy = exportingFile,
                        modifier = Modifier.weight(1f),
                        onExport = {
                            if (sharingPoster || exportingFile || savingRoute) return@ExportButton
                            actionFeedback = null
                            showExportDialog = true
                        },
                    )
                }
                if (points.size >= 2) {
                    SaveAsRouteButton(
                        busy = savingRoute,
                        onSave = {
                            if (sharingPoster || exportingFile || savingRoute) return@SaveAsRouteButton
                            savingRoute = true
                            actionFeedback = null
                            scope.launch {
                                val routeName = current.name.ifEmpty { Formatters.rideTitle(current.startedAtMs) }
                                val route = Route(
                                    id = java.util.UUID.randomUUID().toString(),
                                    name = routeName,
                                    points = points.map { RoutePoint(it.lat, it.lon, it.altitudeM) },
                                )
                                val saved = withContext(Dispatchers.IO) {
                                    val result = RouteImporter.saveRoute(dao, route)
                                    if (result is RouteImportResult.Success) {
                                        dao.clearActiveRoute()
                                        dao.setActiveRoute(result.id)
                                    }
                                    result
                                }
                                savingRoute = false
                                when (saved) {
                                    is RouteImportResult.Success -> {
                                        actionFeedbackIsError = false
                                        actionFeedback = "已存为当前跟随路线「$routeName」，回首页即可沿此路线复骑"
                                    }
                                    is RouteImportResult.Failure -> {
                                        actionFeedbackIsError = true
                                        actionFeedback = "转存路线失败：${saved.reason}"
                                    }
                                }
                            }
                        },
                    )
                }
            }
            if (loadedPoints != null && points.isEmpty()) {
                Text(
                    text = "这条记录没有轨迹点，导出的 GPX / TCX 不包含路线轨迹",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showRenameDialog && ride != null) {
        val current = ride!!
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("重命名骑行", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    placeholder = { Text(Formatters.rideTitle(current.startedAtMs), color = c.textSecondary) },
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = c.accent,
                        unfocusedBorderColor = c.borderStrong,
                        focusedTextColor = c.textPrimary,
                        unfocusedTextColor = c.textPrimary,
                        cursorColor = c.accent,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRenameDialog = false
                        val trimmed = renameInput.trim()
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.updateRide(current.copy(name = trimmed))
                            }
                        }
                    },
                ) { Text("保存", color = c.accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("取消", color = c.textSecondary)
                }
            },
        )
    }

    if (showExportDialog && ride != null) {
        val current = ride
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("选择导出格式", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "两种格式均可直接导入 Strava / Garmin Connect / 行者等平台：",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    ExportFormatOption(
                        title = "GPX 1.1 轨迹",
                        subtitle = "通用轨迹格式，含海拔、速度、心率与踏频扩展",
                        onClick = {
                            showExportDialog = false
                            exportingFile = true
                            actionFeedback = null
                            scope.launch {
                                val res = runCatching {
                                    withContext(Dispatchers.IO) {
                                        GpxExport.buildFile(context, current, points)
                                    }
                                }.mapCatching { file ->
                                    GpxExport.share(context, file).getOrThrow()
                                }
                                exportingFile = false
                                res.onFailure {
                                    actionFeedbackIsError = true
                                    actionFeedback = "导出 GPX 失败：${it.message ?: "请重试"}"
                                }
                            }
                        },
                    )
                    ExportFormatOption(
                        title = "TCX 活动（含分段 Lap）",
                        subtitle = "保留全部手动/自动计圈分段、热量、心率与踏频",
                        onClick = {
                            showExportDialog = false
                            exportingFile = true
                            actionFeedback = null
                            scope.launch {
                                val res = runCatching {
                                    withContext(Dispatchers.IO) {
                                        TcxExport.buildFile(context, current, points, laps)
                                    }
                                }.mapCatching { file ->
                                    TcxExport.share(context, file).getOrThrow()
                                }
                                exportingFile = false
                                res.onFailure {
                                    actionFeedbackIsError = true
                                    actionFeedback = "导出 TCX 失败：${it.message ?: "请重试"}"
                                }
                            }
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("取消", color = c.textSecondary)
                }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("删除这条记录？", fontWeight = FontWeight.Bold) },
            text = { Text("轨迹点、分段和统计数据都会一起删除，无法恢复。") },
            confirmButton = {
                TextButton(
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
                ) { Text("删除", color = c.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", color = c.textSecondary)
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("移动均速", Formatters.speed(avgSpeedMps, imperial), speedUnit, Modifier.weight(1f))
            StatBox("最大速度", Formatters.speed(maxSpeedMps, imperial), speedUnit, Modifier.weight(1f))
            StatBox("累计爬升", Formatters.elevation(ascentM, imperial), elevationUnit, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("移动时间", Formatters.duration(movingMs), "", Modifier.weight(1f))
            StatBox("总用时", Formatters.duration(elapsedMs), "", Modifier.weight(1f))
            StatBox("消耗热量", Formatters.calories(caloriesKcal), "kcal", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Text(text = label, color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = c.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = " $unit",
                    color = c.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun RideTrackReview(
    rideId: String,
    points: List<TrackPointEntity>,
    imperial: Boolean,
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
) {
    val c = BikeTheme.colors
    val timeline = remember(points) { RideTimeline(points) }
    var progress by rememberSaveable(rideId) { mutableFloatStateOf(0f) }
    val hasHeartRate = remember(points) { points.any { it.hrBpm > 0 } }
    // 0 = 速度, 1 = 海拔, 2 = 心率
    var chartMode by rememberSaveable(rideId) { mutableIntStateOf(0) }
    val activeMode = if (chartMode == 2 && !hasHeartRate) 0 else chartMode
    val selectedIndex = timeline.nearestPoint(progress)
    val selectedPoint = points[selectedIndex]
    val selectedTime = Formatters.duration(timeline.elapsedMs(selectedIndex))
    val selectedSpeed = "${Formatters.speed(selectedPoint.speedMps, imperial)} ${Formatters.speedUnit(imperial)}"
    val selectedAlt = "${Formatters.elevation(selectedPoint.altitudeM, imperial)} ${Formatters.elevationUnit(imperial)}"
    val selectedHr = if (selectedPoint.hrBpm > 0) "${selectedPoint.hrBpm} bpm" else "— bpm"
    val selectedMetricText = when (activeMode) {
        1 -> selectedAlt
        2 -> selectedHr
        else -> selectedSpeed
    }
    val segmentStarts = remember(points) { points.trackSegmentStarts() }

    if (TiandituStyle.hasKey(BuildConfig.TIANDITU_TK)) {
        val mapShape = RoundedCornerShape(14.dp)
        val trackCoords = remember(points) { points.map { it.lat to it.lon } }
        val camera = rememberMapCameraController()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(mapShape)
                .border(1.5.dp, c.borderStrong, mapShape),
        ) {
            BaseMap(
                modifier = Modifier.fillMaxSize(),
                center = null,
                zoom = 16.0,
                track = trackCoords,
                trackSegmentStarts = segmentStarts,
                interactive = true,
                followCenter = false,
                fitTrack = true,
                position = LatLng(selectedPoint.lat, selectedPoint.lon),
                satellite = satellite,
                controller = camera,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (satellite) c.accent else c.surface.copy(alpha = 0.94f))
                    .border(
                        1.5.dp,
                        if (satellite) c.accent else c.borderStrong,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable(onClick = onToggleSatellite)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (satellite) "卫星影像" else "标准地图",
                    color = if (satellite) c.onAccent else c.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            MapControlStack(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                onZoomIn = { camera.zoomBy(1.2) },
                onZoomOut = { camera.zoomBy(-1.2) },
                showFitRoute = trackCoords.size >= 2,
                onFitRoute = { camera.fitBounds(trackCoords) },
            )
        }
    } else {
        TrackPreviewCard(points = points, selectedPoint = selectedPoint)
    }

    val chartShape = RoundedCornerShape(14.dp)
    val peakLabel: String
    val midLabel: String
    when (activeMode) {
        1 -> {
            val minA = points.minOf { it.altitudeM }
            val maxA = points.maxOf { it.altitudeM }.coerceAtLeast(minA + 1.0)
            peakLabel = "${Formatters.elevation(maxA, imperial)} ${Formatters.elevationUnit(imperial)}"
            midLabel = "${Formatters.elevation((minA + maxA) / 2.0, imperial)} ${Formatters.elevationUnit(imperial)}"
        }
        2 -> {
            val validHr = points.mapNotNull { it.hrBpm.takeIf { b -> b > 0 } }
            val minH = (validHr.minOrNull() ?: 60).toDouble()
            val maxH = (validHr.maxOrNull() ?: 180).toDouble().coerceAtLeast(minH + 10.0)
            peakLabel = "${maxH.toInt()} bpm"
            midLabel = "${((minH + maxH) / 2.0).toInt()} bpm"
        }
        else -> {
            val maxS = points.maxOf { it.speedMps }.coerceAtLeast(1.0)
            peakLabel = "${Formatters.speed(maxS, imperial)} ${Formatters.speedUnit(imperial)}"
            midLabel = "${Formatters.speed(maxS * 0.5, imperial)} ${Formatters.speedUnit(imperial)}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(chartShape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, chartShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        val lineColor = when (activeMode) {
            1 -> c.info
            2 -> c.danger
            else -> c.accent
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 速度 / 海拔 / 心率 切换胶囊
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.surfaceMuted)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ChartTabChip(label = "速度", selected = activeMode == 0) { chartMode = 0 }
                ChartTabChip(label = "海拔", selected = activeMode == 1) { chartMode = 1 }
                if (hasHeartRate) {
                    ChartTabChip(label = "心率", selected = activeMode == 2) { chartMode = 2 }
                }
            }
            Text(
                text = "$selectedTime · $selectedMetricText",
                color = lineColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.height(10.dp))
        val selection = rememberUpdatedState(selectedIndex)
        val gridColor = c.borderSubtle
        val axisColor = c.borderStrong
        val dotColor = c.textPrimary

        Box(Modifier.fillMaxWidth().height(114.dp)) {
            Box(Modifier.fillMaxSize().drawWithCache {
                val validHr = if (activeMode == 2) points.mapNotNull { it.hrBpm.takeIf { b -> b > 0 } } else emptyList()
                val minVal = when (activeMode) {
                    1 -> points.minOf { it.altitudeM }
                    2 -> (validHr.minOrNull() ?: 60).toDouble()
                    else -> 0.0
                }
                val maxVal = when (activeMode) {
                    1 -> points.maxOf { it.altitudeM }.coerceAtLeast(minVal + 1.0)
                    2 -> (validHr.maxOrNull() ?: 180).toDouble().coerceAtLeast(minVal + 10.0)
                    else -> points.maxOf { it.speedMps }.coerceAtLeast(1.0)
                }
                val span = (maxVal - minVal).coerceAtLeast(1.0)
                fun valueAt(i: Int) = when (activeMode) {
                    1 -> points[i].altitudeM
                    2 -> if (points[i].hrBpm > 0) points[i].hrBpm.toDouble() else minVal
                    else -> points[i].speedMps
                }
                fun plot(index: Int) = Offset(
                    x = timeline.progressAt(index) * size.width,
                    y = size.height * (1f - 0.88f * ((valueAt(index) - minVal) / span).toFloat().coerceIn(0f, 1f)),
                )
                val strokePath = Path()
                val fillPaths = mutableListOf<Path>()
                for (range in trackSegmentRanges(points.size, segmentStarts)) {
                    val steps = (range.last - range.first).coerceAtMost(399)
                    val first = plot(range.first)
                    strokePath.moveTo(first.x, first.y)
                    val area = Path().apply {
                        moveTo(first.x, size.height)
                        lineTo(first.x, first.y)
                    }
                    var lastX = first.x
                    for (sample in 1..steps) {
                        val index = range.first + (sample.toLong() * (range.last - range.first) / steps).toInt()
                        val plotted = plot(index)
                        strokePath.lineTo(plotted.x, plotted.y)
                        area.lineTo(plotted.x, plotted.y)
                        lastX = plotted.x
                    }
                    area.lineTo(lastX, size.height)
                    area.close()
                    fillPaths += area
                }
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                    startY = 0f,
                    endY = size.height,
                )
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                onDrawBehind {
                    drawLine(gridColor, Offset(0f, size.height * 0.12f), Offset(size.width, size.height * 0.12f), 1.dp.toPx())
                    drawLine(gridColor, Offset(0f, size.height * 0.56f), Offset(size.width, size.height * 0.56f), 1.dp.toPx())
                    drawLine(axisColor, Offset(0f, size.height), Offset(size.width, size.height), 1.2.dp.toPx())
                    fillPaths.forEach { drawPath(it, fillBrush) }
                    drawPath(
                        strokePath,
                        lineColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    val cursor = plot(selection.value)
                    drawLine(dotColor.copy(alpha = 0.7f), Offset(cursor.x, 0f), Offset(cursor.x, size.height), 1.2.dp.toPx(), pathEffect = dash)
                    drawCircle(dotColor, radius = 4.5.dp.toPx(), center = cursor)
                }
            })
            // 左上 / 左中纵轴参考刻度标签
            Text(
                text = peakLabel,
                color = c.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(4.dp))
                    .background(c.surface.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
            Text(
                text = midLabel,
                color = c.textSecondary.copy(alpha = 0.85f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clip(RoundedCornerShape(4.dp))
                    .background(c.surface.copy(alpha = 0.80f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Slider(
            value = progress,
            onValueChange = { progress = it },
            colors = SliderDefaults.colors(
                thumbColor = lineColor,
                activeTrackColor = lineColor,
                inactiveTrackColor = c.borderSubtle,
            ),
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "轨迹回看进度"
                stateDescription = "$selectedTime，$selectedMetricText"
            },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0:00", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(
                Formatters.duration(timeline.durationMs),
                color = c.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ChartTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = BikeTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) c.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) c.textPrimary else c.textSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun LapList(laps: List<LapEntity>, imperial: Boolean) {
    val c = BikeTheme.colors
    val distanceUnit = Formatters.distanceUnit(imperial)
    val speedUnit = Formatters.speedUnit(imperial)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("分段", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(0.9f))
            Text("距离", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("用时", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(0.9f))
            Text("均速", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        laps.forEachIndexed { idx, lap ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "第 ${lap.lapIndex} 圈",
                    color = c.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(0.9f),
                )
                Text(
                    text = "${Formatters.distance(lap.distanceM, imperial)} $distanceUnit",
                    color = c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = Formatters.duration(lap.durationMs),
                    color = c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(0.9f),
                )
                Text(
                    text = "${Formatters.speed(lap.avgSpeedMps, imperial)} $speedUnit",
                    color = c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            if (idx < laps.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle.copy(alpha = 0.5f)))
            }
        }
    }
}

@Composable
private fun ExportFormatOption(title: String, subtitle: String, onClick: () -> Unit) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surfaceSubtle)
            .border(1.dp, c.borderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(text = title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(2.dp))
        Text(text = subtitle, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun PosterShareButton(busy: Boolean, onShare: () -> Unit, modifier: Modifier = Modifier) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(if (busy) c.surfaceMuted else c.accent)
            .clickable(enabled = !busy, onClick = onShare),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
        } else {
            BikeIcons.ShareImage(color = c.onAccent, size = 18.dp)
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (busy) "生成中…" else stringResource(R.string.share_poster),
            color = if (busy) c.textSecondary else c.onAccent,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun ExportButton(busy: Boolean, onExport: () -> Unit, modifier: Modifier = Modifier) {
    val c = BikeTheme.colors
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (busy) c.surfaceMuted else c.primaryActionBg)
            .clickable(enabled = !busy, onClick = onExport),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
        } else {
            BikeIcons.Export(color = c.primaryActionText, size = 18.dp)
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (busy) "导出中…" else stringResource(R.string.export_track),
            color = if (busy) c.textSecondary else c.primaryActionText,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun SaveAsRouteButton(busy: Boolean, onSave: () -> Unit) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderStrong, shape)
            .clickable(enabled = !busy, onClick = onSave),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = c.accent)
        } else {
            BikeIcons.Route(color = c.accent, size = 17.dp)
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (busy) "正在转存路线…" else "存为跟随路线（下次沿此路复骑）",
            color = c.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
