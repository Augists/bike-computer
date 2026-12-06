package com.augists.bikecomputer.ui.record

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.map.TiandituStyle
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.map.BaseMap
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceElevated
import com.augists.bikecomputer.ui.theme.TextSecondary
import org.maplibre.android.geometry.LatLng

/** 表盘地图页：天地图底图，相机跟随当前位置。 */
@Composable
internal fun MapPage(state: UiRideState) {
    val center = when {
        state.currentLat != null && state.currentLon != null ->
            LatLng(state.currentLat, state.currentLon)
        state.routePoints.isNotEmpty() ->
            LatLng(state.routePoints.first().lat, state.routePoints.first().lon)
        else -> null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (TiandituStyle.hasKey(BuildConfig.TIANDITU_TK)) {
            BaseMap(
                modifier = Modifier.fillMaxSize(),
                center = center,
                route = state.routePoints.map { it.lat to it.lon },
                track = state.liveTrack,
                trackSegmentStarts = state.liveTrackSegmentStarts,
            )
            // 没有任何位置也没有路线时，地图只能显示空白海面/灰底，
            // 必须在上面说清楚"为什么什么都没有、该怎么办"
            if (center == null) {
                NoLocationOverlay(reason = state.gps.label)
            }
        } else {
            MapKeyHint()
        }
    }
}

@Composable
private fun NoLocationOverlay(reason: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceElevated.copy(alpha = 0.92f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = "还没有位置（$reason）", color = TextSecondary, fontSize = 14.sp)
            Text(
                text = "拿到定位后这里会显示地图和实时轨迹；" +
                    "室内基本收不到卫星，到室外空旷处等待即可",
                style = LabelStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun MapKeyHint() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "未配置地图密钥",
                color = TextSecondary,
                fontSize = 16.sp,
            )
            Text(
                text = "在 local.properties 里填写 tianditu.tk 后重新构建",
                style = LabelStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
