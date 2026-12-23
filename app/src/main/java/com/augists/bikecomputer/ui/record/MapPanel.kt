package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.core.prefs.MapKeys
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.map.TiandituStyle
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.map.BaseMap
import com.augists.bikecomputer.ui.map.MapControlStack
import com.augists.bikecomputer.ui.map.rememberMapCameraController
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumberMedium
import com.augists.bikecomputer.ui.theme.LabelStyle
import org.maplibre.android.geometry.LatLng
import java.util.Locale

/**
 * 表盘地图页：可自由拖动缩放的天地图底图 + 右侧缩放/全景/归位控制 + 底部固定实时速度条。
 * 手动拖动地图时自动解除跟随，不会每秒把视野拉回；点「归位」即可重新锁定当前位置。
 */
@Composable
internal fun MapPage(
    state: UiRideState,
    imperial: Boolean = false,
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val camera = rememberMapCameraController()
    var following by remember { mutableStateOf(true) }

    val routeCoords = remember(state.routePoints) { state.routePoints.map { it.lat to it.lon } }
    val center = when {
        state.currentLat != null && state.currentLon != null ->
            LatLng(state.currentLat, state.currentLon)
        state.routePoints.isNotEmpty() ->
            LatLng(state.routePoints.first().lat, state.routePoints.first().lon)
        else -> null
    }
    val fitPoints = remember(routeCoords, state.liveTrack) {
        when {
            routeCoords.size >= 2 -> routeCoords
            state.liveTrack.size >= 2 -> state.liveTrack
            else -> emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderStrong, shape),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(c.surfaceMuted),
        ) {
            if (TiandituStyle.hasKey(MapKeys.tiles)) {
                BaseMap(
                    modifier = Modifier.fillMaxSize(),
                    center = center,
                    route = routeCoords,
                    track = state.liveTrack,
                    trackSegmentStarts = state.liveTrackSegmentStarts,
                    interactive = true,
                    followCenter = following,
                    satellite = satellite,
                    controller = camera,
                    onUserGesture = { following = false },
                )
                if (center == null) {
                    NoLocationOverlay(reason = state.gps.label)
                }
            } else {
                MapKeyHint()
            }

            // 左上角路线状态徽章
            state.routeProgress?.let { progress ->
                val offText = "${Formatters.elevation(progress.offRouteM, imperial)} ${Formatters.elevationUnit(imperial)}"
                val statusText = when {
                    progress.onRoute -> "在路线上 · ${(progress.fraction * 100).toInt()}%"
                    else -> "偏离 $offText"
                }
                val bg = if (progress.onRoute) c.bannerBg else c.danger
                val fg = if (progress.onRoute) c.bannerText else c.onAccent
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = statusText,
                        color = fg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // 右上角矢量 / 卫星底图一键切换胶囊
            if (TiandituStyle.hasKey(MapKeys.tiles)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (satellite) c.accent else c.surface.copy(alpha = 0.94f))
                        .border(
                            1.5.dp,
                            if (satellite) c.accent else c.borderStrong,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable(onClick = onToggleSatellite)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (satellite) "卫星影像" else "标准地图",
                        color = if (satellite) c.onAccent else c.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            // 右侧缩放 / 看全路线 / 归位控制组
            if (TiandituStyle.hasKey(MapKeys.tiles)) {
                MapControlStack(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                    onZoomIn = { camera.zoomBy(1.2) },
                    onZoomOut = { camera.zoomBy(-1.2) },
                    showFitRoute = fitPoints.size >= 2,
                    onFitRoute = {
                        following = false
                        camera.fitBounds(fitPoints)
                    },
                    showRecenter = center != null,
                    isFollowing = following,
                    onRecenter = {
                        following = true
                        center?.let { camera.moveTo(it, zoom = 16.0) }
                    },
                )
            }
        }

        Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))

        // 底部固定实时速度 / 剩余 / 已骑仪表条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = Formatters.speed(state.snapshot.speedMps, imperial),
                    style = HudNumberMedium.copy(fontSize = 38.sp, lineHeight = 40.sp),
                    color = c.textPrimary,
                )
                Text(
                    text = " ${Formatters.speedUnit(imperial).uppercase(Locale.US)}",
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                state.routeProgress?.let { progress ->
                    MapMiniStat(
                        label = "剩余",
                        value = "${Formatters.distance(progress.remainingM, imperial)} ${Formatters.distanceUnit(imperial)}",
                    )
                }
                MapMiniStat(
                    label = "已骑",
                    value = "${Formatters.distance(state.snapshot.distanceM, imperial)} ${Formatters.distanceUnit(imperial)}",
                )
            }
        }
    }
}

@Composable
private fun MapMiniStat(label: String, value: String) {
    val c = BikeTheme.colors
    Column(horizontalAlignment = Alignment.End) {
        Text(text = label, color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(
            text = value,
            color = c.textPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun NoLocationOverlay(reason: String) {
    val c = BikeTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(c.surface.copy(alpha = 0.95f))
                .border(1.5.dp, c.borderStrong, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = "还没有位置（$reason）", color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "拿到定位后这里会显示地图和实时轨迹；室内基本收不到卫星，到室外空旷处等待即可",
                color = c.textSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun MapKeyHint() {
    val c = BikeTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "未配置地图密钥",
                color = c.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "可在设置中填写天地图服务端密钥",
                color = c.textSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            com.augists.bikecomputer.ui.settings.MapKeyButton()
        }
    }
}
