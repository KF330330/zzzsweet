package com.zzzsweet.android.lockcore

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.zzzsweet.android.App
import com.zzzsweet.android.MainActivity
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.core.storage.UpdatePrefsStore
import com.zzzsweet.android.update.UpdateChecker
import com.zzzsweet.android.update.UpdateNotifier
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * 前台调度服务：
 * - 常驻通知显示下次锁屏时间
 * - 用 AlarmManager 精确闹钟排"锁屏开始"，进程被杀也能由 AlarmReceiver 拉起
 * - 监听设置变化自动重排
 * - 每分钟轻量自检（watchdog）：应锁未锁 → 触发；锁屏中 → 确保锁屏界面在前台
 */
@AndroidEntryPoint
class LockSchedulerService : LifecycleService() {

    @Inject lateinit var settingsStore: SettingsStore
    @Inject lateinit var lockStateManager: LockStateManager
    @Inject lateinit var lockController: LockController
    @Inject lateinit var tokenStore: TokenStore
    @Inject lateinit var updateChecker: UpdateChecker
    @Inject lateinit var updatePrefsStore: UpdatePrefsStore
    @Inject lateinit var updateNotifier: UpdateNotifier

    private var lockSequenceJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification("调度服务运行中")
        Log.i(TAG, "[Scheduler] service created")

        // 恢复持久化状态（进程被杀后重启的场景）
        lifecycleScope.launch {
            val restoredLocked = lockStateManager.restore()
            if (restoredLocked) {
                val settings = settingsStore.current()
                val stillInPeriod = LockScheduleCalculator.isInPeriod(
                    System.currentTimeMillis(), settings.lockStartTime, settings.lockEndTime
                )
                if (stillInPeriod || lockStateManager.isTestMode) {
                    Log.i(TAG, "[Scheduler] restored LOCKED, re-showing lock screen")
                    lockController.showLockScreen()
                } else {
                    Log.i(TAG, "[Scheduler] restored LOCKED but period ended, unlocking")
                    lockStateManager.unlock()
                    maybePromptPendingUpdate()
                }
            }
        }

        // 设置变化 → 重排闹钟 + 刷新常驻通知
        lifecycleScope.launch {
            settingsStore.settings.collectLatest { settings ->
                rescheduleAlarm()
                updateNotification()
            }
        }

