package com.zzzsweet.android.feature.lock

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.zzzsweet.android.BuildConfig
import com.zzzsweet.android.lockcore.LockSchedulerService
import com.zzzsweet.android.lockcore.LockState
import com.zzzsweet.android.lockcore.LockStateManager
import com.zzzsweet.android.ui.theme.ZzzSweetTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 全屏锁屏 Activity：
 * - 锁屏之上显示、点亮屏幕、常亮、防截屏
 * - 沉浸式隐藏系统栏，返回键禁用，不进最近任务
 * - 解锁经由 LockSchedulerService.ACTION_UNLOCK，状态变 IDLE 后自动 finish
 */
@AndroidEntryPoint
class LockScreenActivity : ComponentActivity() {

    @Inject lateinit var lockStateManager: LockStateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 防截屏仅在正式包开启（debug 包需要截图做自动化验证）
        if (!BuildConfig.DEBUG) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        // 沉浸式：隐藏状态栏 + 导航栏
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        // 禁用返回键
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        // 状态不是 LOCKED 时不应停留（含解锁后自动关闭）
        lifecycleScope.launch {
            lockStateManager.state.collectLatest { state ->
                if (state != LockState.LOCKED) finishAndRemoveTask()
            }
        }

        setContent {
            ZzzSweetTheme(darkTheme = true) {
                LockScreen(
                    onUnlocked = {
                        LockSchedulerService.start(this, LockSchedulerService.ACTION_UNLOCK)
                    },
                )
            }
        }
    }
}
