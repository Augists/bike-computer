package com.augists.bikecomputer.core.route

import android.content.Context
import android.net.Uri
import com.augists.bikecomputer.core.data.RideDao
import com.augists.bikecomputer.core.data.RouteEntity
import com.augists.bikecomputer.core.format.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

sealed class RouteImportResult {
    abstract fun message(): String

    data class Success(
        val id: String,
        val name: String,
        val distanceM: Double,
    ) : RouteImportResult() {
        override fun message(): String = "已导入：$name（${Formatters.distance(distanceM)} km）"
    }

    data class Failure(val reason: String) : RouteImportResult() {
        override fun message(): String = reason
    }
}

/**
 * GPX 导入：读文件 → 解析 → 校验 → 落库。
 *
 * 从 Compose 里抽出来的原因有两个：
 *  1. 能写 instrumented 测试，真机上验证 content URI 读取这一段
 *  2. 以后加"从分享意图导入"时可以直接复用
 */
object RouteImporter {

    private const val MAX_BYTES = 20 * 1024 * 1024
    private const val MIN_DISTANCE_M = 10.0

    suspend fun importFromUri(context: Context, dao: RideDao, uri: Uri): RouteImportResult =
        withContext(Dispatchers.IO) {
            val bytes = try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (e: Exception) {
                return@withContext RouteImportResult.Failure("读取文件失败：${e.message}")
            } ?: return@withContext RouteImportResult.Failure("读不到文件内容")

            android.util.Log.d(
                "BikeImport",
                "uri=$uri bytes=${bytes.size} head=${String(bytes.take(48).toByteArray(), Charsets.UTF_8).replace("\n", "\\n")}",
            )

            importBytes(dao, bytes)
        }

    suspend fun importBytes(dao: RideDao, bytes: ByteArray): RouteImportResult =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty()) return@withContext RouteImportResult.Failure("文件是空的")
            if (bytes.size > MAX_BYTES) {
                return@withContext RouteImportResult.Failure("文件太大（超过 20 MB）")
            }

            val route = runCatching { GpxParser.parseBytes(bytes) }.getOrNull()
                ?: return@withContext RouteImportResult.Failure("不是有效的 GPX（至少需要 2 个点）")
            saveRoute(dao, route)
        }

    /** 把一条已经构建好的路线落库（导航规划出来的路线也走这里）。 */
    suspend fun saveRoute(dao: RideDao, route: Route): RouteImportResult =
        withContext(Dispatchers.IO) {
            if (route.points.size < 2) {
                return@withContext RouteImportResult.Failure("路线点太少")
            }
            if (route.totalDistanceM < MIN_DISTANCE_M) {
                return@withContext RouteImportResult.Failure("路线太短了")
            }
            val id = UUID.randomUUID().toString()
            dao.upsertRoute(
                RouteEntity(
                    id = id,
                    name = route.name,
                    totalDistanceM = route.totalDistanceM,
                    totalAscentM = route.totalAscentM,
                    createdAtMs = System.currentTimeMillis(),
                    pointsBlob = RouteCodec.encode(route.points),
                ),
            )
            RouteImportResult.Success(id, route.name, route.totalDistanceM)
        }
}
