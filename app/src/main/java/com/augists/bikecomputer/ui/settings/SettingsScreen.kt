package com.augists.bikecomputer.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.model.BikeProfile
import com.augists.bikecomputer.core.model.GpsUiState
import com.augists.bikecomputer.core.model.HudField
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.service.RecordingController
import com.augists.bikecomputer.ui.components.BikeIcons
import com.augists.bikecomputer.ui.history.ScreenHeader
import com.augists.bikecomputer.ui.theme.BikeTheme
import com.augists.bikecomputer.ui.theme.LabelStyle
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var showPrivacyDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(title = "设置", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MapKeyButton()
            MigrationButton()
            SettingsGroupTitle("APPEARANCE · 外观与表盘")
            DisplayModeCard(
                nightMode = settings.nightMode,
                onSelect = { night -> scope.launch { repository.setNightMode(night) } },
            )
            HudLayoutCard(
                fields = settings.hudFields,
                compactMode = settings.hudCompactMode,
                onToggleCompact = { compact -> scope.launch { repository.setHudCompactMode(compact) } },
                onUpdateFields = { updated -> scope.launch { repository.setHudFields(updated) } },
                onResetDefault = {
                    scope.launch {
                        repository.setHudFields(HudField.DEFAULTS)
                        repository.setHudCompactMode(false)
                    }
                },
            )

            SettingsGroupTitle("SENSORS & GPS · 定位与外设")
            GpsDiagnosticsCard()
            BackgroundKeepAliveCard()
            BikeGarageCard(
                bikes = settings.bikes,
                activeBikeId = settings.activeBike.id,
                onSelect = { bike ->
                    RecordingController.get(context).sensors.setWheelCircumference(bike.wheelCircumferenceM)
                    scope.launch { repository.selectBike(bike) }
                },
                onSaveBikes = { list, activeId ->
                    val active = list.firstOrNull { it.id == activeId } ?: list.first()
                    RecordingController.get(context).sensors.setWheelCircumference(active.wheelCircumferenceM)
                    scope.launch { repository.saveBikes(list, active.id) }
                },
            )
            SensorCard()

            SettingsGroupTitle("RIDING · 骑行偏好")
            SectionCard {
                SwitchRow(
                    title = "英制单位",
                    subtitle = if (settings.imperialUnits) "英里 / 英尺" else "公里 / 米",
                    checked = settings.imperialUnits,
                    onCheckedChange = { scope.launch { repository.setImperialUnits(it) } },
                )
                HairlineDivider()
                SwitchRow(
                    title = "自动暂停",
                    subtitle = if (settings.imperialUnits) {
                        "速度低于 1.9 mph 自动暂停计时"
                    } else {
                        "速度低于 3 km/h 自动暂停计时"
                    },
                    checked = settings.autoPause,
                    onCheckedChange = { scope.launch { repository.setAutoPause(it) } },
                )
                HairlineDivider()
                SwitchRow(
                    title = "屏幕常亮",
                    subtitle = if (settings.powerSaveMode) {
                        "省电模式已开启，将自动允许息屏以延长续航"
                    } else {
                        "骑行过程中保持屏幕点亮"
                    },
                    checked = settings.keepScreenOn && !settings.powerSaveMode,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            repository.setKeepScreenOn(enabled)
                            if (enabled && settings.powerSaveMode) {
                                repository.setPowerSaveMode(false)
                            }
                        }
                    },
                )
                HairlineDivider()
                SwitchRow(
                    title = "省电模式",
                    subtitle = "允许息屏并将 GPS 采样间隔降为 2 秒，适合长途续航",
                    checked = settings.powerSaveMode,
                    onCheckedChange = { scope.launch { repository.setPowerSaveMode(it) } },
                )
                HairlineDivider()
                SwitchRow(
                    title = "音量键计圈",
                    subtitle = "骑行中按音量键快速计圈，防误触锁屏时也有效",
                    checked = settings.volumeKeyLap,
                    onCheckedChange = { scope.launch { repository.setVolumeKeyLap(it) } },
                )
                HairlineDivider()
                SwitchRow(
                    title = "语音转向与计圈提示",
                    subtitle = "接近转弯或完成计圈时用系统语音播报，无中文引擎时自动静音",
                    checked = settings.voiceCues,
                    onCheckedChange = { scope.launch { repository.setVoiceCues(it) } },
                )
                HairlineDivider()
                SwitchRow(
                    title = "卫星影像底图",
                    subtitle = "地图页默认使用天地图卫星影像，适合林道与乡间小路辨识",
                    checked = settings.satelliteMap,
                    onCheckedChange = { scope.launch { repository.setSatelliteMap(it) } },
                )
            }

            AutoLapCard(
                current = settings.autoLapKm,
                imperial = settings.imperialUnits,
                onSelect = { scope.launch { repository.setAutoLapKm(it) } },
            )

            WeightCard(
                weight = settings.weightKg,
                imperial = settings.imperialUnits,
                onCommit = { scope.launch { repository.setWeight(it) } },
            )

            MaxHeartRateCard(
                maxHr = settings.maxHeartRateBpm,
                onCommit = { scope.launch { repository.setMaxHeartRate(it) } },
            )

            SettingsGroupTitle("DATA & ABOUT · 数据与合规")
            BackupCard()
            AboutComplianceCard(onOpenPrivacy = { showPrivacyDialog = true })
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
    }
}

