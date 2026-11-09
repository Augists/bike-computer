package com.augists.bikecomputer.ui.route

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RideDao
import com.augists.bikecomputer.core.data.RouteEntity
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.route.GpxParser
import com.augists.bikecomputer.core.route.RouteCodec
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
import java.util.UUID

/**
 * 路线管理：导入 GPX、选择要跟随的路线。
 *
 * 一次只跟随一条路线，选中后骑行时表盘会多出"路线"页。
 */
@Composable
fun RouteScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val scope = rememberCoroutineScope()
    val routes by dao.observeRoutes().collectAsStateWithLifecycle(initialValue = emptyList())
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                message = withContext(Dispatchers.IO) { importGpx(context, dao, uri) }
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "路线", onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent.copy(alpha = 0.12f))
                    .clickable(enabled = !busy) {
                        importer.launch(
                            arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"),
                        )
                    }
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (busy) "正在导入…" else "导入 GPX 路线",
                    color = Accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            message?.let { text ->
                Spacer(Modifier.height(10.dp))
                Text(text = text, style = LabelStyle, color = TextSecondary)
            }

            Spacer(Modifier.height(16.dp))
        }

        if (routes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "还没有路线\n从 Strava、骑行论坛下载 GPX 文件后导入",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                )
            }
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(routes, key = { it.id }) { route ->
                    RouteRow(
                        route = route,
                        onSelect = {
                            scope.launch {
                                dao.clearActiveRoute()
                                dao.setActiveRoute(route.id)
                            }
                        },
                        onDelete = {
                            scope.launch { dao.deleteRoute(route.id) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteRow(
    route: RouteEntity,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .border(
                width = if (route.active) 1.5.dp else 0.dp,
                color = if (route.active) Accent else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = route.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${Formatters.distance(route.totalDistanceM)} km  ·  " +
                    "爬升 ${Formatters.elevation(route.totalAscentM)} m" +
                    if (route.active) "  ·  跟随中" else "",
                color = if (route.active) Accent else TextSecondary,
                fontSize = 13.sp,
            )
        }
        Text(
            text = "删除",
            color = Danger.copy(alpha = 0.8f),
            fontSize = 13.sp,
            modifier = Modifier.clickable(onClick = onDelete).padding(8.dp),
        )
    }
}

private suspend fun importGpx(context: Context, dao: RideDao, uri: Uri): String {
    return try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return "读不到文件内容"
        if (bytes.size > 20 * 1024 * 1024) return "文件太大了（超过 20 MB）"

        val route = GpxParser.parseBytes(bytes) ?: return "不是有效的 GPX（至少需要 2 个点）"
        if (route.totalDistanceM < 10) return "路线太短了"

        dao.upsertRoute(
            RouteEntity(
                id = UUID.randomUUID().toString(),
                name = route.name,
                totalDistanceM = route.totalDistanceM,
                totalAscentM = route.totalAscentM,
                createdAtMs = System.currentTimeMillis(),
                pointsBlob = RouteCodec.encode(route.points),
            ),
        )
        "已导入：${route.name}（${Formatters.distance(route.totalDistanceM)} km）"
    } catch (e: Exception) {
        "导入失败：${e.message ?: "未知错误"}"
    }
}
