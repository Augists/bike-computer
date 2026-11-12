package com.augists.bikecomputer.ui.record

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.model.GpsStatus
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

    var locked by rememberSaveable { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val startRide: () -> Unit = {
        ContextCompat.startForegroundService(
            context,
            Intent(context, RecordingService::class.java).setAction(RecordingService.ACTION_START),
        )
        Unit
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasLocationPermission = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (hasLocationPermission) startRide()
    }

    val ensurePermissionAndStart: () -> Unit = {
        val needed = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) startRide() else permissionLauncher.launch(needed.toTypedArray())
    }

    val riding = state.phase != RidePhase.IDLE

    // 屏幕常亮：只在骑行中、且用户允许时打开
    val view = LocalView.current
    DisposableEffect(riding, settings.keepScreenOn) {
        view.keepScreenOn = riding && settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    // 未开始时也监听 GPS，让用户出发前就知道信号好不好
    DisposableEffect(hasLocationPermission, state.phase) {
        val previewing = hasLocationPermission && state.phase == RidePhase.IDLE
        if (previewing) controller.startGpsPreview()
        onDispose { if (previewing) controller.stopGpsPreview() }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg),
    ) {
        if (!riding) {
            IdleContent(
                gps = state.gps,
                onStart = ensurePermissionAndStart,
                onHistory = onOpenHistory,
                onSettings = onOpenSettings,
                onRoutes = onOpenRoutes,
                onNavigate = onOpenNavigate,
                activeRouteName = activeRoute?.name,
                activeRouteDistanceM = activeRoute?.totalDistanceM ?: 0.0,
                onOpenActiveRoute = activeRoute?.let {
                    { onOpenRoutePreview(it.id) }
                },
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                GpsBars(gps)
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (gps.hasFix) stringResource(R.string.gps_ready)
                    else stringResource(R.string.gps_searching),
                    style = LabelStyle,
                )
            }
            Spacer(Modifier.height(48.dp))
            Box(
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
            if (activeRouteName != null) {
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
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            StatusRow(state = state)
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
                    0 -> MainPage(state.snapshot, imperial)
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
private fun StatusRow(state: UiRideState) {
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
private fun MainPage(snapshot: RideSnapshot, imperial: Boolean) {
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
