package com.augists.bikecomputer.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RideDao
import com.augists.bikecomputer.core.data.TrackThumbnailPoint
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.record.EmptyStateCard
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberSmall
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlin.math.cos
import kotlin.math.min

private enum class HistoryFilter { ALL, MEDIUM_10K, LONG_30K, WITH_TRACK }

@Composable
fun HistoryScreen(
    imperial: Boolean,
    onBack: () -> Unit,
    onOpenRide: (String) -> Unit,
    onOpenStats: () -> Unit,
) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val allRides by remember(dao) { dao.observeRides() }.collectAsStateWithLifecycle(initialValue = null)
    val rides = remember(allRides) { allRides?.filter { it.finished }.orEmpty() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }

    val candidates = if (filter == HistoryFilter.WITH_TRACK) {
        val tracked by remember(dao) { dao.observeTrackedRides() }.collectAsStateWithLifecycle(initialValue = null)
        tracked
    } else rides
    val filteredRides = remember(candidates, query, filter, imperial) {
        val q = query.trim().lowercase()
        candidates.orEmpty().filter { ride ->
            val matchFilter = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.MEDIUM_10K -> ride.distanceM >= (if (imperial) 6 * 1609.344 else 10_000.0)
                HistoryFilter.LONG_30K -> ride.distanceM >= (if (imperial) 18 * 1609.344 else 30_000.0)
                HistoryFilter.WITH_TRACK -> true
            }
            val title = ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) }.lowercase()
            val sub = Formatters.rideSubtitle(ride.startedAtMs).lowercase()
            matchFilter && (q.isEmpty() || title.contains(q) || sub.contains(q))
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(
            title = stringResource(R.string.history),
            onBack = onBack,
            action = {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface)
                        .border(1.5.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenStats)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    BikeIcons.Stats(color = c.accent, size = 15.dp)
                    Text(
                        text = "统计",
                        color = c.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
        )

        if (allRides == null || candidates == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
        } else if (rides.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateCard(
                    title = "还没有骑行记录",
                    subtitle = "骑完第一次就会自动保存在本机，并显示在这里",
                    icon = { color -> BikeIcons.History(color = color, size = 26.dp) },
                )
            }
        } else {
            // 搜索框与快捷筛选胶囊（记录数 >= 2 时展示）
            if (rides.size >= 2 || query.isNotEmpty() || filter != HistoryFilter.ALL) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("按名称或日期搜索骑行…", color = c.textSecondary, fontSize = 14.sp) },
                        singleLine = true,
                        leadingIcon = { BikeIcons.Search(color = c.textSecondary, size = 16.dp) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { query = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BikeIcons.Close(color = c.textSecondary, size = 14.dp)
                                }
                            }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = TextStyle(fontSize = 14.sp, color = c.textPrimary, fontWeight = FontWeight.Medium),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = c.surface,
                            unfocusedContainerColor = c.surface,
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.borderSubtle,
                            cursorColor = c.accent,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val chips = listOf(
                            HistoryFilter.ALL to "全部",
                            HistoryFilter.MEDIUM_10K to if (imperial) "6mi+" else "10km+",
                            HistoryFilter.LONG_30K to if (imperial) "18mi+" else "30km+",
                            HistoryFilter.WITH_TRACK to "有轨迹",
                        )
                        chips.forEach { (item, label) ->
                            val selected = filter == item
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) c.accent else c.surface)
                                    .border(1.dp, if (selected) c.accent else c.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable { filter = item }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) c.onAccent else c.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            if (filteredRides.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyStateCard(
                            title = "没有符合条件的记录",
                            subtitle = "试试清空搜索关键词或切换筛选条件",
                            icon = { color -> BikeIcons.Search(color = color, size = 24.dp) },
                        )
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.accentSoft)
                                .border(1.dp, c.accent, RoundedCornerShape(10.dp))
                                .clickable {
                                    query = ""
                                    filter = HistoryFilter.ALL
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text("清除筛选", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val totalDistanceM = remember(filteredRides) { filteredRides.sumOf { it.distanceM } }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "history_summary") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "共 ${filteredRides.size} 次骑行",
                                color = c.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "累计 ${Formatters.distance(totalDistanceM, imperial)} ${Formatters.distanceUnit(imperial)}",
                                color = c.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                    items(filteredRides, key = { it.id }) { ride ->
                        RideRow(ride = ride, dao = dao, imperial = imperial, onClick = { onOpenRide(ride.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun RideRow(ride: RideEntity, dao: RideDao, imperial: Boolean, onClick: () -> Unit) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    var thumbPoints by remember(ride.id) { mutableStateOf<List<TrackThumbnailPoint>?>(null) }
    LaunchedEffect(ride.id) {
        thumbPoints = dao.getTrackThumbnail(ride.id)
    }
    val track = thumbPoints.orEmpty()
    val noTrack = thumbPoints != null && track.size < 2
    val stripColor = when {
        noTrack -> c.warning
        ride.distanceM >= 5_000.0 -> c.accent
        else -> c.borderStrong
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderSubtle, shape)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(stripColor),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ride.name.ifEmpty { Formatters.rideTitle(ride.startedAtMs) },
                        color = c.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (noTrack) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(c.warning.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "无轨迹",
                                color = c.warning,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = Formatters.distance(ride.distanceM, imperial),
                        style = HudNumberSmall.copy(fontSize = 26.sp),
                        color = c.textPrimary,
                    )
                    Text(
                        text = " ${Formatters.distanceUnit(imperial)}",
                        color = if (noTrack) c.textSecondary else c.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                    Text(
                        text = "  ·  ${Formatters.duration(ride.movingMs)}  ·  " +
                            "${Formatters.speed(ride.avgMovingSpeedMps, imperial)} ${Formatters.speedUnit(imperial)}",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(bottom = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (ride.ascentM >= 1.0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "爬升 +${Formatters.elevation(ride.ascentM, imperial)} ${Formatters.elevationUnit(imperial)}",
                        color = c.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
            if (track.size >= 2) {
                Spacer(Modifier.width(10.dp))
                MiniTrackThumb(
                    points = track,
                    modifier = Modifier.size(52.dp),
                )
            } else {
                Spacer(Modifier.width(8.dp))
                BikeIcons.ChevronRight(color = c.textSecondary, size = 16.dp)
            }
        }
    }
}

@Composable
private fun MiniTrackThumb(
    points: List<TrackThumbnailPoint>,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(c.surfaceSubtle)
            .border(1.dp, c.borderSubtle, shape)
            .padding(6.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (points.size < 2) return@Canvas
            val minLat = points.minOf { it.lat }
            val maxLat = points.maxOf { it.lat }
            val minLon = points.minOf { it.lon }
            val maxLon = points.maxOf { it.lon }
            val midLat = (minLat + maxLat) / 2.0
            val mPerDeg = 111_320.0 * cos(Math.toRadians(midLat))
            val spanX = ((maxLon - minLon) * mPerDeg).coerceAtLeast(1.0)
            val spanY = ((maxLat - minLat) * 110_540.0).coerceAtLeast(1.0)
            val scale = min(size.width / spanX, size.height / spanY).toFloat()
            val dx = (size.width - spanX.toFloat() * scale) / 2f
            val dy = (size.height - spanY.toFloat() * scale) / 2f

            val path = Path()
            points.forEachIndexed { idx, point ->
                val x = dx + ((point.lon - minLon) * mPerDeg).toFloat() * scale
                val y = dy + ((maxLat - point.lat) * 110_540.0).toFloat() * scale
                if (idx == 0 || point.startsSegment) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = c.accent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val start = points.first()
            drawCircle(
                color = c.success,
                radius = 2.5.dp.toPx(),
                center = Offset(
                    dx + ((start.lon - minLon) * mPerDeg).toFloat() * scale,
                    dy + ((maxLat - start.lat) * 110_540.0).toFloat() * scale,
                ),
            )
        }
    }
}

/** 瑞士风格统一二级页顶栏：实体返回键 + 居粗体标题 + 1.5dp 碳墨分隔线。 */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val c = BikeTheme.colors
    val backLabel = stringResource(R.string.back)
    Column(modifier = Modifier.fillMaxWidth().background(c.bg).padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                    .semantics { contentDescription = backLabel }
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                BikeIcons.Back(color = c.textPrimary, size = 18.dp)
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    color = c.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = c.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (action != null) {
                action()
            } else {
                Spacer(Modifier.size(38.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))
    }
}
