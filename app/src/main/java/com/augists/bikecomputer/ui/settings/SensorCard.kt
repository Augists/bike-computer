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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.core.ble.CscCalculator
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.util.Locale

/** 常见轮胎周长（米），选一个就行，不用自己量 */
private val WHEEL_PRESETS = listOf(
    "700x25" to 2.096,
    "700x28" to 2.136,
    "26x1.95" to 2.050,
    "29x2.3" to 2.330,
)

/**
 * BLE 传感器卡片：扫描 / 连接 / 断开，外加车轮周长。
 *
 * 这块在 GPS 收不到信号时特别重要：轮速计照样能给速度和距离，
 * 不至于"白骑一趟"。
 */
@Composable
internal fun SensorCard() {
    val context = LocalContext.current
    val controller = remember { RecordingController.get(context) }
    val manager = remember { controller.sensors }
    val rideState by controller.state.collectAsStateWithLifecycle()
    val found by manager.found.collectAsStateWithLifecycle()
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val sensorState = rideState.sensors

    var wheel by remember { mutableStateOf(CscCalculator.DEFAULT_WHEEL_CIRCUMFERENCE_M) }
    var includeAll by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        if (manager.hasPermission()) manager.startScan()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "传感器", color = TextPrimary, fontSize = 15.sp)
            Text(
                text = when {
                    !sensorState.supported -> "不支持 BLE"
                    sensorState.connected -> sensorState.connectedName ?: "已连接"
                    sensorState.scanning -> "扫描中…"
                    else -> "未连接"
                },
                color = if (sensorState.connected) Accent else TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "速度/踏频、心率（标准 BLE 传感器）。GPS 收不到信号时，速度计照样能用。",
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        sensorState.lastError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                color = Danger,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }

        if (sensorState.connected) {
            Spacer(Modifier.height(10.dp))
            SensorRow(
                "速度",
                sensorState.speedMps?.let { String.format(Locale.US, "%.1f km/h", it * 3.6) } ?: "—",
            )
            SensorRow("踏频", sensorState.cadenceRpm?.let { "$it rpm" } ?: "—")
            SensorRow("心率", sensorState.heartRateBpm?.let { "$it bpm" } ?: "—")
            // 连上了但没数据：心率设备大多需要"开始运动"才会推数据
            if (sensorState.hrReady && sensorState.heartRateBpm == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "已连上心率服务，正在等待数据。Apple Watch / 心率带通常要" +
                        "先开始运动（手表：体能训练）才会开始广播。",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }

        if (found.isNotEmpty() && !sensorState.connected) {
            Spacer(Modifier.height(10.dp))
            for (sensor in found) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            manager.connect(sensor.address, sensor.name)
                            scope.launch { repository.setSensor(sensor.address, sensor.name) }
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = sensor.name, color = TextPrimary, fontSize = 14.sp)
                        Text(
                            text = buildString {
                                if (sensor.hasCsc) append("速度/踏频 ")
                                if (sensor.hasHeartRate) append("心率")
                                if (isEmpty()) append("连接后自动识别服务")
                            },
                            color = TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Text(text = "连接", color = Accent, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        // Apple Watch 的心率广播只在体能训练期间存在，而且广播包里不一定带服务 UUID，
        // 这里给一句明确的操作说明，省得用户以为连不上
        Text(
            text = "Apple Watch：先在手表上开始「体能训练」，并在 iPhone 的 Watch App → " +
                "体能训练 → 打开「广播心率」，再回来扫描。",
            color = TextSecondary.copy(alpha = 0.85f),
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
            Text(
                text = "显示全部 BLE 设备",
                color = TextSecondary,
                fontSize = 12.sp,
            )
            Text(
                text = if (includeAll) "已开启（扫描时生效）" else "关闭",
                color = if (includeAll) Accent else TextSecondary,
                fontSize = 12.sp,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A222A))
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
                    color = Accent,
                    fontSize = 13.sp,
                )
            }
            if (sensorState.connected) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1A222A))
                        .clickable { manager.disconnect() }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "断开", color = Danger, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(text = "车轮周长（速度计用）", color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, meters) in WHEEL_PRESETS) {
                val selected = kotlin.math.abs(wheel - meters) < 0.001
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Accent.copy(alpha = 0.18f) else Color(0xFF1A222A))
                        .border(
                            width = 1.dp,
                            color = if (selected) Accent else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            wheel = meters
                            manager.setWheelCircumference(meters)
                            scope.launch { repository.setWheelCircumference(meters) }
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (selected) Accent else TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SensorRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = TextSecondary, fontSize = 13.sp)
        Text(text = value, color = TextPrimary, fontSize = 13.sp)
    }
}
