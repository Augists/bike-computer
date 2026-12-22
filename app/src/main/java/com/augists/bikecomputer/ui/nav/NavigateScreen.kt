package com.augists.bikecomputer.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.ImeAction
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.nav.AmapRoutingProvider
import com.augists.bikecomputer.core.nav.NavException
import com.augists.bikecomputer.core.nav.Place
import com.augists.bikecomputer.core.nav.SavedPlace
import com.augists.bikecomputer.core.nav.StraightLineRouter
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.core.route.RouteImportResult
import com.augists.bikecomputer.core.route.RouteImporter
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.record.EmptyStateCard
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 目的地导航：搜索地点 → 规划骑行路线 → 存为跟随路线 → 回首页开始骑行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NavigateScreen(
    imperial: Boolean = false,
    onBack: () -> Unit,
    onPlanned: (String) -> Unit,
) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val controller = remember { RecordingController.get(context) }
    val settingsRepo = remember { SettingsRepository(context) }
    val settings by settingsRepo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val state by controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var keywords by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    val provider = remember { AmapRoutingProvider(BuildConfig.AMAP_WEB_KEY) }
    val hasKey = BuildConfig.AMAP_WEB_KEY.isNotBlank()

    val previewToken = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(previewToken)
        onDispose { controller.endLocationPreview(previewToken) }
    }

    fun showMessage(text: String, isError: Boolean) {
        message = text
        messageIsError = isError
    }

    fun doSearch(overrideQuery: String? = null) {
        val q = (overrideQuery ?: keywords).trim()
        if (q.isEmpty() || busy) return
        if (overrideQuery != null) keywords = q
        scope.launch {
            busy = true
            message = null
            places = emptyList()
            try {
                settingsRepo.addRecentSearch(q)
                val result = provider.searchPlaces(
                    keywords = q,
                    nearLat = state.currentLat,
                    nearLon = state.currentLon,
                )
                if (keywords.trim() != q) return@launch
                places = result
                if (result.isEmpty()) showMessage("没有找到相关地点", true)
            } catch (e: Exception) {
                if (keywords.trim() == q) showMessage(e.message ?: "搜索失败", true)
            } finally {
                busy = false
            }
        }
    }

    fun isFavorite(place: Place): Boolean = settings.favoritePlaces.any {
        it.matches(SavedPlace(place.id, place.name, place.address, place.lat, place.lon))
    }

    fun plan(place: Place) {
        if (busy) return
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
                        withContext(Dispatchers.IO) {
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

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(title = "目的地导航", onBack = onBack)

        if (!hasKey) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "未配置高德 Web 服务 key\n在 local.properties 里填写 amap.web.key 后重新构建",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                )
            }
            return@Column
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (state.currentLat == null || state.currentLon == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.warning.copy(alpha = 0.14f))
                        .border(1.dp, c.warning, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "正在获取当前位置，规划路线前需先定位",
                        color = c.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "重试",
                        color = c.warning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clickable { controller.restartLocation() },
                    )
                }
            }
            OutlinedTextField(
                value = keywords,
                onValueChange = {
                    keywords = it
                    places = emptyList()
                    message = null
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索目的地，例如「天安门」", color = c.textSecondary) },
                singleLine = true,
                leadingIcon = { BikeIcons.Search(color = c.textSecondary, size = 18.dp) },
                trailingIcon = if (keywords.isNotEmpty()) {
                    {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    keywords = ""
                                    places = emptyList()
                                    message = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BikeIcons.Close(color = c.textSecondary, size = 15.dp)
                        }
                    }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                shape = RoundedCornerShape(12.dp),
                textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary, fontWeight = FontWeight.Medium),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = c.surface,
                    unfocusedContainerColor = c.surface,
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.borderStrong,
                    cursorColor = c.accent,
                ),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (busy) c.surfaceMuted else c.accent)
                    .clickable(enabled = !busy) { doSearch() },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = c.accent,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (busy) "正在搜索规划…" else "搜索目的地",
                    color = if (busy) c.textSecondary else c.onAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            message?.let { text ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text,
                    color = if (messageIsError) c.danger else c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (places.isEmpty() && !busy) {
            val hasShortcuts = settings.favoritePlaces.isNotEmpty() || settings.recentSearches.isNotEmpty()
            if (!hasShortcuts && message == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyStateCard(
                        title = "输入想去的地方",
                        subtitle = "自动规划骑行路线，支持收藏常去地点、离线直线兜底与转向语音播报",
                        icon = { color -> BikeIcons.Navigate(color = color, size = 26.dp) },
                    )
                }
            } else if (hasShortcuts) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (settings.favoritePlaces.isNotEmpty()) {
                        item(key = "fav_header") {
                            Text(
                                text = "FAVORITES · 常用收藏（点一下直接规划）",
                                color = c.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                        items(settings.favoritePlaces, key = { "fav_${it.id}" }) { fav ->
                            FavoritePlaceRow(
                                place = fav,
                                enabled = !busy,
                                onPlan = {
                                    plan(
                                        Place(
                                            id = fav.id,
                                            name = fav.name,
                                            address = fav.address,
                                            lat = fav.lat,
                                            lon = fav.lon,
                                            distanceM = -1,
                                        ),
                                    )
                                },
                                onRemove = {
                                    scope.launch { settingsRepo.toggleFavoritePlace(fav) }
                                },
                            )
                        }
                    }
                    if (settings.recentSearches.isNotEmpty()) {
                        item(key = "recent_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "RECENT · 最近搜索",
                                    color = c.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp,
                                )
                                Text(
                                    text = "清空",
                                    color = c.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { scope.launch { settingsRepo.clearRecentSearches() } }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        item(key = "recent_chips") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                settings.recentSearches.forEach { term ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(c.surface)
                                            .border(1.dp, c.borderSubtle, RoundedCornerShape(9.dp))
                                            .clickable(enabled = !busy) { doSearch(term) }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = term,
                                            color = c.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(places, key = { it.id }) { place ->
                    PlaceRow(
                        place = place,
                        imperial = imperial,
                        enabled = !busy,
                        favorite = isFavorite(place),
                        onToggleFavorite = {
                            scope.launch {
                                settingsRepo.toggleFavoritePlace(
                                    SavedPlace(place.id, place.name, place.address, place.lat, place.lon),
                                )
                            }
                        },
                        onClick = { plan(place) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritePlaceRow(
    place: SavedPlace,
    enabled: Boolean,
    onPlan: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderSubtle, shape)
            .clickable(enabled = enabled, onClick = onPlan)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = place.name, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (place.address.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(text = place.address, color = c.textSecondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            BikeIcons.Star(color = c.accent, filled = true, size = 18.dp)
        }
    }
}

@Composable
private fun PlaceRow(
    place: Place,
    imperial: Boolean,
    enabled: Boolean,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.borderSubtle, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = place.name,
                    color = c.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (place.distanceM >= 0) {
                    Spacer(Modifier.width(8.dp))
                    val distLabel = if (imperial) {
                        if (place.distanceM >= 161) {
                            "${Formatters.distance(place.distanceM.toDouble(), true)} mi"
                        } else {
                            "${Formatters.elevation(place.distanceM.toDouble(), true)} ft"
                        }
                    } else {
                        if (place.distanceM >= 1000) {
                            "${Formatters.distance(place.distanceM.toDouble(), false)} km"
                        } else {
                            "${place.distanceM} m"
                        }
                    }
                    Text(
                        text = distLabel,
                        style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                        color = c.accent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (place.address.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(text = place.address, color = c.textSecondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center,
        ) {
            BikeIcons.Star(
                color = if (favorite) c.accent else c.textSecondary,
                filled = favorite,
                size = 18.dp,
            )
        }
    }
}
