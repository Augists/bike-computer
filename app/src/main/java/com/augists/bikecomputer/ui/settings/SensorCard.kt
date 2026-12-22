package com.augists.bikecomputer.ui.settings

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.ble.BleConnectionPhase
import com.augists.bikecomputer.core.format.Formatters
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.theme.BikeTheme
import kotlinx.coroutines.launch
import java.util.Locale

private val WHEEL_PRESETS = listOf(
    "700x25" to 2.096,
    "700x28" to 2.136,
    "26x1.95" to 2.050,
    "29x2.3" to 2.330,
)

@Composable
internal fun SensorCard() {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val controller = remember { RecordingController.get(context) }
    val manager = remember { controller.sensors }
    val rideState by controller.state.collectAsStateWithLifecycle()
    val found by manager.found.collectAsStateWithLifecycle()
    val repository = remember { SettingsRepository(context) }
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val sensorState = rideState.sensors

    val wheel = settings.wheelCircumferenceM
    val imperial = settings.imperialUnits
    var includeAll by remember { mutableStateOf(false) }

    // 离开设置页时自动停止 BLE 扫描，避免后台持续扫描耗电
    DisposableEffect(manager) {
        onDispose {
            manager.stopScan()
            manager.setIncludeAllDevices(false)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        if (manager.hasPermission()) manager.startScan()
    }

    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "BLE 传感器", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = when {
                        !sensorState.supported -> "不支持 BLE"
                        sensorState.phase == BleConnectionPhase.CONNECTING -> "正在连接"
                        sensorState.phase == BleConnectionPhase.SUBSCRIBING -> "正在订阅数据"
                        sensorState.hasLiveData -> "正在接收数据"
                        sensorState.hadData -> "暂无新读数"
                        sensorState.connected -> "已连接，等待数据"
                        sensorState.scanning -> "扫描中…"
                        else -> "未连接"
                    },
                    color = if (sensorState.connected) c.info else c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "速度/踏频、心率（标准 BLE 传感器）。GPS 收不到信号时，速度计照样能用。",
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )

            sensorState.lastError?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(text = error, color = c.danger, fontSize = 12.sp, lineHeight = 17.sp)
            }

            if (sensorState.connectedAddress != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = sensorState.connectedName.orEmpty(),
                    color = c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            if (sensorState.cscReady || sensorState.hrReady) {
                Spacer(Modifier.height(10.dp))
                if (sensorState.cscReady) {
                    SensorRow(
                        "速度",
                        sensorState.speedMps?.let {
                            "${Formatters.speed(it, imperial)} ${Formatters.speedUnit(imperial)}"
                        } ?: "—",
                    )
                    SensorRow("踏频", sensorState.cadenceRpm?.let { "$it rpm" } ?: "—")
                }
                if (sensorState.hrReady) {
                    val heartRate = sensorState.heartRateBpm?.let { "$it bpm" }
                        ?: if (sensorState.heartRateUpdatedAtMs == null) "等待心率数据" else "心率信号中断"
                    SensorRow("心率", heartRate)
                }
            }

            if (found.isNotEmpty() && sensorState.connectedAddress == null) {
                Spacer(Modifier.height(10.dp))
                for (sensor in found) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { manager.connect(sensor.address, sensor.name) }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = sensor.name, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = buildString {
                                    if (sensor.hasCsc) append("速度/踏频 ")
                                    if (sensor.hasHeartRate) append("心率")
                                    if (isEmpty()) append("连接后自动识别服务")
                                },
                                color = c.textSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Text(text = "连接", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "使用 Apple Watch 时，先在兼容应用中启动心率播发，再扫描播发端显示的设备名。找不到时可以显示全部 BLE 设备。",
                color = c.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        includeAll = !includeAll
                        manager.setIncludeAllDevices(includeAll)
                    }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "显示全部 BLE 设备", color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = if (includeAll) "已开启（扫描时生效）" else "关闭",
                    color = if (includeAll) c.accent else c.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.accentSoft)
                        .border(1.dp, c.accent, RoundedCornerShape(10.dp))
                        .clickable {
                            if (manager.hasPermission()) {
                                if (sensorState.scanning) manager.stopScan() else manager.startScan()
                            } else {
                                permissionLauncher.launch(manager.requiredPermissions().toTypedArray())
                            }
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (sensorState.scanning) "停止扫描" else "扫描传感器",
                        color = c.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (sensorState.connectedAddress != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.dangerSoft)
                            .border(1.dp, c.danger, RoundedCornerShape(10.dp))
                            .clickable { manager.disconnect() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "断开", color = c.danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(text = "车轮周长（速度计用）", color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, meters) in WHEEL_PRESETS) {
                    val selected = kotlin.math.abs(wheel - meters) < 0.001
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) c.accent else c.surfaceMuted)
                            .border(1.dp, if (selected) c.accent else c.borderSubtle, shape)
                            .clickable {
                                manager.setWheelCircumference(meters)
                                scope.launch { repository.setWheelCircumference(meters) }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) c.onAccent else c.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorRow(label: String, value: String) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = c.textSecondary, fontSize = 13.sp)
        Text(text = value, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