@Composable
private fun SettingsGroupTitle(text: String) {
    Text(
        text = text,
        color = BikeTheme.colors.textSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
    )
}

/** 昼夜显示模式选择卡片：日间强光纸白 / 夜间护眼琥珀黑。 */
@Composable
private fun DisplayModeCard(
    nightMode: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val c = BikeTheme.colors
    SectionCard(strongBorder = true) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "DISPLAY THEME",
                color = c.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(text = "表盘显示模式", color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (nightMode) {
                    "当前为夜间琥珀模式：深黑底 + 低刺激琥珀色，保留夜骑暗视力"
                } else {
                    "当前为日间高对比模式：强光与墨水屏均清晰锐利"
                },
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeOptionTile(
                    label = "日间强光",
                    selected = !nightMode,
                    onClick = { onSelect(false) },
                    modifier = Modifier.weight(1f),
                ) { color -> BikeIcons.Sun(color = color, size = 18.dp) }
                ThemeOptionTile(
                    label = "夜间琥珀",
                    selected = nightMode,
                    onClick = { onSelect(true) },
                    modifier = Modifier.weight(1f),
                ) { color -> BikeIcons.Moon(color = color, size = 18.dp) }
            }
        }
    }
}

@Composable
private fun ThemeOptionTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val fg = if (selected) c.onAccent else c.textPrimary
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(if (selected) c.accent else c.surfaceMuted)
            .border(1.5.dp, if (selected) c.accent else c.borderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(fg)
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 主表盘字段可视化编辑器：支持 4 格标准 / 2 格超大字切换，点任意槽位替换指标。 */
@Composable
private fun HudLayoutCard(
    fields: List<HudField>,
    compactMode: Boolean,
    onToggleCompact: (Boolean) -> Unit,
    onUpdateFields: (List<HudField>) -> Unit,
    onResetDefault: () -> Unit,
) {
    val c = BikeTheme.colors
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    val normalized = if (fields.size >= 4) fields else HudField.DEFAULTS
    val isCustomized = normalized != HudField.DEFAULTS || compactMode

    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "主表盘字段定制", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "点击任意格子可自由替换为 15 项骑行指标之一",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                if (isCustomized) {
                    Text(
                        text = "恢复默认",
                        color = c.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onResetDefault)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayoutModeChip(
                    label = "4 格标准",
                    selected = !compactMode,
                    onClick = { onToggleCompact(false) },
                    modifier = Modifier.weight(1f),
                )
                LayoutModeChip(
                    label = "2 格超大字",
                    selected = compactMode,
                    onClick = { onToggleCompact(true) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))

            // 瑞士风格迷你表盘预览框
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surfaceSubtle)
                    .border(1.5.dp, c.borderStrong, RoundedCornerShape(12.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("实时速度（固定主显）", color = c.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("25.9", color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderStrong))
                Row(modifier = Modifier.fillMaxWidth()) {
                    HudSlotPreviewTile(
                        slotIndex = 0,
                        field = normalized[0],
                        onClick = { editingSlot = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.width(1.dp).height(56.dp).background(c.borderSubtle))
                    HudSlotPreviewTile(
                        slotIndex = 1,
                        field = normalized[1],
                        onClick = { editingSlot = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!compactMode) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        HudSlotPreviewTile(
                            slotIndex = 2,
                            field = normalized[2],
                            onClick = { editingSlot = 2 },
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(56.dp).background(c.borderSubtle))
                        HudSlotPreviewTile(
                            slotIndex = 3,
                            field = normalized[3],
                            onClick = { editingSlot = 3 },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    editingSlot?.let { slot ->
        val currentField = normalized[slot]
        AlertDialog(
            onDismissRequest = { editingSlot = null },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("选择槽位 ${slot + 1} 显示指标", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HudField.entries.forEach { candidate ->
                        val selected = candidate == currentField
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (selected) c.accentSoft else c.surfaceSubtle)
                                .border(1.dp, if (selected) c.accent else c.borderSubtle, shape)
                                .clickable {
                                    val next = normalized.toMutableList()
                                    next[slot] = candidate
                                    onUpdateFields(next)
                                    editingSlot = null
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = candidate.label,
                                color = if (selected) c.accent else c.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            )
                            if (selected) {
                                Text("当前", color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { editingSlot = null }) {
                    Text("取消", color = c.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun LayoutModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) c.accent else c.surfaceMuted)
            .border(1.dp, if (selected) c.accent else c.borderSubtle, shape)
            .clickable(onClick = onClick)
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

@Composable
private fun HudSlotPreviewTile(
    slotIndex: Int,
    field: HudField,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BikeTheme.colors
    Column(
        modifier = modifier
            .height(56.dp)
            .background(c.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "槽位 ${slotIndex + 1}",
                color = c.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "更换",
                color = c.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = field.label,
            color = c.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
internal fun SectionCard(
    strongBorder: Boolean = false,
    content: @Composable () -> Unit,
) {
    val c = BikeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(
                width = if (strongBorder) 1.5.dp else 1.dp,
                color = if (strongBorder) c.borderStrong else c.borderSubtle,
                shape = shape,
            ),
    ) {
        content()
    }
}

@Composable
private fun HairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(BikeTheme.colors.borderSubtle),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onAccent,
                checkedTrackColor = c.accent,
                uncheckedThumbColor = c.textSecondary,
                uncheckedTrackColor = c.surfaceMuted,
                uncheckedBorderColor = c.borderSubtle,
            ),
        )
    }
}

@Composable
private fun AutoLapCard(current: Int, imperial: Boolean, onSelect: (Int) -> Unit) {
    val c = BikeTheme.colors
    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "自动计圈", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "每骑到这个距离自动切分一圈",
                color = c.textSecondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 1, 2, 5, 10).forEach { km ->
                    val selected = current == km
                    val shape = RoundedCornerShape(10.dp)
                    val label = when {
                        km == 0 -> "关闭"
                        imperial -> String.format(Locale.US, "%.1fmi", km * 0.621371)
                        else -> "${km}km"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) c.accent else c.surfaceMuted)
                            .border(1.dp, if (selected) c.accent else c.borderSubtle, shape)
                            .clickable { onSelect(km) }
                            .padding(vertical = 10.dp),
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
private fun WeightCard(weight: Double, imperial: Boolean, onCommit: (Double) -> Unit) {
    val c = BikeTheme.colors
    var sliderValue by remember(weight) { mutableFloatStateOf(weight.toFloat()) }
    val displayWeight = if (imperial) {
        "${(sliderValue * 2.20462f).toInt()} lb"
    } else {
        "${sliderValue.toInt()} kg"
    }
    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "体重", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = displayWeight,
                    color = c.accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "用于估算卡路里",
                color = c.textSecondary,
                fontSize = 12.sp,
            )
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onCommit(sliderValue.toDouble()) },
                valueRange = 40f..120f,
                colors = SliderDefaults.colors(
                    thumbColor = c.accent,
                    activeTrackColor = c.accent,
                    inactiveTrackColor = c.borderSubtle,
                ),
            )
        }
    }
}

@Composable
private fun MaxHeartRateCard(maxHr: Int, onCommit: (Int) -> Unit) {
    val c = BikeTheme.colors
    var sliderValue by remember(maxHr) { mutableFloatStateOf(maxHr.toFloat()) }
    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "最大心率", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "${sliderValue.toInt()} bpm",
                    color = c.danger,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "用于详情页心率 5 区间划分（常用参考：220 − 年龄）",
                color = c.textSecondary,
                fontSize = 12.sp,
            )
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onCommit(sliderValue.toInt()) },
                valueRange = 140f..210f,
                colors = SliderDefaults.colors(
                    thumbColor = c.danger,
                    activeTrackColor = c.danger,
                    inactiveTrackColor = c.borderSubtle,
                ),
            )
        }
    }
}

