package com.kyanro.sim_speed_viewer.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class AppPreferences(private val context: Context) {
    val monitoringEnabled: Flow<Boolean> = context.settingsDataStore.data.map { preferences ->
        preferences[MONITORING_ENABLED] ?: false
    }

    suspend fun isMonitoringEnabled(): Boolean = monitoringEnabled.first()

    suspend fun setMonitoringEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { preferences ->
            preferences[MONITORING_ENABLED] = enabled
        }
    }

    private companion object {
        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
    }
}
