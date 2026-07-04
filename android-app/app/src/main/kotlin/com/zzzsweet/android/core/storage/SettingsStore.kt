package com.zzzsweet.android.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings_cache")

/** 本地设置快照：后端为权威源，这份缓存供调度器在离线/进程重启时使用 */
data class LocalSettings(
    val lockStartTime: String = "23:00",
    val lockEndTime: String = "07:00",
    val enabled: Boolean = false,
    val trustedEmail: String? = null,
    val timezone: String = "Asia/Shanghai",
)

@Singleton
class SettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    val settings: Flow<LocalSettings> = context.settingsDataStore.data.map { prefs ->
        LocalSettings(
            lockStartTime = prefs[KEY_LOCK_START] ?: "23:00",
            lockEndTime = prefs[KEY_LOCK_END] ?: "07:00",
            enabled = prefs[KEY_ENABLED] ?: false,
            trustedEmail = prefs[KEY_TRUSTED_EMAIL],
            timezone = prefs[KEY_TIMEZONE] ?: "Asia/Shanghai",
        )
    }

    suspend fun current(): LocalSettings = settings.first()

    suspend fun save(settings: LocalSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_LOCK_START] = settings.lockStartTime
            prefs[KEY_LOCK_END] = settings.lockEndTime
            prefs[KEY_ENABLED] = settings.enabled
            settings.trustedEmail?.let { prefs[KEY_TRUSTED_EMAIL] = it }
                ?: prefs.remove(KEY_TRUSTED_EMAIL)
            prefs[KEY_TIMEZONE] = settings.timezone
        }
    }

    suspend fun clear() {
        context.settingsDataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_LOCK_START = stringPreferencesKey("lock_start_time")
        val KEY_LOCK_END = stringPreferencesKey("lock_end_time")
        val KEY_ENABLED = booleanPreferencesKey("enabled")
        val KEY_TRUSTED_EMAIL = stringPreferencesKey("trusted_email")
        val KEY_TIMEZONE = stringPreferencesKey("timezone")
    }
}