/** 多车管理车库卡：切换当前骑行车辆自动同步轮周长，并支持新增/删除自定义车辆。 */
@Composable
private fun BikeGarageCard(
    bikes: List<BikeProfile>,
    activeBikeId: String,
    onSelect: (BikeProfile) -> Unit,
    onSaveBikes: (List<BikeProfile>, String) -> Unit,
) {
    val c = BikeTheme.colors
    var showAddDialog by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var tireInput by remember { mutableStateOf("700×28c") }
    var mmInput by remember { mutableStateOf("2136") }

    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "我的车库", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "切换车辆自动同步 BLE 速度计车轮周长",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.accentSoft)
                        .border(1.dp, c.accent, RoundedCornerShape(8.dp))
                        .clickable {
                            nameInput = ""
                            tireInput = "700×28c"
                            mmInput = "2136"
                            showAddDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(text = "+ 添加", color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                bikes.forEach { bike ->
                    val selected = bike.id == activeBikeId
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (selected) c.accentSoft else c.surfaceSubtle)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) c.accent else c.borderSubtle,
                                shape = shape,
                            )
                            .clickable { onSelect(bike) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = bike.name,
                                    color = if (selected) c.accent else c.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                if (selected) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(c.accent)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = "使用中",
                                            color = c.onAccent,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${bike.tireLabel} · 轮周长 ${bike.wheelMm} mm",
                                color = c.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (bikes.size > 1 && !selected) {
                            Text(
                                text = "删除",
                                color = c.danger,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        val next = bikes.filterNot { it.id == bike.id }
                                        onSaveBikes(next, activeBikeId)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val mmVal = mmInput.trim().toIntOrNull()
        val valid = nameInput.isNotBlank() && mmVal != null && mmVal in 1000..3000
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("添加单车档案", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text("车辆名称（如：小布折叠 / 爬坡车）") },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.borderSubtle,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            cursorColor = c.accent,
                        ),
                    )
                    OutlinedTextField(
                        value = tireInput,
                        onValueChange = { tireInput = it },
                        singleLine = true,
                        label = { Text("外胎规格（如：700×28c / 20×1.5）") },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.borderSubtle,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            cursorColor = c.accent,
                        ),
                    )
                    OutlinedTextField(
                        value = mmInput,
                        onValueChange = { mmInput = it.filter { ch -> ch.isDigit() }.take(4) },
                        singleLine = true,
                        label = { Text("车轮周长 mm（1000~3000）") },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.borderSubtle,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            cursorColor = c.accent,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        val circM = (mmVal ?: 2096) / 1000.0
                        val created = BikeProfile(
                            id = "bike_${System.currentTimeMillis()}",
                            name = nameInput.trim(),
                            tireLabel = tireInput.trim().ifBlank { "${mmVal}mm" },
                            wheelCircumferenceM = circM,
                        )
                        onSaveBikes(bikes + created, created.id)
                        showAddDialog = false
                    },
                ) {
                    Text(
                        text = "保存并使用",
                        color = if (valid) c.accent else c.textDisabled,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("取消", color = c.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun GpsDiagnosticsCard() {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val controller = remember { RecordingController.get(context) }
    val state by controller.state.collectAsStateWithLifecycle()
    val gps = state.gps

    val token = remember { Any() }
    DisposableEffect(Unit) {
        controller.beginLocationPreview(token)
        onDispose { controller.endLocationPreview(token) }
    }

    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "定位诊断", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = gps.label,
                    color = when (gps.state) {
                        GpsUiState.FIXED -> c.success
                        GpsUiState.NO_PERMISSION, GpsUiState.LOCATION_DISABLED -> c.danger
                        else -> c.warning
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(10.dp))

            DiagnosticRow("可见卫星", if (gps.satellites > 0) "${gps.satellites} 颗" else "—")
            DiagnosticRow("参与定位", "${gps.usedInFix} 颗", highlight = gps.usedInFix > 0)
            DiagnosticRow(
                "最强信号",
                if (gps.bestCn0DbHz > 0f) String.format(Locale.US, "%.1f dB-Hz", gps.bestCn0DbHz) else "无信号",
                highlight = gps.bestCn0DbHz >= 20f,
            )
            if (gps.bestAccuracyM > 0f) {
                DiagnosticRow("定位精度", String.format(Locale.US, "±%.0f 米", gps.bestAccuracyM))
            }
            DiagnosticRow(
                label = "气压计海拔",
                value = when {
                    !state.barometerAvailable -> "无硬件气压计（使用 GPS）"
                    state.pressureHpa != null && state.barometerCalibrated ->
                        String.format(Locale.US, "%.1f hPa · 已融合校准", state.pressureHpa)
                    state.pressureHpa != null ->
                        String.format(Locale.US, "%.1f hPa · 等待 GPS 基准", state.pressureHpa)
                    else -> "支持（骑行中自动融合）"
                },
                highlight = state.barometerAvailable,
            )

            if ((gps.state == GpsUiState.SEARCHING || gps.state == GpsUiState.COARSE) &&
                gps.satellites > 0 && gps.bestCn0DbHz <= 0f
            ) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "能看到卫星但收不到任何信号：多是在室内/车内，或被金属挡住。" +
                        "到室外空旷处再试；室外也这样说明这台机器的 GPS 天线有问题。" +
                        if (gps.state == GpsUiState.COARSE) "当前位置来自基站/Wi-Fi 融合定位。" else "",
                    color = c.warning,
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
                        .background(c.accentSoft)
                        .border(1.dp, c.accent, RoundedCornerShape(10.dp))
                        .clickable { controller.restartLocation() }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "重新定位", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surfaceMuted)
                        .border(1.dp, c.borderSubtle, RoundedCornerShape(10.dp))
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
                    Text(text = "系统定位设置", color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String, highlight: Boolean = false) {
    val c = BikeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = c.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
            text = value,
            color = if (highlight) c.success else c.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            style = LabelStyle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * 后台保活与电池优化状态检查：国内 ROM 息屏长途骑行最怕系统杀后台，
 * 一眼看到是否已豁免电池优化，并提供一键跳转系统设置。
 */
@Composable
private fun BackgroundKeepAliveCard() {
    val c = BikeTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkIgnoring(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }

    var ignoring by remember { mutableStateOf(checkIgnoring()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) ignoring = checkIgnoring()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "后台保活", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = if (ignoring) "已允许无限制后台" else "可能被系统省电杀后台",
                    color = if (ignoring) c.success else c.warning,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (ignoring) {
                    "已加入电池优化白名单，息屏或切后台长途骑行记录更稳定。"
                } else {
                    "建议在系统电池设置中将「码表」设为不优化 / 无限制，防止息屏几十分钟后断记轨迹。"
                },
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (ignoring) c.surfaceMuted else c.accentSoft)
                    .border(1.dp, if (ignoring) c.borderSubtle else c.accent, RoundedCornerShape(10.dp))
                    .clickable {
                        val opened = runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            )
                        }.isSuccess
                        if (!opened) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    ),
                                )
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (ignoring) "查看系统电池设置" else "去关闭电池优化",
                    color = if (ignoring) c.textPrimary else c.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** 关于与上架合规信息卡片：版本号、本地隐私承诺、地图审图号与数据署名、隐私与权限正文入口。 */
@Composable
private fun AboutComplianceCard(onOpenPrivacy: () -> Unit) {
    val c = BikeTheme.colors
    SectionCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "关于与合规", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    color = c.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = LabelStyle.copy(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "纯本地离线骑行码表：无账号、无广告、无行为追踪，所有骑行轨迹与统计均仅保存在本机。",
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.borderSubtle))
            Spacer(Modifier.height(10.dp))
            Text(
                text = "地图与路径数据署名",
                color = c.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "• 底图瓦片：国家地理信息公共服务平台「天地图」\n" +
                    "  审图号：GS(2024)0650号 · 仅在查看在线地图时加载\n" +
                    "• 骑行规划：高德地图 Web 服务（仅在主动搜索目的地或偏航重算时请求）",
                color = c.textSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.surfaceMuted)
                    .border(1.dp, c.borderSubtle, RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenPrivacy)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "查看隐私政策与权限说明",
                    color = c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    val c = BikeTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text("隐私政策与权限说明", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrivacySection(
                    title = "1. 数据存储原则",
                    body = "本应用不设账号体系、不接入广告与统计埋点 SDK。你的骑行轨迹、分段、路线与个人参数全部保存在设备本地数据库，卸载或手动删除即可彻底清除。",
                )
                PrivacySection(
                    title = "2. 所需权限与触发时机",
                    body = "• 精确/粗略位置：用于记录骑行轨迹、速度、海拔与路线偏航检测，仅在首页预检和骑行记录期间使用。\n" +
                        "• 定位前台服务与通知：用于在息屏或切后台时持续稳定记录骑行，并在通知栏展示实时进度与暂停/计圈控制。\n" +
                        "• 蓝牙（附近设备）：仅当你主动在设置中扫描并连接 BLE 心率带、速度/踏频计或广播心率手表时申请。\n" +
                        "• 网络访问：仅用于加载天地图在线底图以及主动发起目的地搜索/骑行路径规划；完全断网时记录、历史与路线跟随均照常工作。",
                )
                PrivacySection(
                    title = "3. 第三方服务接口",
                    body = "在线查看地图时会向天地图服务器请求当前视野瓦片；主动搜索目的地或开启偏航重算时会向高德 Web 服务发送起终点经纬度与关键词，请求会携带相应服务的 API Key。测试连接使用固定样例，不发送当前位置。用户填写的密钥在本机加密保存，不随骑行导出。",
                )
                PrivacySection(
                    title = "4. 数据导出与删除",
                    body = "你可随时在骑行详情页导出单条 GPX / TCX 或分享海报，也可在设置页一键打包导出全部记录为 ZIP 备份；单条记录与导入路线均支持在应用内随时永久删除。",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("我知道了", color = c.accent, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun PrivacySection(title: String, body: String) {
    val c = BikeTheme.colors
    Column {
        Text(text = title, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(3.dp))
        Text(text = body, color = c.textSecondary, fontSize = 12.sp, lineHeight = 18.sp)
    }
}
