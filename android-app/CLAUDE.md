# ZzzSweet Android App

> 2026-06 从零重写版本。旧版（com.zzzsweet.app 包名下的 MVVM+Clean 实现）已整体删除，仅 applicationId 沿用 `com.zzzsweet.app` 以保持升级安装兼容。

## Tech Stack

- **Language**: Kotlin 2.1
- **UI**: Jetpack Compose + Material3（无 XML 布局）
- **DI**: Hilt
- **网络**: Retrofit + OkHttp + Gson
- **存储**: DataStore（设置缓存/锁屏状态）、EncryptedSharedPreferences（JWT）
- **后台**: 前台服务 + AlarmManager 精确闹钟
- **SDK**: minSdk 26 / targetSdk 34 / JDK 17 / Gradle 8.12 / AGP 8.10

## Build Commands

```bash
./gradlew assembleDebug          # Debug 包
./gradlew assembleRelease        # Release 包（签名走环境变量，见 release.yml）
./gradlew testDebugUnitTest      # 单元 + 集成测试（JVM，含 integration/ 包 MockWebServer 全链路）
./gradlew lintDebug              # Lint
./gradlew connectedDebugAndroidTest   # instrumented/Compose UI/E2E（需接真机或模拟器；报告在 app/build/reports/androidTests/connected/）
```

> 真机跑 instrumented 前若装过正式签名包需先 `adb uninstall com.zzzsweet.app`（debug/release 签名冲突）。
> 评测方案与手测用例见 `../docs/evaluation/ZzzSweet_Android评测方案_总纲.md`。

本机无系统 JDK 时：`JAVA_HOME=~/jdks/<jdk-17-dir>/Contents/Home ./gradlew ...`
（或在 `~/.gradle/gradle.properties` 配 `org.gradle.java.home`）

## 代码结构

```
app/src/main/kotlin/com/zzzsweet/android/
  App.kt                  Application、Hilt、通知渠道
  MainActivity.kt         入口，启动调度服务 + Compose 导航
  core/network/           Retrofit、AuthInterceptor、TokenAuthenticator(401自动刷新)、TokenStore、DTO
  core/storage/           SettingsStore(设置缓存)、LockStateStore(锁屏状态持久化)
  lockcore/               ★ 锁屏核心
    LockScheduleCalculator.kt   时段纯计算（过夜区间），有单测
    LockStateManager.kt         IDLE↔LOCKED 状态机，DataStore 持久化
    LockController.kt           锁屏序列编排：发密码邮件(30s×3快速重试+2min慢速)→锁屏
    LockSchedulerService.kt     前台服务：闹钟排期、每分钟 watchdog、时段结束自动解锁
    LockAccessibilityService.kt 无障碍防绕过：非白名单应用到前台→拉回锁屏
    WhitelistResolver.kt        ★ 白名单：默认拨号器+默认短信+InCallUI+输入法+系统UI
    AlarmReceiver.kt / BootCompletedReceiver.kt
  feature/auth/           登录/注册/验证邮箱/忘记密码
  feature/settings/       主页：时段/信任邮箱(验证码流程)/启用开关/更新提示/权限健康卡
  feature/lock/           LockScreenActivity(全屏+防截屏+禁返回) + 锁屏UI(键盘/重发/延迟/日记/紧急通讯)
  feature/diary/          日记列表/编辑（服务端直连，无本地缓存）
  feature/onboarding/     PermissionChecker + 权限设置页(无障碍/精确闹钟/电池优化/厂商自启动)
  update/                 UpdateChecker（拉 zzzsweet.com/version.json）
```

## 核心设计

### 锁屏强制力（Android 独有：锁屏期间只放行电话/短信）
1. `LockScreenActivity` 全屏沉浸 + `showWhenLocked` + `FLAG_SECURE` + 禁返回 + 不进最近任务
2. `LockAccessibilityService` 三路径防绕过：`TYPE_WINDOW_STATE_CHANGED`（事件带包名，覆盖三键导航）+ `TYPE_WINDOWS_CHANGED` 遍历 windows 找违规应用窗口（覆盖手势回桌面/悬浮窗；需 XML `canRetrieveWindowContent="true"`）+ **前台轮询守卫**（仅锁定期 ~400ms 自重排，检测 `rootInActiveWindow` 前台包非白名单即拉回，补"停在桌面只翻页时事件哑火"的缺口，实测 B3）；锁定中非白名单 → 250ms 扫描节流 + 500ms 防抖后拉回锁屏
3. 白名单动态解析（缓存 60s）：`TelecomManager.defaultDialerPackage`、`Telephony.Sms.getDefaultSmsPackage`、已知 InCallUI 包名、已启用输入法；`com.android.systemui`/权限弹窗忽略。Manifest 有 `<queries>` 声明（Android 11+ 包可见性）
4. 锁屏页"紧急通讯"按钮 → `ACTION_DIAL` / `smsto:`（无需运行时权限）
5. 状态持久化：进程被杀重启 → 服务 onCreate 恢复 LOCKED 并重新拉锁屏；时段已过则自动解锁

