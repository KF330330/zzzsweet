package com.zzzsweet.android.lockcore

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.zzzsweet.android.feature.lock.LockScreenActivity
import com.zzzsweet.android.feature.uninstall.UninstallGuardActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * 锁屏防绕过：监听前台窗口变化，锁定状态下非白名单应用到前台 → 立即拉回锁屏。
 * 白名单（WhitelistResolver）：默认拨号器、默认短信、来电界面、输入法、系统 UI。
 *
 * 三条检测路径：
 * - TYPE_WINDOW_STATE_CHANGED：事件自带包名，覆盖常规 Activity 切换（三键 Home / 多任务）
 * - TYPE_WINDOWS_CHANGED：覆盖手势回桌面、悬浮窗/自由窗口等只引起窗口列表变化、
 *   不可靠产生 STATE_CHANGED 的场景（ColorOS 15 手势导航实测绕过，BUG-20260611-06）。
 *   该事件包名恒为 null，需遍历 windows 找违规 TYPE_APPLICATION 窗口，
 *   前提是 XML 声明 canRetrieveWindowContent="true"，否则 windows 恒为空（静默失效）。
 * - 前台轮询守卫（foregroundGuard）：仅锁定期运行的 ~400ms 自重排兜底，补"用户停在桌面
 *   只翻页 → ColorOS 不再发事件、翻页窗口变化又被掩码过滤"的事件哑火缺口
 *   （实测 B3：快速滑动可停留桌面）。检测 rootInActiveWindow 前台包非白名单即拉回。
 */
