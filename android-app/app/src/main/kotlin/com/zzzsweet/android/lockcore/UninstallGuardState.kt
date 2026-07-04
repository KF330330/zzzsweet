package com.zzzsweet.android.lockcore

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 卸载放行窗口（进程内、单例）。
 *
 * 验证码校验通过后开一段短窗口：期间无障碍守卫不再拦截卸载入口，让用户顺利完成
 * 系统卸载弹窗。用进程内标志即可——校验通过时已先 removeActiveAdmin，进程若被杀，
 * 设备管理器已是未激活态，守卫的 isActive() 闸门本就不会再拦截。
 */
@Singleton
class UninstallGuardState @Inject constructor() {

    @Volatile
    private var allowedUntil: Long = 0L

    /** 是否处于放行窗口内 */
    fun isAllowed(): Boolean = System.currentTimeMillis() < allowedUntil

    /** 开放行窗口 */
    fun allow(durationMs: Long = DEFAULT_WINDOW_MS) {
        allowedUntil = System.currentTimeMillis() + durationMs
    }

    private companion object {
        const val DEFAULT_WINDOW_MS = 5 * 60 * 1000L
    }
}
