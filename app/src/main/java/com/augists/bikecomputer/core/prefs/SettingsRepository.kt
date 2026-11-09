package com.augists.bikecomputer.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

    private companion object {
        val KEY_WEIGHT = doublePreferencesKey("weight_kg")
        val KEY_AUTO_PAUSE = booleanPreferencesKey("auto_pause")
        val KEY_IMPERIAL = booleanPreferencesKey("imperial_units")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_AUTO_LAP_KM = intPreferencesKey("auto_lap_km")
        val KEY_VOICE_CUES = booleanPreferencesKey("voice_cues")
    }
}