class LockAccessibilityService : AccessibilityService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface LockCoreEntryPoint {
        fun lockStateManager(): LockStateManager
        fun whitelistResolver(): WhitelistResolver
        fun deviceAdminManager(): DeviceAdminManager
        fun uninstallGuardState(): UninstallGuardState
    }

    private val entryPoint: LockCoreEntryPoint by lazy {
        EntryPointAccessors.fromApplication(applicationContext, LockCoreEntryPoint::class.java)
    }

    private var lastRelaunchAt = 0L
    private var lastWindowsScanAt = 0L
    private var lastUninstallScanAt = 0L
    private var lastGuardLaunchAt = 0L

    private val guardHandler = Handler(Looper.getMainLooper())
    private var guardRunning = false

    /** 锁定期前台守卫：每 ~400ms 检查前台包，非白名单即拉回；解锁即自停 */
    private val foregroundGuard = object : Runnable {
        override fun run() {
            if (!entryPoint.lockStateManager().isLocked()) {
                guardRunning = false
                return
            }
            foregroundOffenderPackage()?.let { offender ->
                // 轮询路径不走 500ms 事件防抖，靠 ~400ms 节奏天然限流；
                // 桌面停留只翻页时事件已哑火，此处是唯一的拉回来源
                Log.i(TAG, "[Accessibility] guard: foreground=$offender, relocking")
                relaunchLockScreen()
            }
            guardHandler.postDelayed(this, GUARD_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "[Accessibility] connected")
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.DEFAULT or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 100
        }
        // 服务连上时若处于锁定（如用户在锁屏期手动开启权限），立即拉回
        if (entryPoint.lockStateManager().isLocked()) {
            relaunchLockScreen()
            ensureGuardRunning()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        // 卸载守卫独立于锁屏状态，先于锁屏逻辑判定
        maybeGuardUninstall(event)
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowStateChanged(event)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> handleWindowsChanged(event)
        }
    }

    /** 常规前台切换：事件自带包名（覆盖三键 Home / 多任务键） */
    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        if (!entryPoint.lockStateManager().isLocked()) return
        ensureGuardRunning()

        val packageName = event.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return
        if (packageName in entryPoint.whitelistResolver().allowedPackages()) {
            Log.d(TAG, "[Accessibility] whitelisted foreground: $packageName")
            return
        }

        // 防抖：Activity 启动需要时间，避免事件风暴期间重复 startActivity
        val now = System.currentTimeMillis()
        if (now - lastRelaunchAt < RELAUNCH_DEBOUNCE_MS) return
        lastRelaunchAt = now

        Log.i(TAG, "[Accessibility] non-whitelisted app in foreground: $packageName, relocking")
        relaunchLockScreen()
    }

    /** 窗口列表变化：遍历 windows 找违规应用窗口（手势回桌面 / 悬浮窗场景） */
    private fun handleWindowsChanged(event: AccessibilityEvent) {
        if (!entryPoint.lockStateManager().isLocked()) return
        ensureGuardRunning()
        // API 28+：只响应窗口增删/激活/焦点/层级/PiP 变化，过滤拖动动画等 BOUNDS/TITLE 风暴
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            event.windowChanges != 0 &&
            event.windowChanges and INTERESTING_WINDOW_CHANGES == 0
        ) {
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastWindowsScanAt < WINDOWS_SCAN_THROTTLE_MS) return
        lastWindowsScanAt = now

        val wins = windows
        if (wins.isEmpty()) {
            // canRetrieveWindowContent 能力缺失时 windows 恒为空（不抛异常），留日志便于真机排查
            Log.w(TAG, "[Accessibility] windows empty (capability missing?)")
            return
        }

        val selfPkg = applicationContext.packageName
        val whitelist = entryPoint.whitelistResolver().allowedPackages()
        var offenderPkg: String? = null
        for (w in wins) {
            // root 为 null（窗口内容树未就绪）时跳过，下一轮扫描再判，避免误拉回
            val pkg = w.root?.packageName?.toString() ?: continue
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                if (pkg != selfPkg && pkg !in whitelist) {
                    offenderPkg = pkg
                    break
                }
            } else if (ENABLE_SHADE_DISMISS &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                w.isFocused && pkg == SYSTEM_UI_PACKAGE
            ) {
                // BUG-04 第二道闸：锁定中通知栏获焦（=已展开）→ 立即收起，堵悬浮窗入口；
                // 来电 heads-up 窗口 NOT_FOCUSABLE 不获焦，不受影响
                Log.i(TAG, "[Accessibility] notification shade focused while locked, dismissing")
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            }
        }
        if (offenderPkg == null) return

        if (now - lastRelaunchAt < RELAUNCH_DEBOUNCE_MS) return
        lastRelaunchAt = now
        Log.i(TAG, "[Accessibility] offending window pkg=$offenderPkg, relocking")
        relaunchLockScreen()
    }

    private fun relaunchLockScreen() {
        val intent = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(intent)
    }

    /**
     * 卸载守卫（独立于锁屏状态）：设备管理器已激活、且不在放行窗口时，检测到
     * 「停用设备管理器页」或「本应用卸载确认弹窗」就拉起 UninstallGuardActivity 要验证码。
     * 锁定期不介入（锁屏页本身就是守卫）。检测均带内容启发式（页面文本须同时提及本应用 +
     * 停用/卸载动作词），避免误拦其它应用的安装/卸载或其它设备管理器页。
     */
    private fun maybeGuardUninstall(event: AccessibilityEvent) {
        // 卸载/停用确认在不同 ROM 上可能以 WINDOW_STATE_CHANGED 或 WINDOWS_CHANGED 投递，两者都查
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        val now = System.currentTimeMillis()
        if (now - lastUninstallScanAt < UNINSTALL_SCAN_THROTTLE_MS) return
        lastUninstallScanAt = now

        if (entryPoint.lockStateManager().isLocked()) return
        if (!entryPoint.deviceAdminManager().isActive()) return
        if (entryPoint.uninstallGuardState().isAllowed()) return

        // 以当前前台窗口为准：WINDOWS_CHANGED 的 event.packageName 常为空，且需读窗口内容文本
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == applicationContext.packageName) return

        val dangerous = when {
            // 系统安装器：卸载确认弹窗（须同时提及本应用 + 卸载动作词）
            pkg in PACKAGE_INSTALLERS -> textMentionsApp(root, UNINSTALL_KEYWORDS)
            // 文案兜底：国产 ROM（如 ColorOS）「停用设备管理器」页包名各异且未知，凡前台外部页
            // 同时含本应用名 + 停用类动作词即视为危险——"停用 + 睡香香(卸载防护)" 几乎只出现在该页，
            // 不会误伤普通设置页/应用商店（无此组合），故能护住 U5「改设置不被误拦」。
            else -> textMentionsApp(root, DEACTIVATE_KEYWORDS)
        }
        if (!dangerous) return

        if (now - lastGuardLaunchAt < GUARD_LAUNCH_DEBOUNCE_MS) return
        lastGuardLaunchAt = now
        Log.i(TAG, "[Uninstall] dangerous screen pkg=$pkg, launching guard")
        val intent = Intent(this, UninstallGuardActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            // 守卫页「返回」回 App 首页（而非桌面）：与「卸载应用」入口一致，避免回桌面像出问题
            putExtra(UninstallGuardActivity.EXTRA_FROM_APP, true)
        }
        startActivity(intent)
    }

    /** 给定窗口根节点文本是否同时包含「本应用名」与给定动作关键词（ROM/语言相关，启发式） */
    private fun textMentionsApp(root: AccessibilityNodeInfo, actionKeywords: List<String>): Boolean {
        val sb = StringBuilder()
        collectNodeTexts(root, sb, 0)
        val joined = sb.toString()
        if (joined.isEmpty()) return false
        val hasAction = actionKeywords.any { joined.contains(it, ignoreCase = true) }
        val hasApp = APP_NAME_KEYWORDS.any { joined.contains(it) } ||
            joined.contains(applicationContext.packageName)
        return hasAction && hasApp
    }

    private fun collectNodeTexts(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int) {
        node ?: return
        if (depth > MAX_NODE_DEPTH || out.length > MAX_NODE_TEXT_LEN) return
        node.text?.let { out.append(it).append(' ') }
        node.contentDescription?.let { out.append(it).append(' ') }
        for (i in 0 until node.childCount) {
            collectNodeTexts(node.getChild(i), out, depth + 1)
        }
    }

    /** 当前前台窗口的违规包名（非自身、非白名单）；锁屏自身或白名单前台返回 null */
    private fun foregroundOffenderPackage(): String? {
        val pkg = rootInActiveWindow?.packageName?.toString() ?: return null
        if (pkg == applicationContext.packageName) return null
        if (pkg in entryPoint.whitelistResolver().allowedPackages()) return null
        return pkg
    }

    private fun ensureGuardRunning() {
        if (guardRunning) return
        guardRunning = true
        guardHandler.post(foregroundGuard)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        guardHandler.removeCallbacks(foregroundGuard)
        guardRunning = false
        return super.onUnbind(intent)
    }

    override fun onInterrupt() = Unit

    private companion object {
        const val TAG = "ZzzSweet"
        const val RELAUNCH_DEBOUNCE_MS = 500L
        const val WINDOWS_SCAN_THROTTLE_MS = 250L
        const val GUARD_INTERVAL_MS = 400L
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        // ===== 卸载守卫 =====
        const val UNINSTALL_SCAN_THROTTLE_MS = 300L
        const val GUARD_LAUNCH_DEBOUNCE_MS = 800L
        const val MAX_NODE_DEPTH = 12
        const val MAX_NODE_TEXT_LEN = 4000
        // 系统/各 ROM 安装器（卸载确认弹窗所在）；非穷举，未命中的包名走文案兜底
        val PACKAGE_INSTALLERS = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.oplus.appdetail",
            "com.oplus.packageinstaller",
            "com.coloros.packageinstaller",
        )
        // 「停用设备管理器」动作词（各 ROM/语言不一，列表可扩展，真机逐一验证）
        val DEACTIVATE_KEYWORDS =
            listOf("停用", "取消激活", "关闭设备管理", "关闭管理", "撤销", "Deactivate", "Turn off", "Disable")
        // 「卸载」动作词
        val UNINSTALL_KEYWORDS = listOf("卸载", "移除", "Uninstall")
        // 本应用标识（app_name=睡香香、设备管理器 label=睡香香卸载防护、主页 UI 别名=睡香香）
        val APP_NAME_KEYWORDS = listOf("睡了么", "睡香香", "卸载防护", "ZzzSweet")

        /**
         * BUG-20260611-04 第二道闸开关：锁定中通知栏一展开就自动收起（API 31+）。
         * 默认关闭——先真机验证悬浮窗能否被全屏锁屏盖住，盖不住再翻 true 复测。
         */
        const val ENABLE_SHADE_DISMISS = false

        /** 值得扫描的窗口变化掩码（API 28+ 常量，编译期内联） */
        const val INTERESTING_WINDOW_CHANGES =
            AccessibilityEvent.WINDOWS_CHANGE_ADDED or
                AccessibilityEvent.WINDOWS_CHANGE_REMOVED or
                AccessibilityEvent.WINDOWS_CHANGE_ACTIVE or
                AccessibilityEvent.WINDOWS_CHANGE_FOCUSED or
                AccessibilityEvent.WINDOWS_CHANGE_LAYER or
                AccessibilityEvent.WINDOWS_CHANGE_PIP
    }
}
