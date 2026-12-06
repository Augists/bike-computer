package com.augists.bikecomputer.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val weightKg: Double = 70.0,
    val autoPause: Boolean = true,
    val imperialUnits: Boolean = false,
    val keepScreenOn: Boolean = true,
    /** 自动计圈：每多少公里切一圈，0 表示关闭 */
    val autoLapKm: Int = 0,
    /** 转向语音播报 */
    val voiceCues: Boolean = true,
    /** 车轮周长（米），速度传感器用它把圈速换算成车速 */
    val wheelCircumferenceM: Double = 2.096,
    /** 上次连接的传感器地址，方便自动重连 */
    val sensorAddress: String = "",
    val sensorName: String = "",
    /** 夜间模式：深黑底 + 低刺激琥珀色，保留暗视力 */
    val nightMode: Boolean = false,
    /** 骑行中按机身音量键快速计圈（戴手套/锁屏时同样有效） */
    val volumeKeyLap: Boolean = true,
    /** 省电模式：允许息屏并降低 GPS 采样频率至 2 秒，适合长途续航 */
    val powerSaveMode: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        AppSettings(
            weightKg = prefs[KEY_WEIGHT] ?: 70.0,
            autoPause = prefs[KEY_AUTO_PAUSE] ?: true,
            imperialUnits = prefs[KEY_IMPERIAL] ?: false,
            keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: true,
            autoLapKm = prefs[KEY_AUTO_LAP_KM] ?: 0,
            voiceCues = prefs[KEY_VOICE_CUES] ?: true,
            wheelCircumferenceM = prefs[KEY_WHEEL_CIRC] ?: 2.096,
            sensorAddress = prefs[KEY_SENSOR_ADDRESS] ?: "",
            sensorName = prefs[KEY_SENSOR_NAME] ?: "",
            nightMode = prefs[KEY_NIGHT_MODE] ?: false,
            volumeKeyLap = prefs[KEY_VOLUME_KEY_LAP] ?: true,
            powerSaveMode = prefs[KEY_POWER_SAVE] ?: false,
        )
    }

    suspend fun setWeight(kg: Double) {
        context.settingsStore.edit { it[KEY_WEIGHT] = kg.coerceIn(30.0, 200.0) }
    }

    suspend fun setAutoPause(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_AUTO_PAUSE] = enabled }
    }

    suspend fun setImperialUnits(imperial: Boolean) {
        context.settingsStore.edit { it[KEY_IMPERIAL] = imperial }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setAutoLapKm(km: Int) {
        context.settingsStore.edit { it[KEY_AUTO_LAP_KM] = km.coerceIn(0, 20) }
    }

    suspend fun setVoiceCues(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_VOICE_CUES] = enabled }
    }

    suspend fun setWheelCircumference(meters: Double) {
        context.settingsStore.edit { it[KEY_WHEEL_CIRC] = meters.coerceIn(1.0, 3.0) }
    }

    suspend fun setSensor(address: String, name: String) {
        context.settingsStore.edit {
            it[KEY_SENSOR_ADDRESS] = address
            it[KEY_SENSOR_NAME] = name
        }
    }

    suspend fun setNightMode(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_NIGHT_MODE] = enabled }
    }

    suspend fun setVolumeKeyLap(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_VOLUME_KEY_LAP] = enabled }
    }

    suspend fun setPowerSaveMode(enabled: Boolean) {
        context.settingsStore.edit { it[KEY_POWER_SAVE] = enabled }
    }

    private companion object {
        val KEY_WEIGHT = doublePreferencesKey("weight_kg")
        val KEY_AUTO_PAUSE = booleanPreferencesKey("auto_pause")
        val KEY_IMPERIAL = booleanPreferencesKey("imperial_units")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_AUTO_LAP_KM = intPreferencesKey("auto_lap_km")
        val KEY_VOICE_CUES = booleanPreferencesKey("voice_cues")
        val KEY_WHEEL_CIRC = doublePreferencesKey("wheel_circumference_m")
        val KEY_SENSOR_ADDRESS = stringPreferencesKey("sensor_address")
        val KEY_SENSOR_NAME = stringPreferencesKey("sensor_name")
        val KEY_NIGHT_MODE = booleanPreferencesKey("night_mode")
        val KEY_VOLUME_KEY_LAP = booleanPreferencesKey("volume_key_lap")
        val KEY_POWER_SAVE = booleanPreferencesKey("power_save_mode")
    }
}
