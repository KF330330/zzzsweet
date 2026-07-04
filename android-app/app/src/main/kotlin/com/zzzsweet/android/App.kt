package com.zzzsweet.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import com.zzzsweet.android.core.analytics.AnalyticsTracker
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.lockcore.LockSchedulerService
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class App : Application() {

    // Hilt 在 super.onCreate() 内完成注入，须在 super 之后访问
    @Inject lateinit var tokenStore: TokenStore
    @Inject lateinit var analyticsTracker: AnalyticsTracker

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        // 补锁兜底（BUG-20260611-07）：ColorOS 不开自启动时 BOOT_COMPLETED 不投递，
        // 进程因任何原因被拉起（用户点开/广播/服务重绑）都确保调度服务运行，
        // 服务自身会恢复持久化锁屏状态 + watchdog 首轮检查"应锁未锁"。
        // 后台场景（JobScheduler/服务重绑）启动 FGS 会抛 ForegroundServiceStartNotAllowedException，
        // 吃掉即可——这些场景有各自的恢复链路。
        if (tokenStore.isLoggedIn()) {
            runCatching { LockSchedulerService.start(this) }
                .onFailure { Log.w("ZzzSweet", "[App] FGS start blocked: $it") }
            analyticsTracker.track("app.active", props = mapOf("trigger" to "process_start"))
        }
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SCHEDULER,
                "锁屏调度",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "显示下次锁屏时间的常驻通知"
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                "重要提醒",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "密码邮件发送失败等需要关注的提醒"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_UPDATE,
                "版本更新",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "提醒有新版本可更新（可选）"
                setShowBadge(false)
            }
        )
    }

    companion object {
        const val CHANNEL_SCHEDULER = "scheduler"
        const val CHANNEL_ALERTS = "alerts"
        const val CHANNEL_UPDATE = "update"
    }
}
