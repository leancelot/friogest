package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "friogest_prefs")

data class AppPreferences(
    val defaultOperatorName: String = "Conferente",
    val notifyExpired: Boolean = true,
    val notify3Days: Boolean = true,
    val notify7Days: Boolean = true,
    val notify15Days: Boolean = true,
    val notify30Days: Boolean = true,
    val lastDriveBackupMillis: Long = 0L,
    val lastDriveBackupName: String = ""
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val OPERATOR_NAME = stringPreferencesKey("default_operator_name")
        val NOTIFY_EXPIRED = booleanPreferencesKey("notify_expired")
        val NOTIFY_3D = booleanPreferencesKey("notify_3d")
        val NOTIFY_7D = booleanPreferencesKey("notify_7d")
        val NOTIFY_15D = booleanPreferencesKey("notify_15d")
        val NOTIFY_30D = booleanPreferencesKey("notify_30d")
        val LAST_DRIVE_BACKUP_MS = longPreferencesKey("last_drive_backup_ms")
        val LAST_DRIVE_BACKUP_NAME = stringPreferencesKey("last_drive_backup_name")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            defaultOperatorName = prefs[Keys.OPERATOR_NAME] ?: "Conferente",
            notifyExpired = prefs[Keys.NOTIFY_EXPIRED] ?: true,
            notify3Days = prefs[Keys.NOTIFY_3D] ?: true,
            notify7Days = prefs[Keys.NOTIFY_7D] ?: true,
            notify15Days = prefs[Keys.NOTIFY_15D] ?: true,
            notify30Days = prefs[Keys.NOTIFY_30D] ?: true,
            lastDriveBackupMillis = prefs[Keys.LAST_DRIVE_BACKUP_MS] ?: 0L,
            lastDriveBackupName = prefs[Keys.LAST_DRIVE_BACKUP_NAME] ?: ""
        )
    }

    suspend fun setOperatorName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OPERATOR_NAME] = name.trim().ifBlank { "Conferente" }.take(80)
        }
    }

    suspend fun setAlertThresholdEnabled(days: Int, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            when (days) {
                0 -> prefs[Keys.NOTIFY_EXPIRED] = enabled
                3 -> prefs[Keys.NOTIFY_3D] = enabled
                7 -> prefs[Keys.NOTIFY_7D] = enabled
                15 -> prefs[Keys.NOTIFY_15D] = enabled
                30 -> prefs[Keys.NOTIFY_30D] = enabled
            }
        }
    }

    suspend fun recordDriveBackup(fileName: String, timestampMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_DRIVE_BACKUP_NAME] = fileName
            prefs[Keys.LAST_DRIVE_BACKUP_MS] = timestampMillis
        }
    }
}
