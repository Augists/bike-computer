package com.augists.bikecomputer.ui.nav

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.nav.AmapRoutingProvider
import com.augists.bikecomputer.core.nav.NavException
import com.augists.bikecomputer.core.nav.Place
import com.augists.bikecomputer.core.nav.StraightLineRouter
import com.augists.bikecomputer.core.route.RouteImportResult
import com.augists.bikecomputer.core.route.RouteImporter
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 目的地导航：搜索地点 → 规划骑行路线 → 存为跟随路线 → 回首页开始骑行。
 *
 * 路线一旦生成，后续的转向检测、语音播报、偏航提示全部复用现有引擎，
 * 这里只负责"把目的地变成一条路线"。
 */
@Composable
fun NavigateScreen(
    onBack: () -> Unit,
    onPlanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val controller = remember { RecordingController.get(context) }
    val state by controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var keywords by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    val provider = remember { AmapRoutingProvider(BuildConfig.AMAP_WEB_KEY) }
    val hasKey = BuildConfig.AMAP_WEB_KEY.isNotBlank()
    val hasLocationPermission = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    // 导航页也需要当前位置；用 owner 令牌避免和首页互相把定位关掉
    val previewToken = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(previewToken)
        onDispose { controller.endLocationPreview(previewToken) }
    }

    fun showMessage(text: String, isError: Boolean) {
        message = text
        messageIsError = isError
    }

    fun doSearch() {
        if (keywords.isBlank() || busy) return
        scope.launch {
            busy = true
            message = null
            try {
                val result = provider.searchPlaces(
                    keywords = keywords.trim(),
                    nearLat = state.currentLat,
                    nearLon = state.currentLon,
                )
                places = result
                if (result.isEmpty()) showMessage("没有找到相关地点", true)
            } catch (e: Exception) {
                showMessage(e.message ?: "搜索失败", true)
            } finally {
                busy = false
            }
        }
    }

    fun plan(place: Place) {
        val fromLat = state.currentLat
        val fromLon = state.currentLon
        if (fromLat == null || fromLon == null) {
            showMessage("还没有定位，先等 GPS 就绪", true)
            return
        }
        scope.launch {
            busy = true
            message = null

            suspend fun saveAndOpen(route: com.augists.bikecomputer.core.route.Route) {
                val saved = withContext(Dispatchers.IO) {
                    RouteImporter.saveRoute(dao, route)
                }
                when (saved) {
                    is RouteImportResult.Success -> {
                        // 新规划的路线直接设为跟随路线
                        withContext(Dispatchers.IO) {
                            dao.clearActiveRoute()
                            dao.setActiveRoute(saved.id)
                        }
                        onPlanned(saved.id)
                    }
                    is RouteImportResult.Failure -> showMessage(saved.reason, true)
                }
            }

            try {
                val route = provider.planBikeRoute(
                    fromLat = fromLat,
                    fromLon = fromLon,
                    toLat = place.lat,
                    toLon = place.lon,
                    routeName = place.name,
                )
                saveAndOpen(route)
            } catch (e: NavException.Network) {
                // 没网络时别把用户晾在错误页：按直线方向给一条兜底路线，
                // 至少还能看到方向和剩余距离（诚实标注"直线导航"）
                val fallback = StraightLineRouter.plan(
                    fromLat = fromLat,
                    fromLon = fromLon,
                    toLat = place.lat,
                    toLon = place.lon,
                    name = StraightLineRouter.fallbackName(place.name),
                )
                saveAndOpen(fallback)
                showMessage("没有网络：已按直线方向生成路线，只作方向参考", false)
            } catch (e: Exception) {
                showMessage(e.message ?: "规划失败", true)
            } finally {
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "目的地导航", onBack = onBack)

        if (!hasKey) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "未配置高德 Web 服务 key\n在 local.properties 里填写 amap.web.key 后重新构建",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                )
            }
            return@Column
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = keywords,
                onValueChange = { keywords = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索目的地，例如「天安门」") },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, color = TextPrimary),
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (busy) SurfaceDark else Accent.copy(alpha = 0.15f))
                    .clickable(enabled = !busy) { doSearch() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (busy) "处理中…" else "搜索",
                    color = if (busy) TextSecondary else Accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            message?.let { text ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text,
                    color = if (messageIsError) Danger else TextSecondary,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(places, key = { it.id }) { place ->
                PlaceRow(place = place, onClick = { plan(place) })
            }
        }
    }
}

@Composable
private fun PlaceRow(place: Place, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceDark)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = place.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (place.distanceM >= 0) {
                Text(
                    text = if (place.distanceM >= 1000) {
                        "${place.distanceM / 1000} km"
                    } else {
                        "${place.distanceM} m"
                    },
                    style = LabelStyle,
                    color = TextSecondary,
                )
            }
        }
        if (place.address.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(text = place.address, color = TextSecondary, fontSize = 12.sp)
        }
    }
}
