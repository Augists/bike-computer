package com.augists.bikecomputer.ui.record

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.R
import com.augists.bikecomputer.core.ble.BleSensorState
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.GpsHints
import com.augists.bikecomputer.core.model.GpsUiState
import com.augists.bikecomputer.core.model.RidePhase
import com.augists.bikecomputer.core.model.RideSnapshot
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.service.RecordingService
import com.augists.bikecomputer.service.UiRideState
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Amber
import com.augists.bikecomputer.ui.theme.Bg
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.HudNumber
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceElevated
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary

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
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    // 首页显示当前跟随的路线，让用户知道"开始骑行"会跟着哪条路走
    val dao = remember { com.augists.bikecomputer.core.data.AppDatabase.get(context).rideDao() }
    val routes by dao.observeRoutes().collectAsStateWithLifecycle(initialValue = emptyList())
    val activeRoute = routes.firstOrNull { it.active }
    // 首页顺便显示一下上次骑了多少，打开 app 就有个参照
    val lastRide by dao.observeLastRide().collectAsStateWithLifecycle(initialValue = null)

    var locked by rememberSaveable { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    // 用户拒绝过一次权限后，再点"去开启权限"就直接跳系统设置（运行时弹窗不会再出现）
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

    // 需要申请的权限：定位是硬性要求；通知权限缺失不应该挡住开始骑行。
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
        // 不要读 result map：如果用户之前已授予定位、只缺通知权限，
        // 回调里根本没有定位权限这一项，会把"已授权"误判成拒绝，
        // 表现就是点"开始骑行"没有任何反应。这里回查真实权限。
        if (hasFineLocation()) {
            // 之前是在"没权限"状态下注册的监听，必须重新注册一次才会有数据
            controller.restartLocation()
            action?.let(startRide)
        } else {
            permissionAsked = true
        }
    }

    // 点"开始骑行"：权限齐了立刻开始，否则先申请；回调里再开始，避免用户多点一次。
    val ensurePermissionAndStart: (String) -> Unit = { action ->
        val missing = missingPermissions()
        if (missing.isEmpty()) {
            startRide(action)
        } else {
            pendingRideAction = action
            permissionLauncher.launch(missing)
        }
    }

    // 点"去开启权限"：先弹运行时权限；已经拒绝过就跳应用详情页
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

    // Android 12+ 用户可以只给"大致位置"：FINE 没有就定位不可用，文案要说清楚
    val coarseOnly = !hasFineLocation() &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    val riding = state.phase != RidePhase.IDLE

    // 屏幕常亮：只在骑行中、且用户允许时打开
    val view = LocalView.current
    DisposableEffect(riding, settings.keepScreenOn) {
        view.keepScreenOn = riding && settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    // 未开始时也监听 GPS，让用户出发前就知道信号好不好。
    // 用 owner 令牌，生命周期严格跟着这个页面：反复启停会让 GNSS 引擎不停冷启动，
    // 永远等不到星（这是"一直定位中"的根因之一）。
    val previewToken = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(previewToken)
        onDispose { controller.endLocationPreview(previewToken) }
    }
    // 只在"第一次开始"时自动上锁；暂停后继续不重新上锁
    var lastPhase by remember { mutableStateOf(RidePhase.IDLE) }
    LaunchedEffect(state.phase) {
        if (state.phase == RidePhase.RECORDING && lastPhase == RidePhase.IDLE) locked = true
        if (state.phase == RidePhase.IDLE) locked = false
        lastPhase = state.phase
    }

    // 结束后自动进入详情页，能马上看到这次骑行的结果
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg),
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
                onOpenActiveRoute = activeRoute?.let {
                    { onOpenRoutePreview(it.id) }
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
            )
        } else {
            RidingContent(
                state = state,
                imperial = settings.imperialUnits,
                locked = locked,
                onUnlock = { locked = false },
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
            )
        }
    }

    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            title = { Text(stringResource(R.string.confirm_stop_title)) },
            text = { Text(stringResource(R.string.confirm_stop_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showStopConfirm = false
                    controller.stop()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

// ── 未开始 ──────────────────────────────────────────────────────────────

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
    onOpenActiveRoute: (() -> Unit)? = null,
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
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = "导航",
                color = TextSecondary,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onNavigate).padding(12.dp),
            )
            Text(
                text = "路线",
                color = TextSecondary,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onRoutes).padding(12.dp),
            )
            Text(
                text = stringResource(R.string.history),
                color = TextSecondary,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onHistory).padding(12.dp),
            )
            Text(
                text = stringResource(R.string.settings),
                color = TextSecondary,
                fontSize = 15.sp,
                modifier = Modifier.clickable(onClick = onSettings).padding(12.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "码表",
                color = TextPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 10.sp,
            )
            Spacer(Modifier.height(28.dp))
            GpsIndicator(
                gps = gps,
                onRequestPermission = onRequestPermission,
                onOpenLocationSettings = onOpenLocationSettings,
                onRetryLocation = onRetryLocation,
                coarseOnly = coarseOnly,
            )
            Spacer(Modifier.height(48.dp))
            if (checkingRecovery) {
                Text("正在检查上次骑行…", color = TextSecondary)
            } else if (interruptedRideSummary != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("上次骑行中断", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(interruptedRideSummary, style = LabelStyle, textAlign = TextAlign.Center)
                    Button(onClick = onContinueInterrupted) { Text("继续上次骑行") }
                    TextButton(onClick = onFinishInterrupted) { Text("结束并保存") }
                }
            } else Box(
                modifier = Modifier
                    .size(200.dp)
                    .clip(CircleShape)
                    .background(Accent.copy(alpha = 0.10f))
                    .border(2.dp, Accent, CircleShape)
                    .clickable(onClick = onStart),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.start_ride),
                    color = Accent,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (activeRouteName != null && interruptedRideSummary == null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "跟随路线：$activeRouteName · ${Formatters.distance(activeRouteDistanceM)} km",
                    style = LabelStyle,
                    color = Amber,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clickable(enabled = onOpenActiveRoute != null) {
                            onOpenActiveRoute?.invoke()
                        }
                        .padding(8.dp),
                )
            }
            if (lastRideSummary != null && interruptedRideSummary == null) {
                Spacer(Modifier.height(if (activeRouteName != null) 8.dp else 20.dp))
                Text(
                    text = "上次骑行：$lastRideSummary",
                    style = LabelStyle,
                    color = TextSecondary.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clickable(enabled = onOpenLastRide != null) {
                            onOpenLastRide?.invoke()
                        }
                        .padding(8.dp),
                )
            }
        }

        Text(
            text = "打开即骑 · 数据只存在这台手机上",
            style = LabelStyle,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            textAlign = TextAlign.Center,
        )
    }
}

