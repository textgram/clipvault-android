package com.clipvault.manager.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore(name = "clipvault_prefs")

class PreferencesManager(private val context: Context) {
    companion object {
        val AUTO_DELETE_KEY = stringPreferencesKey("auto_delete")
        val MONITOR_ENABLED_KEY = booleanPreferencesKey("monitor_enabled")
        val SHOW_NOTIFICATION_KEY = booleanPreferencesKey("show_notification")
        val LAST_CLEANUP_KEY = longPreferencesKey("last_cleanup")
    }

    val autoDeleteFlow: Flow<AutoDeleteOption> = context.dataStore.data.map { prefs ->
        val name = prefs[AUTO_DELETE_KEY] ?: AutoDeleteOption.NEVER.name
        try { AutoDeleteOption.valueOf(name) } catch (_: Exception) { AutoDeleteOption.NEVER }
    }

    val monitorEnabledFlow: Flow<Boolean> = context.dataStore.data.map { it[MONITOR_ENABLED_KEY] ?: true }
    val showNotificationFlow: Flow<Boolean> = context.dataStore.data.map { it[SHOW_NOTIFICATION_KEY] ?: true }

    suspend fun setAutoDelete(option: AutoDeleteOption) {
        context.dataStore.edit { it[AUTO_DELETE_KEY] = option.name }
    }

    suspend fun setMonitorEnabled(enabled: Boolean) {
        context.dataStore.edit { it[MONITOR_ENABLED_KEY] = enabled }
    }

    suspend fun setShowNotification(enabled: Boolean) {
        context.dataStore.edit { it[SHOW_NOTIFICATION_KEY] = enabled }
    }

    suspend fun setLastCleanup(time: Long) {
        context.dataStore.edit { it[LAST_CLEANUP_KEY] = time }
    }
}
