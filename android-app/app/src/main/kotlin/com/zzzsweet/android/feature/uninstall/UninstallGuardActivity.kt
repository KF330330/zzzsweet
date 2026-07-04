package com.zzzsweet.android.feature.uninstall

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import com.zzzsweet.android.MainActivity
import com.zzzsweet.android.ui.theme.ZzzSweetTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * 卸载守卫 Activity：
 * - 由无障碍守卫在「停用设备管理器 / 卸载确认」页被检测到时拉起（[EXTRA_FROM_APP] 缺省/false），
 *   或由设置页「卸载应用」入口主动进入（[EXTRA_FROM_APP]=true）
 * - 要求信任人邮箱验证码；通过后 ViewModel 已自停设备管理器 + 开放行窗口，这里拉起系统卸载
 * - 返回键禁用直跳；「返回」/取消按入口来源决定去向：
 *     · 应用内入口  → 回 app 主页 MainActivity（不回桌面）
 *     · 无障碍守卫拉起 → 回桌面（离开危险页，避免被守卫立即再次拦回）
 */
@AndroidEntryPoint
class UninstallGuardActivity : ComponentActivity() {

    /** 是否由应用内「卸载应用」入口进入；无障碍守卫拉起时为 false */
    private val fromApp: Boolean
        get() = intent?.getBooleanExtra(EXTRA_FROM_APP, false) == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cancel()
        })

        setContent {
            ZzzSweetTheme(darkTheme = true) {
                UninstallGuardScreen(
                    onCancel = ::cancel,
                    onVerified = ::launchUninstall,
                )
            }
        }
    }

    /** 返回/取消：按入口来源决定回 app 主页还是回桌面 */
    private fun cancel() {
        if (fromApp) returnToApp() else goHome()
    }

    /** 校验通过：拉起系统卸载确认弹窗（两种入口一致，无需区分来源） */
    private fun launchUninstall() {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
        finishAndRemoveTask()
    }

    /**
     * 应用内入口取消：把 app 主任务（MainActivity）显式提到前台，结束本独立任务。
     * 本 Activity 是 singleInstance + 独立 taskAffinity，单纯 finish 会依赖隐式任务回浮，
     * 在部分 ROM（如 ColorOS）上常回浮到桌面，故必须显式拉起 MainActivity。
     * NEW_TASK 复用已存在的同 affinity 任务而非新建；CLEAR_TOP|SINGLE_TOP 复用现有
     * MainActivity 实例、不产生重复、不重建丢状态。
     */
    private fun returnToApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        runCatching { startActivity(intent) }
        finishAndRemoveTask()
    }

    /** 无障碍守卫入口取消：回桌面并结束本页（离开停用设备管理器/卸载页，避免守卫再次拦回） */
    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
        finishAndRemoveTask()
    }

    companion object {
        /** true = 应用内「卸载应用」入口（取消回 app 主页）；缺省/false = 无障碍守卫拉起（取消回桌面） */
        const val EXTRA_FROM_APP = "com.zzzsweet.android.extra.FROM_APP"
    }
}