// ── 骑行中 ──────────────────────────────────────────────────────────────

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
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            StatusRow(state = state, onGpsAction = onGpsAction)
            // 定位出问题时必须醒目地写在最上面，别让用户骑完才发现没记到轨迹
            GpsHints.ridingWarning(state.gps)?.let { warning ->
                Spacer(Modifier.height(6.dp))
                WarningBanner(
                    text = warning,
                    onClick = onGpsAction,
                    actionLabel = if (state.gps.state == GpsUiState.LOCATION_DISABLED) {
                        "去开启"
                    } else {
                        "重试"
                    },
                )
            }
            state.routeProgress?.let { progress ->
                if (progress.nextManeuver != null) {
                    TurnStrip(progress = progress)
                    Spacer(Modifier.height(6.dp))
                }
            }
            val pagerState = rememberPagerState(pageCount = { 4 })
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> MainPage(state.snapshot, imperial, state.sensors)
                    1 -> MapPage(state = state)
                    2 -> DetailPage(state.snapshot, imperial)
                    else -> RoutePage(state = state, imperial = imperial)
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                PageDots(count = 4, current = pagerState.currentPage)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.phase == RidePhase.PAUSED) {
                    RoundButton(
                        label = stringResource(R.string.resume),
                        onClick = onResume,
                        background = Accent,
                        contentColor = Color(0xFF00121A),
                    )
                } else {
                    RoundButton(label = stringResource(R.string.pause), onClick = onPause)
                }
                RoundButton(label = stringResource(R.string.lap), onClick = onLap)
                DangerButton(label = stringResource(R.string.stop), onClick = onStop)
            }
        }

        if (locked) {
            LockOverlay(onUnlock = onUnlock)
        }
    }
}

