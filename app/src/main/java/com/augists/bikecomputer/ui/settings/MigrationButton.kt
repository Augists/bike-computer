package com.augists.bikecomputer.ui.settings

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.augists.bikecomputer.BuildConfig
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RideTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MigrationButton() {
    if (BuildConfig.DEBUG) return
    val context = LocalContext.current
    val available = remember { context.packageManager.resolveContentProvider(RideTransfer.AUTHORITY, 0)
        ?.packageName == "com.augists.bikecomputer.debug" }
    if (!available) return
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { confirm = true }) {
        Text(if (busy) "正在迁移…" else "从开发版迁移历史")
    }
    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.onSurface)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("复制开发版数据？") },
        text = { Text("仅限正式版暂无记录和路线时使用。请先结束开发版骑行。复制骑行、轨迹、计圈和路线，保留原数据。设置和密钥需重新填写。") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                busy = true
                message = ""
                scope.launch {
                    message = withContext(Dispatchers.IO) {
                        try {
                            val db = AppDatabase.get(context)
                            if (db.openHelper.readableDatabase.query(
                                    "SELECT EXISTS(SELECT 1 FROM rides) OR EXISTS(SELECT 1 FROM routes)",
                                ).use { it.moveToFirst() && it.getInt(0) != 0 }
                            ) return@withContext "正式版已有骑行或路线，未覆盖任何数据。"
                            val uri = Uri.parse("content://${RideTransfer.AUTHORITY}/history")
                            val counts = requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                RideTransfer.read(db, it)
                            }
                            "已迁移 ${counts[0]} 次骑行、${counts[1]} 个轨迹点、${counts[2]} 圈、${counts[3]} 条路线"
                        } catch (_: Exception) {
                            "未迁移。请确认正式版没有记录和路线，且开发版没有未结束的骑行。"
                        }
                    }
                    busy = false
                }
            }) { Text("开始迁移") }
        },
    )
}