        // 每分钟自检
        lifecycleScope.launch {
            while (true) {
                runCatching { watchdogCheck() }
                    .onFailure { Log.e(TAG, "[Scheduler] watchdog error", it) }
                delay(WATCHDOG_INTERVAL_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_LOCK_NOW -> triggerLockSequence(testMode = false)
            ACTION_TEST_LOCK -> triggerLockSequence(testMode = true)
            ACTION_UNLOCK -> {
                lockSequenceJob?.cancel()
                lockController.unlock()
                lifecycleScope.launch {
                    rescheduleAlarm()
                    updateNotification()
                }
            }
        }
        return START_STICKY
    }

    private fun triggerLockSequence(testMode: Boolean) {
        if (lockSequenceJob?.isActive == true) {
            Log.i(TAG, "[Scheduler] lock sequence already running")
            return
        }
        lockSequenceJob = lifecycleScope.launch {
            val shouldLock = testMode || shouldLockNow()
            if (!shouldLock) {
                Log.i(TAG, "[Scheduler] lock trigger ignored (conditions not met)")
                rescheduleAlarm()
                return@launch
            }
            lockController.runLockSequence(testMode)
            updateNotification()
        }
    }

    /** 应锁判定：已启用 + 已登录 + 已设信任邮箱 + 在区间内 + 不在延迟期 + 未锁 */
    private suspend fun shouldLockNow(): Boolean {
        if (lockStateManager.isLocked()) return false
        if (lockStateManager.isInDelayPeriod()) return false
        if (!tokenStore.isLoggedIn()) return false
        val settings = settingsStore.current()
        if (!settings.enabled || settings.trustedEmail.isNullOrBlank()) return false
        return LockScheduleCalculator.isInPeriod(
            System.currentTimeMillis(), settings.lockStartTime, settings.lockEndTime
        )
    }

    private suspend fun watchdogCheck() {
        if (lockStateManager.isLocked()) {
            // 锁屏中：检查时段是否已结束（测试模式不自动结束）
            if (!lockStateManager.isTestMode) {
                val settings = settingsStore.current()
                val inPeriod = LockScheduleCalculator.isInPeriod(
                    System.currentTimeMillis(), settings.lockStartTime, settings.lockEndTime
                )
                if (!inPeriod) {
                    Log.i(TAG, "[Scheduler] period ended, auto unlock")
                    lockController.unlock()
                    rescheduleAlarm()
                    updateNotification()
                    // 锁屏前推迟的更新：本次锁屏结束 → 立即重新提醒
                    maybePromptPendingUpdate()
                }
            }
        } else {
            // 未锁：应锁未锁 → 触发（闹钟丢失的兜底）
            if (shouldLockNow()) {
                Log.w(TAG, "[Scheduler] watchdog detected missed lock, triggering")
                triggerLockSequence(testMode = false)
            }
        }
        maybeCheckForUpdate()
    }

    /**
     * 后台节流检查新版（复用 watchdog 60s 心跳）：锁屏期不打扰；~6h 一次；
     * 每个新版 versionCode 只发一次系统通知（lastNotifiedVersionCode 闸门），不重复打扰。
     */
    private suspend fun maybeCheckForUpdate() {
        if (lockStateManager.isLocked()) return
        val now = System.currentTimeMillis()
        if (now - updatePrefsStore.lastCheckAt() < UPDATE_CHECK_THROTTLE_MS) return
        updatePrefsStore.setLastCheckAt(now)
        val update = updateChecker.check() ?: return
        if (update.versionCode > updatePrefsStore.lastNotifiedVersionCode()) {
            updateNotifier.notifyNewVersion(update.versionName)
            updatePrefsStore.setLastNotifiedVersionCode(update.versionCode)
        }
    }

    /**
     * 处理"锁屏前推迟的更新"：仅在解锁后调用（时段结束自动解锁 / 冷启动恢复发现时段已过）。
     * 有 pending 标志且仍有新版 → 重发更新通知，绕过 lastNotified 闸门，并清标志。
     */
    private suspend fun maybePromptPendingUpdate() {
        if (lockStateManager.isLocked()) return
        if (!updatePrefsStore.pendingUpdateAfterLock()) return
        updatePrefsStore.setPendingUpdateAfterLock(false)
        val update = updateChecker.check() ?: return
        updateNotifier.notifyNewVersion(update.versionName)
        updatePrefsStore.setLastNotifiedVersionCode(update.versionCode)
    }

    private suspend fun rescheduleAlarm() {
        val settings = settingsStore.current()
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = AlarmReceiver.lockPendingIntent(this)

        if (!settings.enabled || settings.trustedEmail.isNullOrBlank() || !tokenStore.isLoggedIn()) {
            alarmManager.cancel(pending)
            Log.i(TAG, "[Scheduler] alarm cancelled (disabled or not configured)")
            return
        }

        // 延迟期内：闹钟排到延迟结束
        val now = System.currentTimeMillis()
        val delayEnd = lockStateManager.delayEndTime
        val triggerAt = if (delayEnd != null && delayEnd > now) {
            delayEnd
        } else {
            LockScheduleCalculator.nextLockStart(now, settings.lockStartTime, settings.lockEndTime)
                .coerceAtLeast(now + 1_000)
        }

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
        Log.i(TAG, "[Scheduler] alarm set at ${Date(triggerAt)} (exact=$canExact)")
    }

    private fun startForegroundWithNotification(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFY_ID, notification)
        }
    }

    private fun updateNotification() {
        lifecycleScope.launch {
            val settings = settingsStore.current()
            val text = when {
                lockStateManager.isLocked() -> "锁屏中，好好休息 🌙"
                !settings.enabled || settings.trustedEmail.isNullOrBlank() -> "定时锁屏未启用"
                else -> {
                    val next = LockScheduleCalculator.nextLockStart(
                        System.currentTimeMillis(), settings.lockStartTime, settings.lockEndTime
                    )
                    "下次锁屏：${TIME_FORMAT.format(Date(next))}"
                }
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.notify(NOTIFY_ID, buildNotification(text))
        }
    }

    private fun buildNotification(text: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, App.CHANNEL_SCHEDULER)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("睡香香")
            .setContentText(text)
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        private const val TAG = "ZzzSweet"
        private const val NOTIFY_ID = 1000
        private const val WATCHDOG_INTERVAL_MS = 60_000L
        private const val UPDATE_CHECK_THROTTLE_MS = 6 * 60 * 60 * 1000L // 后台检查新版：~6h 一次
        private val TIME_FORMAT = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

        const val ACTION_LOCK_NOW = "com.zzzsweet.android.action.LOCK_NOW"
        const val ACTION_TEST_LOCK = "com.zzzsweet.android.action.TEST_LOCK"
        const val ACTION_UNLOCK = "com.zzzsweet.android.action.UNLOCK"

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, LockSchedulerService::class.java).apply {
                action?.let { this.action = it }
            }
            context.startForegroundService(intent)
        }
    }
}
