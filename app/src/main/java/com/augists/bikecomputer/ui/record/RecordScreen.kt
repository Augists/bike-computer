package com.augists.bikecomputer.ui.record

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.ble.BleSensorState
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.model.GpsHints
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.GpsUiState
import com.augists.bikecomputer.core.model.HudField
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.service.RecordingService
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.HudNumber
import com.augists.bikecomputer.ui.theme.HudNumberMedium
import com.augists.bikecomputer.ui.theme.HudNumberSmall
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun RecordScreen(
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRideDetail: (String) -> Unit,
    onOpenRoutes: () -> Unit,
    onOpenNavigate: () -> Unit,
    onOpenRoutePreview: (String) -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { RecordingController.get(context) }
    val settingsRepository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    val dao = remember { com.augists.bikecomputer.core.data.AppDatabase.get(context).rideDao() }
    val routes by remember(dao) { dao.observeRoutes() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeRoute = routes.firstOrNull { it.active }
    val lastRide by remember(dao) { dao.observeLastRide() }.collectAsStateWithLifecycle(initialValue = null)

    var locked by rememberSaveable { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var permissionAsked by rememberSaveable { mutableStateOf(false) }
    var pendingRideAction by rememberSaveable { mutableStateOf<String?>(null) }

    val openAppSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", context.packageName, null),
                ),
            )
        }
        Unit
    }

    val startRide: (String) -> Unit = { action ->
        ContextCompat.startForegroundService(
            context,
            Intent(context, RecordingService::class.java).setAction(action),
        )
        Unit
    }

    val missingPermissions: () -> Array<String> = {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val action = pendingRideAction
        pendingRideAction = null
        if (hasFineLocation()) {
            controller.restartLocation()
            action?.let(startRide)
        } else {
            permissionAsked = true
        }
    }

    val ensurePermissionAndStart: (String) -> Unit = { action ->
        val missing = missingPermissions()
        if (missing.isEmpty()) {
            startRide(action)
        } else {
            pendingRideAction = action
            permissionLauncher.launch(missing)
        }
    }

    val requestLocationPermission: () -> Unit = {
        val missing = missingPermissions()
        if (missing.isEmpty() || permissionAsked) openAppSettings() else permissionLauncher.launch(missing)
    }

    val openLocationSettings: () -> Unit = {
        runCatching {
            context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
        Unit
    }

    val coarseOnly = !hasFineLocation() &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    val riding = state.phase != RidePhase.IDLE

    // 骑行中按返回键防误退：锁定时阻断并提示长按解锁；未锁定时需 2 秒内连按两次才退回桌面
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = riding) {
        if (locked) {
            Toast.makeText(context, "已锁定，长按解锁后操作", Toast.LENGTH_SHORT).show()
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs < 2000L) {
                (context as? android.app.Activity)?.moveTaskToBack(true)
            } else {
                lastBackPressMs = now
                Toast.makeText(context, "再按一次返回桌面，后台将继续记录", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val view = LocalView.current
    DisposableEffect(riding, settings.keepScreenOn, settings.powerSaveMode) {
        view.keepScreenOn = riding && settings.keepScreenOn && !settings.powerSaveMode
        onDispose { view.keepScreenOn = false }
    }

    val previewToken = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(previewToken)
        onDispose { controller.endLocationPreview(previewToken) }
    }

    var lastPhase by remember { mutableStateOf(RidePhase.IDLE) }
    LaunchedEffect(state.phase) {
        if (state.phase == RidePhase.RECORDING && lastPhase == RidePhase.IDLE) locked = true
        if (state.phase == RidePhase.IDLE) locked = false
        lastPhase = state.phase
    }

    LaunchedEffect(state.lastFinishedRideId) {
        state.lastFinishedRideId?.let { id ->
            onOpenRideDetail(id)
            controller.consumeFinishedRide()
        }
    }

    LaunchedEffect(state.recordingError) {
        state.recordingError?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            controller.consumeRecordingError()
        }
    }

    val toggleNight: () -> Unit = {
        scope.launch { settingsRepository.setNightMode(!settings.nightMode) }
        Unit
    }

    val batteryPercent = if (riding) rememberBatteryPercent() else null
    val wallClock = if (riding) rememberWallClock() else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BikeTheme.colors.bg),
    ) {
        if (!riding) {
            IdleContent(
                gps = state.gps,
                onStart = { ensurePermissionAndStart(RecordingService.ACTION_START) },
                checkingRecovery = state.checkingRecovery,
                interruptedRideSummary = state.interruptedRide?.let { ride ->
                    "${Formatters.rideTitle(ride.startedAtMs)} · " +
                        "${Formatters.distance(ride.distanceM, settings.imperialUnits)} " +
                        "${Formatters.distanceUnit(settings.imperialUnits)} · ${Formatters.duration(ride.elapsedMs)}"
                },
                onContinueInterrupted = { ensurePermissionAndStart(RecordingService.ACTION_CONTINUE_INTERRUPTED) },
                onFinishInterrupted = controller::finishInterruptedRide,
                onHistory = onOpenHistory,
                onSettings = onOpenSettings,
                onRoutes = onOpenRoutes,
                onNavigate = onOpenNavigate,
                activeRouteName = activeRoute?.name,
                activeRouteDistanceM = activeRoute?.totalDistanceM ?: 0.0,
                imperial = settings.imperialUnits,
                onOpenActiveRoute = activeRoute?.let {
                    { onOpenRoutePreview(it.id) }
                },
                onClearActiveRoute = activeRoute?.let {
                    {
                        scope.launch {
                            withContext(Dispatchers.IO) { dao.clearActiveRoute() }
                        }
                        Unit
                    }
                },
                lastRideSummary = lastRide?.let { ride ->
                    "${Formatters.rideTitle(ride.startedAtMs)} · " +
                        "${Formatters.distance(ride.distanceM, settings.imperialUnits)} " +
                        "${Formatters.distanceUnit(settings.imperialUnits)} · " +
                        Formatters.duration(ride.movingMs)
                },
                onOpenLastRide = lastRide?.let { ride -> { onOpenRideDetail(ride.id) } },
                onRequestPermission = requestLocationPermission,
                onOpenLocationSettings = openLocationSettings,
                onRetryLocation = { controller.restartLocation() },
                coarseOnly = coarseOnly,
                sensors = state.sensors,
                nightMode = settings.nightMode,
                onToggleNightMode = toggleNight,
            )
        } else {
            RidingContent(
                state = state,
                imperial = settings.imperialUnits,
                locked = locked,
                onUnlock = { locked = false },
                onLock = { locked = true },
                onPause = { controller.pause() },
                onResume = { controller.resume() },
                onLap = { controller.lap() },
                onStop = { showStopConfirm = true },
                onGpsAction = {
                    if (state.gps.state == GpsUiState.LOCATION_DISABLED) {
                        openLocationSettings()
                    } else {
                        controller.restartLocation()
                    }
                },
                nightMode = settings.nightMode,
                onToggleNightMode = toggleNight,
                batteryPercent = batteryPercent,
                wallClock = wallClock,
                hudFields = settings.hudFields,
                hudCompactMode = settings.hudCompactMode,
                satelliteMap = settings.satelliteMap,
                onToggleSatellite = {
                    scope.launch { settingsRepository.setSatelliteMap(!settings.satelliteMap) }
                    Unit
                },
            )
        }
    }

    if (showStopConfirm) {
        val c = BikeTheme.colors
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(stringResource(R.string.confirm_stop_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.confirm_stop_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showStopConfirm = false
                    controller.stop()
                }) { Text(stringResource(R.string.confirm), color = c.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(stringResource(R.string.cancel), color = c.textSecondary)
                }
            },
        )
    }
}

