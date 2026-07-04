package com.zzzsweet.android.lockcore

import android.util.Log
import com.zzzsweet.android.core.storage.LockStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class LockState { IDLE, LOCKED }

/**
 * 锁屏状态机（单例）：IDLE ↔ LOCKED。
 * 状态持久化到 DataStore，进程被杀重启后由调用方恢复。
 */
@Singleton
class LockStateManager @Inject constructor(
    private val lockStateStore: LockStateStore,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LockState.IDLE)
    val state: StateFlow<LockState> = _state.asStateFlow()

    @Volatile
    var isTestMode: Boolean = false
        private set

    @Volatile
    var lockedAt: Long? = null
        private set

    /** 延迟解锁截止时间（epoch millis）；在此之前不重新触发锁屏 */
    @Volatile
    var delayEndTime: Long? = null
        private set

    fun isLocked(): Boolean = _state.value == LockState.LOCKED

    /** App 启动时恢复持久化状态；返回 true 表示恢复为 LOCKED */
    suspend fun restore(): Boolean {
        val persisted = lockStateStore.read()
        delayEndTime = persisted.delayEndTime?.takeIf { it > System.currentTimeMillis() }
        return if (persisted.state == LockState.LOCKED.name) {
            lockedAt = persisted.lockedAt
            _state.value = LockState.LOCKED
            Log.i(TAG, "restore: LOCKED (lockedAt=${persisted.lockedAt})")
            true
        } else {
            false
        }
    }

    fun lock(testMode: Boolean = false): Boolean {
        if (_state.value == LockState.LOCKED) return false
        isTestMode = testMode
        lockedAt = System.currentTimeMillis()
        delayEndTime = null
        _state.value = LockState.LOCKED
        Log.i(TAG, "IDLE → LOCKED (testMode=$testMode)")
        persist()
        scope.launch { lockStateStore.saveDelayEndTime(null) }
        return true
    }

    fun unlock(): Boolean {
        if (_state.value != LockState.LOCKED) return false
        isTestMode = false
        lockedAt = null
        _state.value = LockState.IDLE
        Log.i(TAG, "LOCKED → IDLE")
        persist()
        return true
    }

    /** 解锁后设置延迟，期间调度器不重新锁屏 */
    fun setDelay(endTimeMillis: Long) {
        delayEndTime = endTimeMillis
        Log.i(TAG, "delay until $endTimeMillis")
        scope.launch { lockStateStore.saveDelayEndTime(endTimeMillis) }
    }

    /** 当前是否处于延迟期 */
    fun isInDelayPeriod(): Boolean {
        val end = delayEndTime ?: return false
        if (System.currentTimeMillis() >= end) {
            delayEndTime = null
            scope.launch { lockStateStore.saveDelayEndTime(null) }
            return false
        }
        return true
    }

    private fun persist() {
        val state = _state.value.name
        val at = lockedAt
        scope.launch { lockStateStore.saveState(state, at) }
    }

    private companion object {
        const val TAG = "ZzzSweet"
    }
}
