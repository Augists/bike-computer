package com.augists.bikecomputer.ui.settings

import androidx.compose.foundation.background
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
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.export.BackupExporter
import com.augists.bikecomputer.ui.theme.Accent
import com.augists.bikecomputer.ui.theme.Danger
import com.augists.bikecomputer.ui.theme.SurfaceDark
import com.augists.bikecomputer.ui.theme.TextPrimary
import com.augists.bikecomputer.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 数据备份卡片。
 *
 * 所有数据只存在这台手机上，所以"自己留个底"是底线：
 * 换手机、清数据、刷机之前，点一下就能把全部 GPX + 汇总表打包分享出去。
 */
@Composable
internal fun BackupCard() {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).rideDao() }
    val rides by dao.observeRides().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    val finishedCount = rides.count { it.finished }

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
            Text(text = "数据备份", color = TextPrimary, fontSize = 15.sp)
            Text(
                text = "共 $finishedCount 条记录",
                color = TextSecondary,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "把所有骑行导出成一个 zip：每条一个 GPX（可直接导入 Strava 等），" +
                "外加一张汇总 CSV（Excel 可打开）。通过系统分享保存到网盘或电脑。",
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                color = if (failed) Danger else Accent,
                fontSize = 12.sp,
            )
        }

        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1A222A))
                .clickable(enabled = !busy && finishedCount > 0) {
                    busy = true
                    message = null
                    failed = false
                    scope.launch {
                        val outcome = runCatching {
                            withContext(Dispatchers.IO) { BackupExporter.build(context, dao) }
                        }
                        busy = false
                        outcome
                            .onSuccess { result ->
                                failed = false
                                message = "已打包 ${result.rideCount} 条记录（${result.pointCount} 个轨迹点）"
                                BackupExporter.share(context, result.file)
                            }
                            .onFailure {
                                failed = true
                                message = "导出失败：${it.message ?: "未知错误"}"
                            }
                    }
                }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when {
                    busy -> "正在打包…"
                    finishedCount == 0 -> "还没有可导出的记录"
                    else -> "导出全部（GPX + CSV）"
                },
                color = if (finishedCount == 0) TextSecondary else Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
