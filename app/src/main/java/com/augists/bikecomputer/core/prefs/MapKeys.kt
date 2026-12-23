package com.augists.bikecomputer.core.prefs

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.augists.bikecomputer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only the encrypted user overrides are persisted. Build defaults are empty in release. */
object MapKeys {
    private const val ALIAS = "map-services-v1"
    private const val MODE = "AES/GCM/NoPadding"
    private val valid = Regex("[A-Za-z0-9_-]{8,128}")
    fun accepts(key: String) = key.isEmpty() || valid.matches(key)

    class Overrides(val tiles: String = "", val routing: String = "")
    var saved by mutableStateOf(Overrides())
        private set
    var readFailed by mutableStateOf(false)
        private set
    val tiles get() = saved.tiles.ifBlank { BuildConfig.TIANDITU_TK }
    val routing get() = saved.routing.ifBlank { BuildConfig.AMAP_WEB_KEY }

    private fun file(context: Context) = AtomicFile(context.noBackupFilesDir.resolve("maps.gcm"))
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    fun load(context: Context) {
        val file = file(context)
        if (!file.baseFile.exists()) return
        runCatching {
            val data = file.readFully()
            val cipher = Cipher.getInstance(MODE)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            val values = cipher.doFinal(data, 12, data.size - 12).decodeToString().split('\n')
            saved = Overrides(values[0], values[1])
        }.onFailure { readFailed = true }
    }

    @Synchronized
    fun save(context: Context, values: Overrides) {
        require(accepts(values.tiles) && accepts(values.routing))
        val file = file(context)
        if (values.tiles.isEmpty() && values.routing.isEmpty()) {
            file.delete()
            check(!file.baseFile.exists())
        } else {
            val cipher = Cipher.getInstance(MODE)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val data = cipher.iv + cipher.doFinal((values.tiles + "\n" + values.routing).encodeToByteArray())
            val stream = file.startWrite()
            try {
                stream.write(data)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            check(file.readFully().contentEquals(data))
        }
        saved = values
        readFailed = false
    }

    internal fun result(code: Int, info: String, image: Boolean): String = when {
        code == 429 || info in setOf("10003", "10004", "10010", "10044") -> "额度或调用频率超限"
        info == "10005" -> "当前 IP 不在白名单内"
        info == "10009" -> "请使用 Web 服务类型的密钥"
        code in listOf(401, 403, 418) || info in setOf("10001", "10002", "10007", "10012") -> "密钥无效或缺少权限"
        code !in 200..299 -> "服务暂不可用（HTTP $code）"
        image || info == "10000" -> "连接成功"
        else -> "服务未通过验证，请检查密钥与配额"
    }

    /** Probe a public tile or a fixed query. Never send the rider's location. */
    suspend fun probe(tiles: Boolean, value: String): String = withContext(Dispatchers.IO) {
        if (!valid.matches(value)) return@withContext "请检查密钥格式"
        val url = if (tiles) {
            "https://t0.tianditu.gov.cn/vec_w/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0" +
                "&LAYER=vec&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles&TILEMATRIX=3&TILEROW=3&TILECOL=6&tk=$value"
        } else "https://restapi.amap.com/v5/place/text?keywords=park&page_size=1&key=$value"
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 6000
            conn.readTimeout = 8000
            conn.instanceFollowRedirects = false
            val code = conn.responseCode
            val info = if (!tiles && code == 200) {
                conn.inputStream.bufferedReader().use { JSONObject(it.readText()).optString("infocode") }
            } else ""
            result(code, info, tiles && conn.contentType.orEmpty().startsWith("image/"))
        } catch (_: Exception) {
            "连接失败，请检查网络或服务状态"
        } finally {
            conn.disconnect()
        }
    }
}
