package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.monitorDataStore by preferencesDataStore(name = "monitor_settings")

class MonitorPreferences(private val context: Context) {

    private object Keys {
        val TARGET_URL = stringPreferencesKey("target_url")
        val INTERVAL_SECONDS = intPreferencesKey("interval_seconds")
        val IS_MONITORING = booleanPreferencesKey("is_monitoring")
        val ALERT_ON_INCREASE = booleanPreferencesKey("alert_on_increase")
        val ALERT_ON_DECREASE = booleanPreferencesKey("alert_on_decrease")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val PINNED_SELECTOR = stringPreferencesKey("pinned_selector")
        val PINNED_SAMPLE_TEXT = stringPreferencesKey("pinned_sample_text")
    }

    val configFlow: Flow<MonitorConfig> = context.monitorDataStore.data.map { prefs ->
        MonitorConfig(
            targetUrl = prefs[Keys.TARGET_URL]?.takeIf { it.isNotBlank() }
                ?: MonitorDefaults.VODAFONE_RED_NUMBERS_URL,
            intervalSeconds = prefs[Keys.INTERVAL_SECONDS] ?: MonitorDefaults.DEFAULT_INTERVAL_SECONDS,
            isMonitoring = prefs[Keys.IS_MONITORING] ?: false,
            alertOnIncrease = prefs[Keys.ALERT_ON_INCREASE] ?: true,
            alertOnDecrease = prefs[Keys.ALERT_ON_DECREASE] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            pinnedSelector = prefs[Keys.PINNED_SELECTOR] ?: "",
            pinnedSampleText = prefs[Keys.PINNED_SAMPLE_TEXT] ?: ""
        )
    }

    suspend fun getConfigOnce(): MonitorConfig = configFlow.first()

    suspend fun setMonitoring(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.IS_MONITORING] = enabled }
    }

    suspend fun setIntervalSeconds(seconds: Int) {
        context.monitorDataStore.edit { it[Keys.INTERVAL_SECONDS] = seconds.coerceIn(15, 3600) }
    }

    suspend fun setTargetUrl(url: String) {
        val cleaned = url.trim().ifBlank { MonitorDefaults.VODAFONE_RED_NUMBERS_URL }
        context.monitorDataStore.edit { it[Keys.TARGET_URL] = cleaned }
    }

    suspend fun setAlertOnIncrease(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.ALERT_ON_INCREASE] = enabled }
    }

    suspend fun setAlertOnDecrease(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.ALERT_ON_DECREASE] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setPinnedCounter(selector: String, sampleText: String) {
        context.monitorDataStore.edit {
            it[Keys.PINNED_SELECTOR] = selector
            it[Keys.PINNED_SAMPLE_TEXT] = sampleText
        }
    }

    suspend fun clearPinnedCounter() {
        context.monitorDataStore.edit {
            it.remove(Keys.PINNED_SELECTOR)
            it.remove(Keys.PINNED_SAMPLE_TEXT)
        }
    }
}