// ── 未开始（瑞士工业仪表准备页）────────────────────────────────────────────

@Composable
internal fun IdleContent(
    gps: GpsStatus,
    onStart: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onRoutes: () -> Unit,
    onNavigate: () -> Unit,
    activeRouteName: String? = null,
    activeRouteDistanceM: Double = 0.0,
    imperial: Boolean = false,
    onOpenActiveRoute: (() -> Unit)? = null,
    onClearActiveRoute: (() -> Unit)? = null,
    onRequestPermission: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onRetryLocation: () -> Unit = {},
    coarseOnly: Boolean = false,
    lastRideSummary: String? = null,
    onOpenLastRide: (() -> Unit)? = null,
    checkingRecovery: Boolean = false,
    interruptedRideSummary: String? = null,
    onContinueInterrupted: () -> Unit = {},
    onFinishInterrupted: () -> Unit = {},
    sensors: BleSensorState = BleSensorState(),
    nightMode: Boolean = false,
    onToggleNightMode: () -> Unit = {},
) {
    val c = BikeTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶部瑞士仪表标题栏 + 昼夜一键切换 + GPS 状态胶囊
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CYCLE INSTRUMENT",
                        color = c.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.8.sp,
                    )
                    Text(
                        text = "自行车码表",
                        color = c.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                // 一键日/夜模式切换
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface)
                        .border(1.5.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleNightMode),
                    contentAlignment = Alignment.Center,
                ) {
                    if (nightMode) {
                        BikeIcons.Sun(color = c.accent, size = 19.dp)
                    } else {
                        BikeIcons.Moon(color = c.textPrimary, size = 19.dp)
                    }
                }
                Spacer(Modifier.width(8.dp))
                GpsStatusPill(
                    gps = gps,
                    coarseOnly = coarseOnly,
                    onClick = when (gps.state) {
                        GpsUiState.NO_PERMISSION -> onRequestPermission
                        GpsUiState.LOCATION_DISABLED -> onOpenLocationSettings
                        else -> onRetryLocation
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(c.borderStrong),
            )
        }

        // 中央核心仪表准备卡片
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.surface)
                .border(1.5.dp, c.borderSubtle, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "READY TO RIDE",
                color = c.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(4.dp))
            GpsDetailStatus(
                gps = gps,
                coarseOnly = coarseOnly,
                onRequestPermission = onRequestPermission,
                onOpenLocationSettings = onOpenLocationSettings,
                onRetryLocation = onRetryLocation,
            )

            Spacer(Modifier.height(16.dp))

            // 三格实测遥测条：卫星数 / 定位精度 / 蓝牙传感器
            TelemetryReadinessBar(gps = gps, sensors = sensors)

            Spacer(Modifier.height(20.dp))

            if (checkingRecovery) {
                Text("正在检查上次骑行…", color = c.textSecondary, fontSize = 15.sp)
            } else if (interruptedRideSummary != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.surfaceSubtle)
                        .border(1.5.dp, c.warning, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "上次骑行中断",
                        color = c.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = interruptedRideSummary,
                        style = LabelStyle,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onContinueInterrupted,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.accent,
                            contentColor = c.onAccent,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("继续上次骑行", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onFinishInterrupted) {
                        Text("结束并保存", color = c.textSecondary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                // 大号国际安全橙「开始骑行」主触发栏（104dp 高，戴手套一拍即走）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.accent)
                        .clickable(onClick = onStart)
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.start_ride),
                            color = c.onAccent,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                        )
                        Text(
                            text = "自动锁屏防误触 · 纯本地记录",
                            color = c.onAccent.copy(alpha = 0.86f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(c.onAccent.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        BikeIcons.Play(color = c.onAccent, size = 26.dp)
                    }
                }
            }
        }

        // 跟随路线卡片
        if (activeRouteName != null && interruptedRideSummary == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable(enabled = onOpenActiveRoute != null) { onOpenActiveRoute?.invoke() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ACTIVE ROUTE · 跟随路线",
                        color = c.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = activeRouteName,
                        color = c.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${Formatters.distance(activeRouteDistanceM, imperial)} ${Formatters.distanceUnit(imperial)}",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (onClearActiveRoute != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.surfaceMuted)
                            .border(1.dp, c.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearActiveRoute)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "取消",
                            color = c.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.primaryActionBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "预览",
                        color = c.primaryActionText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 上次骑行摘要卡片
        if (lastRideSummary != null && interruptedRideSummary == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface)
                    .border(1.5.dp, c.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable(enabled = onOpenLastRide != null) { onOpenLastRide?.invoke() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LAST RIDE · 上次骑行",
                        color = c.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = lastRideSummary,
                        color = c.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BikeIcons.ChevronRight(color = c.textPrimary, size = 18.dp)
            }
        }

        // 底部四键硬件导航栏（导航 / 路线 / 历史 / 设置，一键直达）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IdleNavButton(
                label = "导航",
                onClick = onNavigate,
                modifier = Modifier.weight(1f),
            ) { color -> BikeIcons.Navigate(color = color, size = 19.dp) }
            IdleNavButton(
                label = "路线",
                onClick = onRoutes,
                modifier = Modifier.weight(1f),
            ) { color -> BikeIcons.Route(color = color, size = 19.dp) }
            IdleNavButton(
                label = stringResource(R.string.history),
                onClick = onHistory,
                modifier = Modifier.weight(1f),
            ) { color -> BikeIcons.History(color = color, size = 19.dp) }
            IdleNavButton(
                label = stringResource(R.string.settings),
                onClick = onSettings,
                modifier = Modifier.weight(1f),
            ) { color -> BikeIcons.Settings(color = color, size = 19.dp) }
        }
    }
}

