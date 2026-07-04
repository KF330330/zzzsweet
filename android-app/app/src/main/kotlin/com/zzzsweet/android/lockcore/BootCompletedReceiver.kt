package com.zzzsweet.android.lockcore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** 开机自启：重启调度服务（服务启动时会恢复锁定状态并重排闹钟） */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        Log.i("ZzzSweet", "[BootReceiver] ${intent.action}, starting scheduler")
        runCatching { LockSchedulerService.start(context) }
            .onFailure { Log.e("ZzzSweet", "[BootReceiver] failed to start service", it) }
    }
}
