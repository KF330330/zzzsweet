package com.zzzsweet.android.lockcore

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.zzzsweet.android.App
import com.zzzsweet.android.core.analytics.AnalyticsTracker
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.SendPasswordRequest
import com.zzzsweet.android.core.network.safeApiCall
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.feature.lock.LockScreenActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 锁屏触发编排（对齐桌面端 SchedulerService 行为）：
 *
 * 到点 → POST /password/send
 *   ├─ 成功 → 锁屏
 *   └─ 失败 → 30 秒后重试（快速重试，最多 3 次）
 *        └─ 全失败 → 通知一次 → 每 2 分钟慢速重试（直到本时段结束），任一次成功即锁屏
 */
@Singleton
class LockController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val passwordApi: PasswordApi,
    private val lockStateManager: LockStateManager,
    private val settingsStore: SettingsStore,
    private val analyticsTracker: AnalyticsTracker,
) {

    /**
     * 完整锁屏序列。挂起直到锁屏成功或本时段结束/被取消。
     * @return true 已锁屏
     */
    suspend fun runLockSequence(testMode: Boolean = false): Boolean {
        if (lockStateManager.isLocked()) {
            Log.i(TAG, "runLockSequence skipped: already locked")
            showLockScreen()
            return true
        }

        // 快速重试：立即 + 30s + 30s + 30s
        repeat(FAST_RETRY_COUNT + 1) { attempt ->
            if (attempt > 0) delay(FAST_RETRY_INTERVAL_MS)
            if (sendPassword()) {
                lockNow(testMode)
                return true
            }
            Log.w(TAG, "password send failed (fast attempt ${attempt + 1}/${FAST_RETRY_COUNT + 1})")
        }

        // 全部快速重试失败 → 通知一次，进入慢速重试
        notifySendFailure()
        if (testMode) return false // 测试模式不做慢速重试

        while (true) {
            delay(SLOW_RETRY_INTERVAL_MS)
            val settings = settingsStore.current()
            if (!LockScheduleCalculator.isInPeriod(
                    System.currentTimeMillis(), settings.lockStartTime, settings.lockEndTime
                )
            ) {
                Log.i(TAG, "slow retry stopped: lock period ended")
                return false
            }
            if (sendPassword()) {
                lockNow(testMode = false)
                return true
            }
            Log.w(TAG, "password send failed (slow retry)")
        }
    }

    /** 锁屏并显示锁屏界面（密码已成功发出后调用） */
    fun lockNow(testMode: Boolean) {
        lockStateManager.lock(testMode)
        analyticsTracker.track("scheduler.lock_triggered", category = "system_event", props = mapOf("test_mode" to testMode))
        showLockScreen()
    }

    fun showLockScreen() {
        val intent = Intent(context, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** 解锁（密码验证成功 / 时段结束时调用） */
    fun unlock() {
        lockStateManager.unlock()
    }

    private suspend fun sendPassword(): Boolean {
        val result = safeApiCall { passwordApi.send(SendPasswordRequest(purpose = "lock")) }
        return when (result) {
            is ApiResult.Success -> {
                val ok = result.data.data?.success == true
                if (ok) {
                    analyticsTracker.track("email.password_sent", category = "system_event", props = mapOf("purpose" to "lock"))
                } else {
                    val error = result.data.data?.message ?: result.data.error ?: "发送失败"
                    analyticsTracker.track("email.password_failed", category = "error_event", props = mapOf("purpose" to "lock", "error" to error))
                }
                ok
            }
            is ApiResult.Error -> {
                Log.w(TAG, "sendPassword error: ${result.message}")
                analyticsTracker.track("email.password_failed", category = "error_event", props = mapOf("purpose" to "lock", "error" to result.message))
                false
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun notifySendFailure() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = intent?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, App.CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("密码邮件发送失败")
            .setContentText("多次尝试发送解锁密码失败，将每 2 分钟自动重试。请检查网络。")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFY_ID_SEND_FAILURE, notification)
    }

    private companion object {
        const val TAG = "ZzzSweet"
        const val FAST_RETRY_COUNT = 3
        const val FAST_RETRY_INTERVAL_MS = 30_000L
        const val SLOW_RETRY_INTERVAL_MS = 120_000L
        const val NOTIFY_ID_SEND_FAILURE = 1001
    }
}
