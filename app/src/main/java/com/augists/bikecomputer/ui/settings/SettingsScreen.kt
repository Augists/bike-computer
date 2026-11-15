package com.augists.bikecomputer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.model.GpsUiState
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Amber
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.LabelStyle
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "设置", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            GpsDiagnosticsCard()
            Spacer(Modifier.height(16.dp))
            SensorCard()
            Spacer(Modifier.height(16.dp))
            BackupCard()
            Spacer(Modifier.height(16.dp))

            SectionCard {
                SwitchRow(
                    title = "英制单位",
                    subtitle = if (settings.imperialUnits) "英里 / 英尺" else "公里 / 米",
                    checked = settings.imperialUnits,
                    onCheckedChange = { scope.launch { repository.setImperialUnits(it) } },
                )
                Divider()
                SwitchRow(
                    title = "自动暂停",
                    subtitle = "速度低于 3 km/h 自动暂停计时",
                    checked = settings.autoPause,
                    onCheckedChange = { scope.launch { repository.setAutoPause(it) } },
                )
                Divider()
                SwitchRow(
                    title = "屏幕常亮",
                    subtitle = "骑行过程中保持屏幕点亮",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { scope.launch { repository.setKeepScreenOn(it) } },
                )
                Divider()
                SwitchRow(
                    title = "语音转向提示",
                    subtitle = "接近转弯时用系统语音播报，无中文引擎时自动静音",
                    checked = settings.voiceCues,
                    onCheckedChange = { scope.launch { repository.setVoiceCues(it) } },
                )
            }

            Spacer(Modifier.height(16.dp))
            AutoLapCard(
                current = settings.autoLapKm,
                onSelect = { scope.launch { repository.setAutoLapKm(it) } },
            )

            Spacer(Modifier.height(16.dp))
            WeightCard(
                weight = settings.weightKg,
                onCommit = { scope.launch { repository.setWeight(it) } },
            )


            Spacer(Modifier.height(16.dp))
            SectionCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "关于", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "版本 ${BuildConfig.VERSION_NAME}",
                        color = TextSecondary,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "所有骑行数据只保存在本机，不上传、不联网、不需要账号。",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark),
    ) {
        content()
    }
}

@Composable
private fun Divider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color(0x14FFFFFF)),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = TextPrimary, fontSize = 15.sp)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF00121A),
                checkedTrackColor = Accent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color(0xFF2A3640),
            ),
        )
    }
}

@Composable
private fun AutoLapCard(current: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .padding(16.dp),
    ) {
        Text(text = "自动计圈", color = TextPrimary, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "每骑到这个距离自动切分一圈",
            color = TextSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 1, 2, 5, 10).forEach { km ->
                val selected = current == km
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) Accent.copy(alpha = 0.18f) else Color(0xFF1A222A),
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) Accent else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelect(km) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (km == 0) "关闭" else "${km}km",
                        color = if (selected) Accent else TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeightCard(weight: Double, onCommit: (Double) -> Unit) {
    var sliderValue by remember(weight) { mutableFloatStateOf(weight.toFloat()) }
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
            Text(text = "体重", color = TextPrimary, fontSize = 15.sp)
            Text(
                text = "${sliderValue.toInt()} kg",
                color = Accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "用于估算卡路里",
            color = TextSecondary,
            fontSize = 12.sp,
        )
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = { onCommit(sliderValue.toDouble()) },
            valueRange = 40f..120f,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = Color(0xFF2A3640),
            ),
        )
    }
}

@Suppress("unused")
private val PreviewStyle = LabelStyle

/**
 * 定位诊断卡片。
 *
 * "定位不准/收不到"是最常见的问题，但用户只能看到一句"正在搜星"。
 * 这里把真实数据摆出来（卫星数、信噪比、精度），用户自己就能判断
 * 是"再等等"还是"这台机器收不到信号"。
 */
@Composable
private fun GpsDiagnosticsCard() {
    val context = LocalContext.current
    val controller = remember { RecordingController.get(context) }
    val state by controller.state.collectAsStateWithLifecycle()
    val gps = state.gps

    // 打开设置页时也保持定位在跑，否则看到的永远是"搜星中"
    val token = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(token)
        onDispose { controller.endLocationPreview(token) }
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
            Text(text = "定位诊断", color = TextPrimary, fontSize = 15.sp)
            Text(
                text = gps.label,
                color = when (gps.state) {
                    GpsUiState.FIXED -> Accent
                    GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED -> Danger
                    else -> TextSecondary
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(10.dp))

        DiagnosticRow("可见卫星", if (gps.satellites > 0) "${gps.satellites} 颗" else "—")
        DiagnosticRow(
            "参与定位",
            "${gps.usedInFix} 颗",
            highlight = gps.usedInFix > 0,
        )
        DiagnosticRow(
            "最强信号",
            if (gps.bestCn0DbHz > 0f) {
                String.format(java.util.Locale.US, "%.1f dB-Hz", gps.bestCn0DbHz)
            } else {
                "无信号"
            },
            highlight = gps.bestCn0DbHz >= 20f,
        )
        if (gps.bestAccuracyM > 0f) {
            DiagnosticRow(
                "定位精度",
                String.format(java.util.Locale.US, "±%.0f 米", gps.bestAccuracyM),
            )
        }

        if ((gps.state == GpsUiState.SEARCHING || gps.state == GpsUiState.COARSE) &&
            gps.satellites > 0 && gps.bestCn0DbHz <= 0f
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "能看到卫星但收不到任何信号：多是在室内/车内，或被金属挡住。" +
                    "到室外空旷处再试；室外也这样说明这台机器的 GPS 天线有问题。" +
                    if (gps.state == GpsUiState.COARSE) "当前位置来自基站/Wi-Fi 融合定位。" else "",
                color = Amber,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A222A))
                    .clickable { controller.restartLocation() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "重新定位", color = Accent, fontSize = 13.sp)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A222A))
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                            )
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "系统定位设置", color = TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = TextSecondary, fontSize = 13.sp)
        Text(
            text = value,
            color = if (highlight) Accent else TextPrimary,
            fontSize = 13.sp,
        )
    }
}