@Composable
private fun StatusRow(state: UiRideState, onGpsAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GpsBars(state.gps)
        Spacer(Modifier.size(8.dp))
        val phaseText = when (state.phase) {
            RidePhase.RECORDING -> "记录中"
            RidePhase.PAUSED -> "已暂停"
            RidePhase.ACQUIRING -> "定位中"
            else -> ""
        }
        Text(
            text = phaseText,
            style = LabelStyle,
            color = if (state.phase == RidePhase.PAUSED) Amber else TextSecondary,
        )
        // 骑行途中也要能看到定位出了问题：没信号/定位被关掉时给一句可点的提示，
        // 否则用户只看到 0 格信号和"记录中"，不知道这趟其实没在定位。
        if (state.gps.state != GpsUiState.FIXED && state.gps.state != GpsUiState.NO_PERMISSION) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = state.gps.label,
                style = LabelStyle,
                color = if (state.gps.state == GpsUiState.LOCATION_DISABLED) Danger else Amber,
                modifier = Modifier
                    .clickable(onClick = onGpsAction)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (state.snapshot.lapCount > 1) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = "第 ${state.snapshot.lapCount} 圈",
                style = LabelStyle,
                color = Amber,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = Formatters.duration(state.snapshot.elapsedMs),
            style = LabelStyle,
            color = TextSecondary,
        )
    }
}

