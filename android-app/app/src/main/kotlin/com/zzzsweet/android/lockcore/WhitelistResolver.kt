package com.zzzsweet.android.lockcore

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.Log
import android.view.inputmethod.InputMethodManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 锁屏白名单：电话 / 短信 / 来电界面 / 输入法 / 系统相机。
 * 锁屏期间这些包到前台不会被拉回锁屏。通话/短信是应急通道；系统相机用于「锁屏期间给日记拍照」
 * （应用内 CameraX 为主路径，此白名单只是放行用户改用系统相机的情况）。
 */
@Singleton
class WhitelistResolver @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    @Volatile
    private var cached: Set<String>? = null

    @Volatile
    private var cachedAt: Long = 0L

    /** 锁屏期间允许停留前台的包名 */
    fun allowedPackages(): Set<String> {
        val now = System.currentTimeMillis()
        cached?.let { if (now - cachedAt < CACHE_TTL_MS) return it }
        val result = resolve()
        cached = result
        cachedAt = now
        return result
    }

    fun invalidate() {
        cached = null
    }

    private fun resolve(): Set<String> {
        val packages = mutableSetOf<String>()

        // 默认拨号器
        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            telecom.defaultDialerPackage?.let { packages.add(it) }
        }.onFailure { Log.w(TAG, "resolve defaultDialer failed: $it") }

        // 默认短信 app
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(context)?.let { packages.add(it) }
        }.onFailure { Log.w(TAG, "resolve defaultSms failed: $it") }

        // 通话中界面（部分厂商 InCallUI 是独立包，不等于拨号器包）
        packages.addAll(KNOWN_INCALL_PACKAGES)

        // 输入法（发短信要打字，IME 窗口事件不能触发拉回）
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.forEach { packages.add(it.packageName) }
        }.onFailure { Log.w(TAG, "resolve IMEs failed: $it") }

        // 默认系统相机（锁屏期间给日记拍照）：动态解析 + 已知相机包兜底
        runCatching {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
                ?.let { packages.add(it) }
        }.onFailure { Log.w(TAG, "resolve defaultCamera failed: $it") }
        packages.addAll(KNOWN_CAMERA_PACKAGES)

        // 系统 UI / 权限弹窗：忽略其窗口事件（通知下拉、权限对话框不算"离开锁屏"）
        packages.addAll(SYSTEM_IGNORED_PACKAGES)

        Log.i(TAG, "whitelist resolved: $packages")
        return packages
    }

    private companion object {
        const val TAG = "ZzzSweet"
        const val CACHE_TTL_MS = 60_000L

        /** 常见厂商的通话界面 / 电信服务包名 */
        val KNOWN_INCALL_PACKAGES = setOf(
            "com.android.incallui",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.samsung.android.incallui",
            "com.android.phone",
        )

        val SYSTEM_IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "android",
        )

        /** 常见系统相机包名（动态解析失败/被裁剪时的兜底） */
        val KNOWN_CAMERA_PACKAGES = setOf(
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
            "com.oplus.camera",
            "com.oppo.camera",
            "com.vivo.camera",
            "com.miui.camera",
            "com.huawei.camera",
            "com.hihonor.camera",
        )
    }
}
