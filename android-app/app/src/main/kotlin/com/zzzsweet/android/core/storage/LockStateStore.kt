package com.zzzsweet.android.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lockStateDataStore: DataStore<Preferences> by preferencesDataStore(name = "lock_state")

/** 锁屏状态持久化：进程被杀/重启后恢复锁定，防止强杀逃逸 */
@Singleton
class LockStateStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    data class Persisted(
        val state: String,
        val lockedAt: Long?,
        val delayEndTime: Long?,
    )

    suspend fun read(): Persisted {
        val prefs = context.lockStateDataStore.data.first()
        return Persisted(
            state = prefs[KEY_STATE] ?: "IDLE",
            lockedAt = prefs[KEY_LOCKED_AT],
            delayEndTime = prefs[KEY_DELAY_END],
        )
    }

    suspend fun saveState(state: String, lockedAt: Long?) {
        context.lockStateDataStore.edit { prefs ->
            prefs[KEY_STATE] = state
            lockedAt?.let { prefs[KEY_LOCKED_AT] = it } ?: prefs.remove(KEY_LOCKED_AT)
        }
    }

    suspend fun saveDelayEndTime(endTime: Long?) {
        context.lockStateDataStore.edit { prefs ->
            endTime?.let { prefs[KEY_DELAY_END] = it } ?: prefs.remove(KEY_DELAY_END)
        }
    }

    private companion object {
        val KEY_STATE = stringPreferencesKey("state")
        val KEY_LOCKED_AT = longPreferencesKey("locked_at")
        val KEY_DELAY_END = longPreferencesKey("delay_end_time")
    }
}
