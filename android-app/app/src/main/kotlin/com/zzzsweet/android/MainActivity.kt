package com.zzzsweet.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.lockcore.LockSchedulerService
import com.zzzsweet.android.ui.navigation.AppNavHost
import com.zzzsweet.android.ui.theme.ZzzSweetTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var tokenStore: TokenStore

    // 点更新通知进来时复用已有实例（带 CLEAR_TOP），落在已登录的主页即可看到更新横幅
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 已登录则确保调度服务运行（服务会自行判断是否需要锁屏/排闹钟）
        if (tokenStore.isLoggedIn()) {
            runCatching { LockSchedulerService.start(this) }
        }

        setContent {
            ZzzSweetTheme {
                AppNavHost()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 补锁兜底（BUG-20260611-07）：进程活着但服务被杀的场景，用户每次回到 app 自愈
        if (tokenStore.isLoggedIn()) {
            runCatching { LockSchedulerService.start(this) }
        }
    }

    companion object {
        /** 更新通知点击进入：当前主页已会展示更新横幅，作为深链标记预留 */
        const val EXTRA_OPEN_UPDATE = "open_update"
    }
}
