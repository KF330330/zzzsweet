package com.zzzsweet.android.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.updatePrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "update_prefs")

/**
 * 自更新相关的小状态持久化：
 * - lastNotifiedVersionCode：已就该版本发过系统通知的 versionCode（保证每个新版只通知一次）
 * - lastCheckAt：上次后台检查时间（节流，~6h 一次）
 * - pendingUpdateAfterLock：用户点更新时正赶上快锁屏 → 推迟，待锁屏结束后重新提醒
 */
@Singleton
class UpdatePrefsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun lastNotifiedVersionCode(): Int =
        context.updatePrefsDataStore.data.first()[KEY_NOTIFIED] ?: 0

    suspend fun setLastNotifiedVersionCode(code: Int) {
        context.updatePrefsDataStore.edit { it[KEY_NOTIFIED] = code }
    }

    suspend fun lastCheckAt(): Long =
        context.updatePrefsDataStore.data.first()[KEY_LAST_CHECK] ?: 0L

    suspend fun setLastCheckAt(t: Long) {
        context.updatePrefsDataStore.edit { it[KEY_LAST_CHECK] = t }
    }

    suspend fun pendingUpdateAfterLock(): Boolean =
        context.updatePrefsDataStore.data.first()[KEY_PENDING] ?: false

    suspend fun setPendingUpdateAfterLock(value: Boolean) {
        context.updatePrefsDataStore.edit { it[KEY_PENDING] = value }
    }

    private companion object {
        val KEY_NOTIFIED = intPreferencesKey("last_notified_version_code")
        val KEY_LAST_CHECK = longPreferencesKey("last_check_at")
        val KEY_PENDING = booleanPreferencesKey("pending_update_after_lock")
    }
}
