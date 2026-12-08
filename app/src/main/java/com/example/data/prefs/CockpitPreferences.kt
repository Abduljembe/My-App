package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.cockpitDataStore: DataStore<Preferences> by preferencesDataStore(name = "njiafedha_cockpit_prefs")

data class LocalCockpitPrefs(
    val biometricLockEnabled: Boolean = false,
    val customBackendUrl: String = ""
)

class CockpitPreferences(private val context: Context) {
    private object Keys {
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val CUSTOM_BACKEND_URL = stringPreferencesKey("custom_backend_url")
    }

    val prefsFlow: Flow<LocalCockpitPrefs> = context.cockpitDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            LocalCockpitPrefs(
                biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
                customBackendUrl = prefs[Keys.CUSTOM_BACKEND_URL].orEmpty()
            )
        }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.cockpitDataStore.edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setCustomBackendUrl(url: String) {
        context.cockpitDataStore.edit { it[Keys.CUSTOM_BACKEND_URL] = url.trim() }
    }
}
