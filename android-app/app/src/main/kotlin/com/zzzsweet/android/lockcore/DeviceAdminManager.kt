package com.zzzsweet.android.lockcore

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.zzzsweet.android.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 卸载防护设备管理器的封装：激活检测、申请激活、放行卸载（自停）。
 *
 * 「推荐但可选」：未激活时卸载防护不生效，但 App 仍可正常使用，因此不进入
 * PermissionStatus.allGranted 的口径，只作为权限页单列卡片引导。
 */
@Singleton
class DeviceAdminManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val component: ComponentName =
        ComponentName(context, UninstallProtectionAdminReceiver::class.java)

    private val dpm: DevicePolicyManager
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    /** 设备管理器是否已激活（= 系统会拒绝直接卸载） */
    fun isActive(): Boolean = runCatching { dpm.isAdminActive(component) }.getOrDefault(false)

    /** 跳系统「添加设备管理器」授权页 */
    fun activateIntent(): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_add_explanation),
            )

    /** 验证码校验通过后自停设备管理器，放行系统卸载 */
    fun deactivate() {
        runCatching { dpm.removeActiveAdmin(component) }
    }
}
