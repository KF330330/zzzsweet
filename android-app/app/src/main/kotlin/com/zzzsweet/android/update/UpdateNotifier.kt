package com.zzzsweet.android.update

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.zzzsweet.android.App
import com.zzzsweet.android.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 发现新版时发一条系统通知（DEFAULT 重要性，不做 heads-up 打扰），点击进 App 看横幅更新 */
@Singleton
class UpdateNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun notifyNewVersion(versionName: String?) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_UPDATE, true)
        }
        val pending = PendingIntent.getActivity(
            context, REQ_UPDATE, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = "发现新版本${versionName?.let { " $it" } ?: ""}"
        val notification = NotificationCompat.Builder(context, App.CHANNEL_UPDATE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText("有新版了，点击查看并更新")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFY_ID_UPDATE, notification)
    }

    private companion object {
        const val NOTIFY_ID_UPDATE = 1002
        const val REQ_UPDATE = 2002
    }
}
