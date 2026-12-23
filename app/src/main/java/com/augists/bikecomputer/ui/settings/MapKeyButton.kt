package com.augists.bikecomputer.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.prefs.MapKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MapKeyButton() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("地图与导航服务 · 前往配置", fontWeight = FontWeight.Bold)
    }
    if (!open) return
    val scope = rememberCoroutineScope()
    var tiles by remember { mutableStateOf(MapKeys.saved.tiles) }
    var routing by remember { mutableStateOf(MapKeys.saved.routing) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!saving) open = false },
        title = { Text("地图与导航服务") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("两项均可留空。密钥在本机加密保存，不参与导出。清空后保存即可移除。")
                if (BuildConfig.DEBUG) Text("开发版留空时使用本机构建配置。")
                KeyField(true, tiles, saving) { tiles = it }
                HorizontalDivider()
                KeyField(false, routing, saving) { routing = it }
                if (MapKeys.readFailed) Text("无法读取旧配置，请重新填写。", color = MaterialTheme.colorScheme.error)
                if (error) Text("保存失败，请重试。", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && MapKeys.accepts(tiles) && MapKeys.accepts(routing),
                onClick = {
                    saving = true
                    val values = MapKeys.Overrides(tiles, routing)
                    scope.launch {
                        error = withContext(Dispatchers.IO) {
                            runCatching { MapKeys.save(context, values) }.isFailure
                        }
                        saving = false
                        if (!error) {
                            open = false
                            Toast.makeText(context, "配置已生效", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            ) { Text("保存并应用") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { open = false }) { Text("取消") } },
    )
}

@Composable
private fun KeyField(tiles: Boolean, value: String, saving: Boolean, onEdit: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val label = if (tiles) "天地图 · 服务端" else "高德 · Web 服务"
    val url = if (tiles) "https://console.tianditu.gov.cn/" else "https://lbs.amap.com/api/webservice/guide/create-project/get-key"
    val fallback = if (tiles) BuildConfig.TIANDITU_TK else BuildConfig.AMAP_WEB_KEY
    val effective = value.ifEmpty { fallback }
    var checking by remember { mutableStateOf(false) }
    var result by remember(value) { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.titleMedium)
    Text(if (tiles) "标准与卫星底图" else "地点搜索、路线规划与偏航重算")
    OutlinedTextField(
        value = value,
        onValueChange = { onEdit(it.trim()) },
        modifier = Modifier.fillMaxWidth(),
        enabled = !saving && !checking,
        label = { Text("API Key") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        isError = !MapKeys.accepts(value),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) { Text(if (visible) "隐藏" else "显示") }
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                .onFailure { Toast.makeText(context, "请安装浏览器后重试", Toast.LENGTH_SHORT).show() }
        }) { Text("申请密钥") }
        TextButton(enabled = !checking && !saving && effective.isNotBlank() && MapKeys.accepts(effective), onClick = {
            checking = true
            scope.launch {
                result = MapKeys.probe(tiles, effective)
                checking = false
            }
        }) { Text(if (checking) "检测中…" else "测试连接") }
        TextButton(enabled = !saving && !checking && value.isNotEmpty(), onClick = { onEdit("") }) { Text("清空") }
    }
    Text(when {
        !MapKeys.accepts(value) -> "请检查密钥格式，勿粘贴整行配置"
        result.isNotEmpty() -> result
        value.isNotEmpty() -> "已填写"
        fallback.isNotBlank() -> "使用开发配置"
        else -> "未配置"
    }, style = MaterialTheme.typography.bodySmall)
}
