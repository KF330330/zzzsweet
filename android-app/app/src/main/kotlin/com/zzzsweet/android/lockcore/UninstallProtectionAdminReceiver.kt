package com.zzzsweet.android.lockcore

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.zzzsweet.android.R

/**
 * 卸载防护用的设备管理器接收器。
 *
 * 一旦被激活（用户在系统设备管理器页授权），系统就会拒绝直接卸载「睡香香」——
 * 必须先到「设置 → 安全 → 设备管理器」停用本项，这一步由 LockAccessibilityService
 * 拦截并要求信任人邮箱验证码。这是 OS 强制的硬地板（非启发式）。
 *
 * onDisableRequested 只能返回一段警示文案，系统层面无法阻止用户停用；
 * 真正的「需验证码」闸口在无障碍守卫 + UninstallGuardActivity。
 */
class UninstallProtectionAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.device_admin_disable_warning)
}
