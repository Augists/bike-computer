package com.augists.bikecomputer.ui.route

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RouteEntity
import com.augists.bikecomputer.core.data.RideDao
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.route.RouteImporter
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.record.EmptyStateCard
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 路线管理：导入 GPX、选择要跟随的路线。 */
@Composable
fun RouteScreen(
    imperial: Boolean = false,
    onBack: () -> Unit,
    onPreviewRoute: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    RouteManager(dao, imperial, onBack, onPreviewRoute)
}

@Composable
internal fun RouteManager(
    dao: RideDao,
    imperial: Boolean,
    onBack: () -> Unit,
    onPreviewRoute: (String) -> Unit,
) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routesState by remember(dao) { dao.observeRoutes() }.collectAsStateWithLifecycle(initialValue = null)
    val routes = routesState.orEmpty()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<RouteEntity?>(null) }

    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                message = withContext(Dispatchers.IO) {
                    RouteImporter.importFromUri(context, dao, uri).message()
                }
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(title = "路线管理", onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (busy) c.surfaceMuted else c.accent)
                    .clickable(enabled = !busy) {
                        importer.launch(
                            arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"),
                        )
                    },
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
                    text = if (busy) "正在导入…" else "导入 GPX 路线",
                    color = if (busy) c.textSecondary else c.onAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            message?.let { text ->
                Spacer(Modifier.height(10.dp))
                Text(text = text, style = LabelStyle, color = c.textSecondary)
            }
        }

        if (routesState == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
        } else if (routes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateCard(
                    title = "还没有路线",
                    subtitle = "从 Strava 或骑行论坛下载 GPX 文件后导入，\n选中即可开启路线跟随与语音转向",
                    icon = { color -> BikeIcons.Route(color = color, size = 26.dp) },
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(routes, key = { it.id }) { route ->
                    RouteRow(
                        route = route,
                        imperial = imperial,
                        onToggleSelect = {
                            scope.launch {
                                if (route.active) {
                                    dao.clearActiveRoute()
                                } else {
                                    dao.setActiveRoute(route.id)
                                }
                            }
                        },
                        onPreview = { onPreviewRoute(route.id) },
                        onRename = { renameId = route.id },
                        onDelete = { deleteTarget = route },
                    )
                }
            }
        }
    }

    routes.firstOrNull { it.id == renameId }?.let { target ->
        var draft by rememberSaveable(target.id) { mutableStateOf(target.name) }
        val name = draft.trim()
        AlertDialog(
            onDismissRequest = { renameId = null },
            containerColor = c.surface,
            title = { Text("重命名路线", color = c.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("路线名称") },
                    singleLine = true,
                    isError = name.isEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotEmpty() && name != target.name,
                    onClick = {
                        renameId = null
                        scope.launch {
                            message = if (dao.renameRoute(target.id, name) == 1) null else "路线已不存在"
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameId = null }) { Text("取消", color = c.textSecondary) }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("删除路线「${target.name}」？", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (target.active) {
                        "该路线当前正处于跟随状态，删除后将同时取消跟随，且无法恢复。"
                    } else {
                        "删除后该路线数据无法恢复，如需再次使用可重新导入 GPX。"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        scope.launch {
                            withContext(Dispatchers.IO) { dao.deleteRoute(target.id) }
                        }
                    },
                ) { Text("删除", color = c.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消", color = c.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun RouteRow(
    route: RouteEntity,
    imperial: Boolean,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(
                width = if (route.active) 2.dp else 1.dp,
                color = if (route.active) c.accent else c.borderSubtle,
                shape = shape,
            )
            .clickable(onClick = onToggleSelect)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = route.name,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (route.active) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(c.accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "跟随中",
                                color = c.onAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "${Formatters.distance(route.totalDistanceM, imperial)} ${Formatters.distanceUnit(imperial)}  ·  " +
                        "爬升 ${Formatters.elevation(route.totalAscentM, imperial)} ${Formatters.elevationUnit(imperial)}",
                    color = c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (route.active) c.surfaceMuted else c.accentSoft)
                    .border(1.dp, if (route.active) c.borderSubtle else c.accent, RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleSelect)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (route.active) "取消跟随" else "设为跟随",
                    color = if (route.active) c.textPrimary else c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.surfaceMuted)
                    .border(1.dp, c.borderSubtle, RoundedCornerShape(8.dp))
                    .clickable(onClick = onPreview)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "预览",
                    color = c.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.surfaceMuted)
                    .border(1.dp, c.borderSubtle, RoundedCornerShape(8.dp))
                    .clickable(onClick = onRename)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "重命名",
                    color = c.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.dangerSoft)
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "删除",
                    color = c.danger,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