@Composable
private fun GpsStatusPill(
    gps: GpsStatus,
    coarseOnly: Boolean,
    onClick: () -> Unit,
) {
    val c = BikeTheme.colors
    val tint = when (gps.state) {
        GpsUiState.FIXED -> c.success
        GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED -> c.danger
        GpsUiState.STALE, GpsUiState.COARSE -> c.warning
        else -> c.textSecondary
    }
    val text = if (gps.state == GpsUiState.NO_PERMISSION && coarseOnly) "需精确位置" else gps.label
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(c.surface)
            .border(1.5.dp, if (gps.state == GpsUiState.FIXED) c.borderSubtle else tint, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GpsBars(gps, activeColor = tint)
        Text(
            text = text,
            color = tint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun TelemetryReadinessBar(gps: GpsStatus, sensors: BleSensorState) {
    val c = BikeTheme.colors
    val satText = if (gps.usedInFix > 0) "${gps.usedInFix} 颗" else if (gps.satellites > 0) "${gps.satellites} 可见" else "—"
    val accText = if (gps.bestAccuracyM > 0f) String.format(Locale.US, "±%.0f m", gps.bestAccuracyM) else "—"
    val bleText = when {
        sensors.connected -> sensors.connectedName?.take(6) ?: "已连接"
        sensors.scanning -> "扫描中"
        else -> "未连接"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 10.dp),
        ) {
            TelemetryMiniCell(label = "定位卫星", value = satText, modifier = Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            TelemetryMiniCell(label = "定位精度", value = accText, modifier = Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            TelemetryMiniCell(
                label = "蓝牙外设",
                value = bleText,
                valueColor = if (sensors.connected) c.info else c.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
    }
}

@Composable
private fun TelemetryMiniCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
) {
    val c = BikeTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = label, color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            color = if (valueColor == androidx.compose.ui.graphics.Color.Unspecified) c.textPrimary else valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IdleNavButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
) {
    val c = BikeTheme.colors
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface)
            .border(1.5.dp, c.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(c.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = c.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

// ── 骑行中（瑞士 1px 精密表盘）─────────────────────────────────────────────

@Composable
internal fun RidingContent(
    state: UiRideState,
    imperial: Boolean,
    locked: Boolean,
    onUnlock: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onLap: () -> Unit,
    onStop: () -> Unit,
    onGpsAction: () -> Unit = {},
    onLock: () -> Unit = {},
    nightMode: Boolean = false,
    onToggleNightMode: () -> Unit = {},
    batteryPercent: Int? = null,
    wallClock: String? = null,
    hudFields: List<HudField> = HudField.DEFAULTS,
    hudCompactMode: Boolean = false,
    satelliteMap: Boolean = false,
    onToggleSatellite: () -> Unit = {},
) {
    val c = BikeTheme.colors
    val haptic = LocalHapticFeedback.current
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()

    // 新计圈 3.5 秒醒目横幅反馈（按钮/自动计圈/音量键均会触发）
    var seenLapCount by remember { mutableIntStateOf(state.laps.size) }
    var lapBanner by remember { mutableStateOf<com.augists.bikecomputer.core.model.LapRecord?>(null) }
    LaunchedEffect(state.laps.size) {
        if (state.laps.size > seenLapCount) {
            lapBanner = state.laps.lastOrNull()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            seenLapCount = state.laps.size
            delay(3500L)
            lapBanner = null
        } else {
            seenLapCount = state.laps.size
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusRow(
                state = state,
                onGpsAction = onGpsAction,
                nightMode = nightMode,
                onToggleNightMode = onToggleNightMode,
                onLock = onLock,
            )

            // 手机电量低于 20% 时弹出提醒
            if (batteryPercent != null && batteryPercent in 1..20) {
                WarningBanner(
                    text = "手机电量仅剩 $batteryPercent%，建议调低亮度或关闭屏幕常亮",
                    color = c.warning,
                )
            }

            GpsHints.ridingWarning(state.gps)?.let { warning ->
                WarningBanner(
                    text = warning,
                    onClick = onGpsAction,
                    actionLabel = if (state.gps.state == GpsUiState.LOCATION_DISABLED) "去开启" else "重试",
                )
            }

            lapBanner?.let { lap ->
                LapCompletedBanner(lap = lap, imperial = imperial)
            }

            state.routeProgress?.let { progress ->
                if (progress.nextManeuver != null) {
                    TurnStrip(
                        progress = progress,
                        routeName = state.routeName,
                        imperial = imperial,
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                // 在地图页把全部滑动手势交给地图（拖动/缩放路线），通过底部分段页签一键切换页面
                userScrollEnabled = pagerState.currentPage != 1,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> MainPage(
                        snapshot = state.snapshot,
                        imperial = imperial,
                        sensors = state.sensors,
                        paused = state.phase == RidePhase.PAUSED,
                        wallClock = wallClock,
                        hudFields = hudFields,
                        compactMode = hudCompactMode,
                    )
                    1 -> MapPage(
                        state = state,
                        imperial = imperial,
                        satellite = satelliteMap,
                        onToggleSatellite = onToggleSatellite,
                    )
                    2 -> DetailPage(state.snapshot, imperial)
                    else -> RoutePage(state = state, imperial = imperial)
                }
            }

            SegmentedPageTabs(
                labels = listOf("表盘", "地图", "详情", "路线"),
                current = pagerState.currentPage,
                onSelect = { target ->
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .alpha(if (locked) 0.36f else 1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.phase == RidePhase.PAUSED) {
                    HardwareActionButton(
                        label = stringResource(R.string.resume),
                        onClick = onResume,
                        background = c.accent,
                        contentColor = c.onAccent,
                        borderColor = c.accent,
                        icon = { color -> BikeIcons.Play(color = color, size = 18.dp) },
                        modifier = Modifier.weight(1.25f),
                    )
                } else {
                    HardwareActionButton(
                        label = stringResource(R.string.pause),
                        onClick = onPause,
                        icon = { color -> BikeIcons.Pause(color = color, size = 16.dp) },
                        modifier = Modifier.weight(1.25f),
                    )
                }
                HardwareActionButton(
                    label = stringResource(R.string.lap),
                    onClick = onLap,
                    icon = { color -> BikeIcons.Flag(color = color, size = 16.dp) },
                    modifier = Modifier.weight(1f),
                )
                HardwareActionButton(
                    label = stringResource(R.string.stop),
                    onClick = onStop,
                    background = c.dangerSoft,
                    contentColor = c.danger,
                    borderColor = c.danger,
                    icon = { color -> BikeIcons.Stop(color = color, size = 14.dp) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (locked) {
            LockOverlay(onUnlock = onUnlock)
        }
    }
}

@Composable
private fun StatusRow(
    state: UiRideState,
    onGpsAction: () -> Unit,
    nightMode: Boolean,
    onToggleNightMode: () -> Unit,
    onLock: () -> Unit,
) {
    val c = BikeTheme.colors
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GpsBars(state.gps)
            Spacer(Modifier.width(8.dp))
            val phaseText = when (state.phase) {
                RidePhase.RECORDING -> "记录中"
                RidePhase.PAUSED -> "已暂停"
                RidePhase.ACQUIRING -> "定位中"
                else -> ""
            }
            val badgeBg = if (state.phase == RidePhase.PAUSED) c.warning else c.bannerBg
            val badgeFg = if (state.phase == RidePhase.PAUSED) c.onAccent else c.bannerText
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (state.phase == RidePhase.PAUSED) badgeFg else c.accent),
                )
                Text(
                    text = phaseText,
                    color = badgeFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (state.gps.state != GpsUiState.FIXED && state.gps.state != GpsUiState.NO_PERMISSION) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = state.gps.label,
                    style = LabelStyle,
                    color = if (state.gps.state == GpsUiState.LOCATION_DISABLED) c.danger else c.warning,
                    modifier = Modifier
                        .clickable(onClick = onGpsAction)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            if (state.snapshot.lapCount > 1) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "第 ${state.snapshot.lapCount} 圈",
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Spacer(Modifier.weight(1f))

            // 解锁态下可随时切昼夜或手动重新上锁
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleNightMode)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (nightMode) {
                    BikeIcons.Sun(color = c.accent, size = 15.dp)
                } else {
                    BikeIcons.Moon(color = c.textSecondary, size = 15.dp)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onLock)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                BikeIcons.Lock(color = c.textSecondary, size = 14.dp)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = Formatters.duration(state.snapshot.elapsedMs),
                color = c.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))
    }
}

/**
 * 第一页：瑞士 1px 精密表盘。
 * 顶部大速度 + 速度区段条，下方 2×2 硬朗分割网格（距离 / 时间 / 均速 / 爬升），
 * 连了蓝牙传感器时自动在底部平滑拼接心率/踏频条。
 */
@Composable
private fun MainPage(
    snapshot: RideSnapshot,
    imperial: Boolean,
    sensors: BleSensorState = BleSensorState(),
    paused: Boolean = false,
    wallClock: String? = null,
    hudFields: List<HudField> = HudField.DEFAULTS,
    compactMode: Boolean = false,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val outerBorder = if (paused) c.warning else c.borderStrong
    val outerBorderWidth = if (paused) 2.5.dp else 1.5.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(c.surface)
            .border(outerBorderWidth, outerBorder, shape),
    ) {
        // 顶部 Hero 速度区块
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "实时速度 · SPEED",
                        color = c.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    if (paused) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(c.warning)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "已暂停",
                                color = c.onAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
                Text(
                    text = buildString {
                        if (!wallClock.isNullOrBlank()) append("$wallClock · ")
                        append("MAX ${Formatters.speed(snapshot.maxSpeedMps, imperial)}")
                    },
                    color = c.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AutoFitText(
                    text = Formatters.speed(snapshot.speedMps, imperial),
                    style = HudNumber,
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(c.accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = Formatters.speedUnit(imperial).uppercase(Locale.US),
                            color = c.onAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    SpeedZoneBars(speedMps = snapshot.speedMps)
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))

        val fields = if (hudFields.size >= 4) hudFields else HudField.DEFAULTS
        val cellStyle = if (compactMode) {
            HudNumberMedium.copy(fontSize = 44.sp, lineHeight = 46.sp)
        } else {
            HudNumberMedium
        }

        // 第一行可配置数据格（紧凑模式下即为全部 2 格超大字）
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            HudFieldSlot(
                field = fields[0],
                snapshot = snapshot,
                sensors = sensors,
                imperial = imperial,
                valueStyle = cellStyle,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
            HudFieldSlot(
                field = fields[1],
                snapshot = snapshot,
                sensors = sensors,
                imperial = imperial,
                valueStyle = cellStyle,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (!compactMode) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))

            // 第二行可配置数据格
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                HudFieldSlot(
                    field = fields[2],
                    snapshot = snapshot,
                    sensors = sensors,
                    imperial = imperial,
                    valueStyle = cellStyle,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
                HudFieldSlot(
                    field = fields[3],
                    snapshot = snapshot,
                    sensors = sensors,
                    imperial = imperial,
                    valueStyle = cellStyle,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }

        // 连了 BLE 传感器时底部自动出现精密传感器条（若主格已直接配置心率/踏频则避免重复）
        val showHrStrip = sensors.heartRateBpm != null && HudField.HEART_RATE !in fields.take(if (compactMode) 2 else 4)
        val showCadStrip = sensors.cadenceRpm != null && HudField.CADENCE !in fields.take(if (compactMode) 2 else 4)
        if (showHrStrip || showCadStrip) {
            Box(Modifier.fillMaxWidth().height(1.5.dp).background(c.borderStrong))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(c.surfaceSubtle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showHrStrip) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            BikeIcons.Heart(color = c.danger, size = 14.dp)
                            Text("心率", color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = sensors.heartRateBpm.toString(),
                                style = HudNumberSmall,
                                color = c.danger,
                            )
                            Text(
                                text = " bpm",
                                color = c.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                }
                if (showHrStrip && showCadStrip) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
                }
                if (showCadStrip) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("踏频", color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = sensors.cadenceRpm.toString(),
                                style = HudNumberSmall,
                                color = c.info,
                            )
                            Text(
                                text = " rpm",
                                color = c.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudFieldSlot(
    field: HudField,
    snapshot: RideSnapshot,
    sensors: BleSensorState,
    imperial: Boolean,
    valueStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    val formatted = field.format(snapshot, sensors, imperial)
    val valueColor = when (field) {
        HudField.HEART_RATE -> if (sensors.heartRateBpm != null) c.danger else c.textSecondary
        HudField.CADENCE -> if (sensors.cadenceRpm != null) c.info else c.textSecondary
        else -> androidx.compose.ui.graphics.Color.Unspecified
    }
    Box(
        modifier = modifier.padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        MetricCell(
            label = field.label,
            value = formatted.value,
            unit = formatted.unit,
            valueStyle = valueStyle,
            valueColor = valueColor,
        )
    }
}

/** 第三页：完整 6 格精密数据表（2×3 网格，大字号、零拥挤）。 */
@Composable
private fun DetailPage(snapshot: RideSnapshot, imperial: Boolean) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val elevUnit = Formatters.elevationUnit(imperial)
    val speedUnit = Formatters.speedUnit(imperial)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(c.surface)
            .border(1.5.dp, c.borderStrong, shape),
    ) {
        DetailGridRow(
            leftLabel = stringResource(R.string.descent),
            leftValue = Formatters.elevation(snapshot.descentM, imperial),
            leftUnit = elevUnit,
            rightLabel = stringResource(R.string.grade),
            rightValue = Formatters.grade(snapshot.gradePercent),
            rightUnit = "%",
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        DetailGridRow(
            leftLabel = stringResource(R.string.altitude),
            leftValue = Formatters.elevation(snapshot.altitudeM, imperial),
            leftUnit = elevUnit,
            rightLabel = stringResource(R.string.max_speed),
            rightValue = Formatters.speed(snapshot.maxSpeedMps, imperial),
            rightUnit = speedUnit,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
        DetailGridRow(
            leftLabel = stringResource(R.string.calories),
            leftValue = Formatters.calories(snapshot.caloriesKcal),
            leftUnit = "kcal",
            rightLabel = stringResource(R.string.moving_time),
            rightValue = Formatters.duration(snapshot.movingMs),
            rightUnit = "",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DetailGridRow(
    leftLabel: String,
    leftValue: String,
    leftUnit: String,
    rightLabel: String,
    rightValue: String,
    rightUnit: String,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    Row(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            MetricCell(label = leftLabel, value = leftValue, unit = leftUnit)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderSubtle))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            MetricCell(label = rightLabel, value = rightValue, unit = rightUnit)
        }
    }
}

// ── 锁屏防误触 ──────────────────────────────────────────────────────────

@Composable
private fun LockOverlay(onUnlock: () -> Unit) {
    val c = BikeTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var hint by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    hint = true
                    var unlocked = false
                    val progressJob = scope.launch {
                        val totalMs = 850L
                        val stepMs = 25L
                        var elapsed = 0L
                        while (elapsed < totalMs) {
                            delay(stepMs)
                            elapsed += stepMs
                            holdProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
                        }
                        unlocked = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onUnlock()
                    }
                    waitForUpOrCancellation()
                    progressJob.cancel()
                    if (!unlocked) {
                        holdProgress = 0f
                    }
                }
            },
    ) {
        // 停靠在底部按钮区正上方，绝不遮挡顶栏计时器或中央速度表盘
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(c.bannerBg)
                .border(1.5.dp, c.accent, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BikeIcons.Lock(color = c.accent, size = 16.dp)
                Text(
                    text = when {
                        holdProgress > 0.05f -> "按住不要松手，正在解锁…"
                        hint -> "继续长按屏幕任意处解锁"
                        else -> "已锁定 · 长按任意处解锁"
                    },
                    color = c.bannerText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (holdProgress > 0f) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(c.bannerText.copy(alpha = 0.22f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(holdProgress)
                            .fillMaxHeight()
                            .background(c.accent),
                    )
                }
            }
        }
    }
}

private const val NO_SIGNAL_HINT_MS = 60_000L

@Composable
private fun GpsDetailStatus(
    gps: GpsStatus,
    coarseOnly: Boolean,
    onRequestPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRetryLocation: () -> Unit,
) {
    val c = BikeTheme.colors
    val color = when (gps.state) {
        GpsUiState.FIXED -> c.textPrimary
        GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED -> c.danger
        GpsUiState.STALE, GpsUiState.COARSE -> c.warning
        else -> c.textPrimary
    }
    val headline = when {
        gps.state == GpsUiState.NO_PERMISSION && coarseOnly -> "需要精确位置"
        gps.state == GpsUiState.FIXED -> "定位已就绪，随时出发"
        else -> gps.label
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = headline,
            color = color,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )

        val action: Pair<String, () -> Unit>? = when (gps.state) {
            GpsUiState.NO_PERMISSION -> "去开启权限" to onRequestPermission
            GpsUiState.LOCATION_DISABLED -> "去开启定位" to onOpenLocationSettings
            GpsUiState.SEARCHING, GpsUiState.STALE, GpsUiState.COARSE -> "重新定位" to onRetryLocation
            GpsUiState.FIXED -> null
        }
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.accentSoft)
                    .border(1.dp, c.accent, RoundedCornerShape(8.dp))
                    .clickable(onClick = action.second)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = action.first,
                    color = c.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        when (gps.state) {
            GpsUiState.NO_PERMISSION -> if (coarseOnly) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "现在只允许了\"大致位置\"，到系统设置 → 权限 → 位置 里改成\"精确位置\"",
                    color = c.danger,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp,
                )
            }

            GpsUiState.SEARCHING -> {
                Spacer(Modifier.height(8.dp))
                if (gps.noSignalForMs >= NO_SIGNAL_HINT_MS) {
                    Text(
                        text = "已经 ${gps.noSignalForMs / 1000} 秒没有收到任何卫星信号（信号强度 " +
                            "${"%.0f".format(gps.bestCn0DbHz)} dB-Hz）",
                        color = c.danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "① 到室外空旷处再试（室内/车内基本收不到）\n" +
                            "② 取下金属保护壳或支架\n" +
                            "③ 室外仍这样，说明这台手机的 GPS 天线可能有问题",
                        color = c.textSecondary,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp,
                    )
                } else {
                    Text(
                        text = when {
                            gps.satellites > 0 && gps.bestCn0DbHz > 0f && gps.bestCn0DbHz < 20f ->
                                "已看到 ${gps.satellites} 颗卫星但信号很弱（最强 ${"%.0f".format(gps.bestCn0DbHz)}），去室外空旷处"
                            gps.satellites > 0 ->
                                "已看到 ${gps.satellites} 颗卫星，等待定位（去室外更快）"
                            else ->
                                "正在搜星，去室外空旷处更快"
                        },
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            GpsUiState.STALE -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "定位超过 20 秒没有更新（隧道/遮挡），点上方重新定位",
                    color = c.warning,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }

            GpsUiState.COARSE -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "已用基站/Wi-Fi 给出大致位置（精度约 ${"%.0f".format(gps.bestAccuracyM)} 米），" +
                        "GPS 还在搜星；等显示\"GPS 已就绪\"再开始记录轨迹",
                    color = c.warning,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp,
                )
            }

            else -> Unit
        }
    }
}

/** 新计圈完成时的 3.5 秒瑞士风高对比提示横幅。 */
@Composable
private fun LapCompletedBanner(
    lap: com.augists.bikecomputer.core.model.LapRecord,
    imperial: Boolean,
) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.bannerBg)
            .border(1.5.dp, c.accent, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BikeIcons.Flag(color = c.accent, size = 16.dp)
            Text(
                text = "第 ${lap.index} 圈完成",
                color = c.bannerText,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Text(
            text = "${Formatters.distance(lap.distanceM, imperial)} ${Formatters.distanceUnit(imperial)} · " +
                "${Formatters.duration(lap.durationMs)} · " +
                "${Formatters.speed(lap.avgSpeedMps, imperial)} ${Formatters.speedUnit(imperial)}",
            color = c.bannerSubText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

/** 实时监听手机电量百分比，用于骑行中低电提醒（<20%）。 */
@Composable
private fun rememberBatteryPercent(): Int? {
    val context = LocalContext.current
    var percent by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(context) {
        fun extract(intent: Intent?): Int? {
            if (intent == null) return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return null
            return (level * 100 / scale).coerceIn(0, 100)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                percent = extract(intent)
            }
        }
        val sticky = runCatching {
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        percent = extract(sticky)

        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return percent
}

/** 实时当前壁钟（HH:mm），方便骑行途中随时判断离天黑还有多久。 */
@Composable
private fun rememberWallClock(): String {
    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    var text by remember { mutableStateOf(LocalTime.now().format(fmt)) }
    LaunchedEffect(Unit) {
        while (true) {
            text = LocalTime.now().format(fmt)
            delay(15_000L)
        }
    }
    return text
}