### 卸载防护（Device Admin + 无障碍守卫 + 信任人验证码）
设计见 `docs/design/FEAT-20260616_卸载防护设计.md`。三层：
1. `UninstallProtectionAdminReceiver`（设备管理器，`res/xml/device_admin.xml`）激活后系统**直接拒绝卸载**（硬地板）。「推荐但可选」，权限页单列卡片引导，不进 `PermissionStatus.allGranted`。
2. `LockAccessibilityService.maybeGuardUninstall`：非锁定期 + 设备管理器激活 + 不在放行窗口时，检测「停用设备管理器页 / 卸载确认弹窗」（包名 + 页面文本须同时含本应用名 + 停用/卸载动作词，避免误拦）→ 拉起 `UninstallGuardActivity`。
3. `feature/uninstall/*`：要信任人邮箱验证码（后端 `POST /device/uninstall/{request-code,verify}`），通过后 `DeviceAdminManager.deactivate()` + `UninstallGuardState.allow(5min)` + 拉起 `ACTION_DELETE`。设置页「卸载应用」入口为合法出口。
- 已知绕过（与 force-stop 同级、不根治）：安全模式 / ADB `dpm remove-active-admin` / 强制停止后进停用页 / 恢复出厂 / 各 ROM 停用页文案差异（启发式可能失效，退化为仅 Device Admin 硬挡）。Play 政策不允许此用法，仅官网 APK 侧载分发。

### 调度可靠性
- 前台服务常驻 + `setExactAndAllowWhileIdle` 闹钟 + 开机广播 + 每分钟 watchdog 兜底
- 补锁兜底：`App.onCreate` / `MainActivity.onCreate+onResume` 在已登录时确保调度服务启动（进程因任何原因拉起即自愈；后台场景 FGS 启动被拒由 runCatching 吃掉）
- 已知限制：用户在系统设置里"强制停止"后，闹钟/无障碍全部失效，只能等用户再次打开 app —— Android 平台约束，无解
- 已知限制：ColorOS 等 ROM 不开"自启动"时 BOOT_COMPLETED 不投递，手机重启后锁屏在用户首次打开 app 前不恢复（JobScheduler 持久化任务同样不被调度）—— ROM 约束，技术不可根治，只能引导用户开自启动（权限页文案已说明）
- 已知限制：系统**悬浮窗/自由窗口（freeform，如 ColorOS 闪达窗口）**层级高于全屏锁屏 Activity，windows 扫描能检测但重拉盖不住（实测 BUG-20260611-04，悬浮 App 与锁屏共存可操作）—— 根治需 `SYSTEM_ALERT_WINDOW` + `TYPE_APPLICATION_OVERLAY` 遮罩，设计见 `docs/design/BUG-20260611-04_悬浮窗覆盖层设计.md`，待排期

### 与后端契约
- 所有响应包 `{"success", "data", "error", "timestamp"}`；HTTP 4xx/5xx 错误体是 `{"detail": "..."}`
- 密码验证只走服务端（`POST /password/verify`），无本地回退
- `POST /password/send` purpose=lock 表示新锁屏周期（后端重置重发计数）
- 重发：60s 冷却 + 每周期 8 次（后端进程内强制，前端做倒计时/上限 UI）

## API 地址

- Debug: `http://10.0.2.2:8000/api/v1/`（模拟器→宿主机）
- Release: `http://api.zzzsweet.com:8000/api/v1/`
- 经 `BuildConfig.API_BASE_URL` 注入（注意尾部斜杠，Retrofit baseUrl 要求）

## 测试要点（模拟器）

```bash
adb emu gsm call 13800138000        # 模拟来电（验证来电界面不被锁屏盖住）
adb shell am force-stop com.zzzsweet.app   # 强杀（验证 watchdog 恢复）
```
锁屏触发条件：已登录 + 已设信任邮箱 + enabled=true + 在时段内 + 不在延迟期。
主页"测试锁屏"按钮走完整序列（发真实邮件），testMode 下解锁后不会重新锁。
