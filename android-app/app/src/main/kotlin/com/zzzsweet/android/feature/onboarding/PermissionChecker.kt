package com.zzzsweet.android.feature.onboarding

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.zzzsweet.android.lockcore.DeviceAdminManager
import com.zzzsweet.android.lockcore.LockAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class PermissionStatus(
    val notification: Boolean,
    val accessibility: Boolean,
    val exactAlarm: Boolean,
    val batteryOptimizationIgnored: Boolean,
    /** 卸载防护（设备管理器）：推荐但可选，不计入 allGranted（不影响锁屏可靠性） */
    val uninstallProtection: Boolean,
) {
    val allGranted: Boolean
        get() = notification && accessibility && exactAlarm && batteryOptimizationIgnored
}

/** 锁屏可靠性所需的权限状态检查 + 各设置页跳转 */
@Singleton
class PermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceAdminManager: DeviceAdminManager,
) {

    fun check(): PermissionStatus = PermissionStatus(
        notification = isNotificationGranted(),
        accessibility = isAccessibilityEnabled(),
        exactAlarm = canScheduleExactAlarms(),
        batteryOptimizationIgnored = isBatteryOptimizationIgnored(),
        uninstallProtection = deviceAdminManager.isActive(),
    )

    fun isNotificationGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(context, LockAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) ||
                ComponentName.unflattenFromString(it)?.let { c ->
                    c.packageName == context.packageName
                } == true
        }
    }

    fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /** 跳系统「添加设备管理器」授权页（卸载防护） */
    fun deviceAdminActivateIntent(): Intent = deviceAdminManager.activateIntent()

    fun exactAlarmSettingsIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri())
        } else {
            null
        }

    @Suppress("BatteryLife")
    fun batteryOptimizationIntent(): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri())

    /**
     * 自启动跳转目标。
     * @param intent 要启动的 Intent
     * @param isVendorPage true=命中厂商专属自启动页；false=全失配，降级到应用详情页（需提示用户自行搜索）
     */
    data class AutoStartTarget(val intent: Intent, val isVendorPage: Boolean)

    /** 厂商自启动管理页（无法检测状态，只能引导用户去开）；全部失配时降级跳应用详情页 */
    fun resolveAutoStartTarget(): AutoStartTarget {
        val candidates = listOf(
            // 小米 MIUI
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            // 华为 EMUI / HarmonyOS
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            // 荣耀 MagicOS（已独立出华为，包名 com.hihonor.*）
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            // OPPO/OnePlus ColorOS 14/15（com.oplus.* 系）
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            // OPPO ColorOS 旧版
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            // vivo OriginOS / FuntouchOS（permissionmanager 与 iManager 两套）
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            // 魅族 Flyme
            ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
            // 三星 OneUI
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
        )
        for (component in candidates) {
            val intent = Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(intent, 0) != null) {
                return AutoStartTarget(intent, isVendorPage = true)
            }
        }
        // 全部失配（组件改名/包不可见/受厂商签名权限保护——ColorOS 15 实测
        // com.oplus.battery 的自启动页要求 oplus.permission.OPLUS_COMPONENT_SAFE，
        // 三方应用无法直跳）：降级到应用详情页，ColorOS 等 ROM 的详情页内有「自启动」开关
        return AutoStartTarget(appDetailsIntent(), isVendorPage = false)
    }

    /** 兼容旧调用：只取 Intent，丢弃是否命中厂商页的信息 */
    fun vendorAutoStartIntent(): Intent = resolveAutoStartTarget().intent

    /** 应用详情页（自启动直达全失配时的降级目标） */
    fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun packageUri(): Uri = Uri.parse("package:${context.packageName}")
}
