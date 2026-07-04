package com.zzzsweet.android.lockcore

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** 精确闹钟触发：拉起前台服务执行锁屏序列（进程被杀也能恢复） */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "[AlarmReceiver] fired: ${intent.action}")
        LockSchedulerService.start(context, LockSchedulerService.ACTION_LOCK_NOW)
    }

    companion object {
        private const val TAG = "ZzzSweet"
        private const val REQUEST_LOCK = 100

        fun lockPendingIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                REQUEST_LOCK,
                Intent(context, AlarmReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