@Composable
private fun MainPage(
    snapshot: RideSnapshot,
    imperial: Boolean,
    sensors: BleSensorState = BleSensorState(),
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = stringResource(R.string.speed), style = LabelStyle, letterSpacing = 3.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = Formatters.speed(snapshot.speedMps, imperial),
                style = HudNumber,
            )
            Text(
                text = Formatters.speedUnit(imperial),
                style = LabelStyle,
                modifier = Modifier.padding(start = 8.dp, bottom = 20.dp),
            )
        }
        Spacer(Modifier.height(36.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            MetricCell(
                label = stringResource(R.string.distance),
                value = Formatters.distance(snapshot.distanceM, imperial),
                unit = Formatters.distanceUnit(imperial),
            )
            MetricCell(
                label = stringResource(R.string.duration),
                value = Formatters.duration(snapshot.elapsedMs),
            )
            MetricCell(
                label = stringResource(R.string.avg_speed),
                value = Formatters.speed(snapshot.avgMovingSpeedMps, imperial),
                unit = Formatters.speedUnit(imperial),
            )
        }
        // 连了传感器才显示心率/踏频，没连就不占地方
        if (sensors.heartRateBpm != null || sensors.cadenceRpm != null) {
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (sensors.heartRateBpm != null) {
                    MetricCell(
                        label = "心率",
                        value = sensors.heartRateBpm.toString(),
                        unit = "bpm",
                        valueColor = Danger,
                    )
                }
                if (sensors.cadenceRpm != null) {
                    MetricCell(
                        label = "踏频",
                        value = sensors.cadenceRpm.toString(),
                        unit = "rpm",
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailPage(snapshot: RideSnapshot, imperial: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            MetricCell(
                label = stringResource(R.string.ascent),
                value = Formatters.elevation(snapshot.ascentM, imperial),
                unit = Formatters.elevationUnit(imperial),
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.grade),
                value = Formatters.grade(snapshot.gradePercent),
                unit = "%",
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.altitude),
                value = Formatters.elevation(snapshot.altitudeM, imperial),
                unit = Formatters.elevationUnit(imperial),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(40.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            MetricCell(
                label = stringResource(R.string.max_speed),
                value = Formatters.speed(snapshot.maxSpeedMps, imperial),
                unit = Formatters.speedUnit(imperial),
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.calories),
                value = Formatters.calories(snapshot.caloriesKcal),
                unit = "kcal",
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                label = stringResource(R.string.moving_time),
                value = Formatters.duration(snapshot.movingMs),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ── 锁屏 ────────────────────────────────────────────────────────────────

@Composable
private fun LockOverlay(onUnlock: () -> Unit) {
    var hint by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { hint = true },
                    onLongPress = { onUnlock() },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceElevated.copy(alpha = 0.9f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (hint) "继续长按解锁" else "已锁定 · 长按解锁",
                style = LabelStyle,
                color = TextSecondary,
            )
        }
    }
}

/**
 * 连续这么久收不到任何卫星信号，就不再显示"正在搜星"，改为明确的排障提示。
 */
private const val NO_SIGNAL_HINT_MS = 60_000L

/**
 * 定位状态指示：信号格 + 一句能看懂的话。
 *
 * 关键是每种状态都要给出"下一步该做什么"——
 * 没权限去开权限，定位没开去开定位，搜星中提示去室外。
 */
@Composable
private fun GpsIndicator(
    gps: GpsStatus,
    onRequestPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRetryLocation: () -> Unit,
    coarseOnly: Boolean = false,
) {
    val color = when (gps.state) {
        GpsUiState.FIXED -> Accent
        GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED -> Danger
        GpsUiState.STALE -> Amber
        else -> TextSecondary
    }

    // 只给了"大致位置"时，需要说清楚要的是"精确位置"，否则用户不知道去哪改
    val title = if (gps.state == GpsUiState.NO_PERMISSION && coarseOnly) {
        "需要精确位置"
    } else {
        gps.label
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GpsBars(gps)
            Spacer(Modifier.size(8.dp))
            Text(text = title, style = LabelStyle, color = color)
        }

        // 每种状态都要给出可点的下一步，不能只显示一句话让用户干等
        val action: Pair<String, () -> Unit>? = when (gps.state) {
            GpsUiState.NO_PERMISSION -> "去开启权限" to onRequestPermission
            GpsUiState.LOCATION_DISABLED -> "去开启定位" to onOpenLocationSettings
            GpsUiState.SEARCHING, GpsUiState.STALE, GpsUiState.COARSE ->
                "重新定位" to onRetryLocation
            GpsUiState.FIXED -> null
        }
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = action.first,
                color = Accent,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable(onClick = action.second)
                    .padding(8.dp),
            )
        }

        when (gps.state) {
            GpsUiState.NO_PERMISSION -> if (coarseOnly) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "现在只允许了\"大致位置\"，到系统设置 → 权限 → 位置 里改成\"精确位置\"",
                    style = LabelStyle.copy(fontSize = 11.sp),
                    color = Danger.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                )
            }

            GpsUiState.SEARCHING -> {
                Spacer(Modifier.height(8.dp))
                // 连续一分钟一颗星都收不到，就不能再说"正在搜星"了——
                // 这时候要么位置不对，要么这台机器根本收不到信号。
                if (gps.noSignalForMs >= NO_SIGNAL_HINT_MS) {
                    Text(
                        text = "已经 ${gps.noSignalForMs / 1000} 秒没有收到任何卫星信号（信号强度 " +
                            "${"%.0f".format(gps.bestCn0DbHz)} dB-Hz）",
                        style = LabelStyle.copy(fontSize = 11.sp),
                        color = Danger.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "① 到室外空旷处再试（室内/车内基本收不到）\n" +
                            "② 取下金属保护壳或支架\n" +
                            "③ 室外仍这样，说明这台手机的 GPS 天线可能有问题",
                        style = LabelStyle.copy(fontSize = 11.sp),
                        color = TextSecondary.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = when {
                            // 能看到卫星但信号极弱：说明基本收不到，多半是室内/严重遮挡
                            gps.satellites > 0 && gps.bestCn0DbHz > 0f && gps.bestCn0DbHz < 20f ->
                                "已看到 ${gps.satellites} 颗卫星但信号很弱（最强 ${"%.0f".format(gps.bestCn0DbHz)}），去室外空旷处"
                            gps.satellites > 0 ->
                                "已看到 ${gps.satellites} 颗卫星，等待定位（去室外更快）"
                            else ->
                                "正在搜星，去室外空旷处更快"
                        },
                        style = LabelStyle.copy(fontSize = 11.sp),
                        color = TextSecondary.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            GpsUiState.STALE -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "定位超过 20 秒没有更新（隧道/遮挡），点上方重新定位",
                    style = LabelStyle.copy(fontSize = 11.sp),
                    color = Amber.copy(alpha = 0.8f),
                )
            }

            GpsUiState.COARSE -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "已用基站/Wi-Fi 给出大致位置（精度约 ${"%.0f".format(gps.bestAccuracyM)} 米），" +
                        "GPS 还在搜星；等显示\"GPS 已就绪\"再开始记录轨迹",
                    style = LabelStyle.copy(fontSize = 11.sp),
                    color = Amber.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                )
            }

            else -> Unit
        }
    }
}
