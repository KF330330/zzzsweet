import { app, BrowserWindow, ipcMain, Tray, Menu, nativeImage, shell, dialog } from 'electron'
import path from 'path'
import { autoUpdater } from 'electron-updater'
import log from 'electron-log/main'

// dev/prod userData 隔离的 setPath 调用在 vite.config.ts 的 rollup banner 里完成，
// 不能放在这里——Rollup bundling 会把 main.ts 的 top-level 代码排到 bundle 最末尾，
// 比所有服务模块的 top-level 实例化更晚执行。

// 防止 stdout/stderr 管道断裂时崩溃（EPIPE：父进程关闭了管道读端）
process.stdout?.on('error', (err) => {
  if (err.code === 'EPIPE') return
  throw err
})
process.stderr?.on('error', (err) => {
  if (err.code === 'EPIPE') return
  throw err
})
import { PasswordService } from './services/PasswordService'
import { LockService } from './services/LockService'
import { SettingsService } from './services/SettingsService'
import { SchedulerService } from './services/SchedulerService'
import { WatchdogService } from './services/WatchdogService'
import { apiService } from './services/ApiService'

// 服务实例
let passwordService: PasswordService
let lockService: LockService
let settingsService: SettingsService
let schedulerService: SchedulerService
let watchdogService: WatchdogService

// 强制限制退出：是否已通过密码验证可放行此次 quit
// isQuitApproved=true 的唯二合法来源：
//   1. 用户输入正确的退出授权码（exit:approveAndQuit IPC handler）
//   2. autoUpdater 下载完成后 runInstallUpdate（用户主动点"立即更新" 或 update-downloaded 自动触发）
// 任何其他设 isQuitApproved=true 的代码路径都违反产品原则（无授权码静默退出锁屏保护）
let isQuitApproved = false

// watchdog 运行期自愈定时器：周期确保两只狗都在，对抗"运行中被 bootout 掉但没杀 App"的移除
let watchdogHealthTimer: ReturnType<typeof setInterval> | null = null

// 停止自愈定时器。授权退出/更新前必须先停，否则刚 uninstall 又被自愈重装（竞态）。
function stopWatchdogHealthTimer(): void {
  if (watchdogHealthTimer) {
    clearInterval(watchdogHealthTimer)
    watchdogHealthTimer = null
  }
}

// 锁屏期间下载完成的延迟安装标志：unlock 那一刻自动接力触发 runInstallUpdate
// 锁屏期间不能立即重启，因为那等于秒级解锁绕过锁屏保护
let pendingAutoUpdateOnUnlock = false

// 退出确认窗口实例
let exitConfirmWindow: BrowserWindow | null = null

// 退出确认窗口的目的：'quit' 退出软件 / 'logout' 退出登录
// 用于验证成功后区分回调路径（不复用 isQuitApproved）
let exitConfirmPurpose: 'quit' | 'logout' = 'quit'

// 发起 logout 验证的 webContents（验证通过后向其派发 auth:logoutApproved）
let pendingLogoutSender: Electron.WebContents | null = null

// 调度器启动控制：等待渲染进程首次同步 auth 状态后再启动
let schedulerStarted = false

// 窗口实例
let mainWindow: BrowserWindow | null = null
let lockWindows: BrowserWindow[] = []  // 多显示器锁屏窗口
let settingsWindow: BrowserWindow | null = null
let diaryWindow: BrowserWindow | null = null
let onboardingWindow: BrowserWindow | null = null
let reminderWindow: BrowserWindow | null = null
let emailFailedWindow: BrowserWindow | null = null
let tray: Tray | null = null

const isDev = process.env.NODE_ENV === 'development' || !app.isPackaged
const VITE_DEV_SERVER_URL = process.env.VITE_DEV_SERVER_URL || 'http://localhost:5173/'

// 安全模式：开发模式默认启用，ZZZSWEET_SAFE_MODE=0 可关闭（Layer 3 真实锁屏测试用）
// 生产环境永远不是安全模式
const isSafeMode = process.env.ZZZSWEET_SAFE_MODE !== '0' && isDev

// 当前版本
const currentVersion = app.getVersion()

// ===== 自动更新（electron-updater） =====
type UpdateState = 'idle' | 'checking' | 'available' | 'downloading' | 'downloaded' | 'error'
let updateState: UpdateState = 'idle'
let updateInfo: { version: string; releaseNotes?: string } | null = null
let downloadProgress = 0  // 0–100

log.transports.file.level = 'info'
// 把主进程所有 console.log/error 接入 electron-log 文件（~/Library/Logs/<app>/main.log），
// 用于打包后排查"锁屏触发→邮件发送失败"链路（用户环境无法看到 console 输出）
Object.assign(console, log.functions)
autoUpdater.logger = log
autoUpdater.autoDownload = true            // 检查到新版本自动后台下载
autoUpdater.autoInstallOnAppQuit = false   // 我们手动控制安装时机（避免被动重启时未卸 watchdog）

/**
 * 触发"立即更新并退出"流程。
 * 复用方：app:installUpdate IPC（设置页/托盘统一入口）。
 *
 * 关键约束：
 * - 锁屏期间禁止：kiosk + alwaysOnTop 会盖住 macOS dialog / Windows UAC
 * - 必须先 await watchdogService.uninstall() 完成（含 250ms settle）再 quit，否则
 *   launchd KeepAlive=true 会在 unload 与新版替换 .app 之间的窗口期把旧进程拉起
 * - 必须先 isQuitApproved=true，否则 before-quit 拦截器会挡住 quitAndInstall 触发的退出
 */
async function runInstallUpdate(): Promise<{ success: boolean; reason?: string }> {
  if (updateState !== 'downloaded') return { success: false, reason: 'not_downloaded' }
  if (lockService?.isLocked()) return { success: false, reason: 'locked' }

  stopWatchdogHealthTimer()
  try {
    await watchdogService?.uninstall()
    await new Promise(r => setTimeout(r, 250))
  } catch (err) {
    log.error('[updater] uninstall watchdog 失败:', err)
  }

  for (const w of BrowserWindow.getAllWindows()) {
    try { if (!w.isDestroyed()) w.setAlwaysOnTop(false) } catch {}
  }

  isQuitApproved = true

  // isSilent=false: Windows 用户看到 NSIS 安装界面；mac 静默替换
  // isForceRunAfter=true: 安装完成自动启动新版
  autoUpdater.quitAndInstall(false, true)

  return { success: true }
}

/**
 * 自动安装更新调度：update-downloaded 事件触发，无需用户主动点"立即更新"按钮
 * - 未锁屏 → 立即调 runInstallUpdate
 * - 锁屏中 → 设 pendingAutoUpdateOnUnlock=true，等 unlock 接力（解锁那一刻是合适交接点）
 *
 * 锁屏期间不能立即重启的原因：会绕过锁屏保护（秒级解锁），违反 ZzzSweet 核心产品原则
 */
async function tryAutoInstallUpdate() {
  if (lockService?.isLocked()) {
    console.log('[updater] 下载完成但当前锁屏中，等 unlock 后自动安装')
    pendingAutoUpdateOnUnlock = true
    return
  }
  console.log('[updater] 下载完成，立即自动安装')
  const result = await runInstallUpdate()
  console.log('[updater] 自动安装结果:', result)
}

function createMainWindow() {
  mainWindow = new BrowserWindow({
    width: 800,
    height: 600,
    show: false, // 主窗口隐藏，通过托盘访问
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  if (isDev) {
    mainWindow.loadURL(VITE_DEV_SERVER_URL)
  } else {
    mainWindow.loadFile(path.join(__dirname, '../dist/index.html'))
  }
}

/**
 * 为单个显示器创建锁屏窗口
 */
function createLockWindowForDisplay(display: Electron.Display, isPrimary: boolean): BrowserWindow {
  const { x, y, width, height } = display.bounds
  const isWindows = process.platform === 'win32'

  console.log(`[锁屏] 创建锁屏窗口: ${width}x${height} at (${x}, ${y}) ${isPrimary ? '(主屏)' : '(外接屏)'}`)

  const lockWindow = new BrowserWindow({
    width,
    height,
    x,
    y,
    fullscreen: !isSafeMode,
    simpleFullscreen: !isSafeMode && !isWindows, // macOS only
    kiosk: !isSafeMode && isWindows,             // Windows: kiosk 模式，隐藏任务栏
    alwaysOnTop: !isSafeMode,
    closable: isSafeMode,
    minimizable: isSafeMode,
    maximizable: false,
    skipTaskbar: !isSafeMode,
    resizable: false,
    frame: isSafeMode,
    transparent: false,
    backgroundColor: '#000000',
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  // 只在非安全模式下设置最高窗口级别
  if (!isSafeMode) {
    lockWindow.setAlwaysOnTop(true, 'screen-saver')
    lockWindow.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true })
  }

  // 主屏显示密码输入页面，外接屏只显示时间
  const route = isPrimary ? '#/lock' : '#/lock-secondary'
  const url = isDev ? `${VITE_DEV_SERVER_URL}${route}` : `file://${path.join(__dirname, '../dist/index.html')}${route}`
  lockWindow.loadURL(url)

  // 转发渲染进程日志到终端（关键！否则锁屏页面的 console.log 看不到）
  const displayLabel = isPrimary ? '主屏' : '外接屏'
  lockWindow.webContents.on('console-message', (_e, _level, message) => {
    console.log(`[锁屏渲染-${displayLabel}]`, message)
  })

  // 加载完成后显示
  lockWindow.once('ready-to-show', () => {
    console.log(`[锁屏] 窗口 ready-to-show: ${displayLabel}, id=${lockWindow.id}`)
    if (lockWindow && !lockWindow.isDestroyed()) {
      lockWindow.show()
      // 只聚焦主屏幕的窗口
      if (isPrimary) {
        lockWindow.focus()
      }
    }
  })

  // 防止失去焦点（仅主屏幕窗口，且非安全模式）
  if (isPrimary && !isSafeMode) {
    lockWindow.on('blur', () => {
      if (lockWindow && !lockWindow.isDestroyed()) {
        setTimeout(() => {
          if (lockWindow && !lockWindow.isDestroyed()) {
            lockWindow.focus()
            lockWindow.moveTop()
          }
        }, 100)
      }
    })
  }

  return lockWindow
}

function createLockWindows() {
  console.log(`[锁屏] createLockWindows() 被调用, 当前 lockWindows.length=${lockWindows.length}`)

  // 如果已有锁屏窗口，聚焦主屏幕的窗口
  if (lockWindows.length > 0) {
    const activeWindow = lockWindows.find(win => !win.isDestroyed())
    if (activeWindow) {
      console.log('[锁屏] 已有活跃锁屏窗口, 聚焦并返回')
      activeWindow.focus()
      return
    }
    console.log('[锁屏] lockWindows 中的窗口已全部销毁, 重新创建')
  }

  // 清理已销毁的窗口
  closeLockWindows()

  const { screen } = require('electron')
  const displays = screen.getAllDisplays()
  const primaryDisplay = screen.getPrimaryDisplay()

  console.log(`[锁屏] 检测到 ${displays.length} 个显示器`)

  displays.forEach((display: Electron.Display) => {
    const isPrimary = display.id === primaryDisplay.id
    const win = createLockWindowForDisplay(display, isPrimary)
    lockWindows.push(win)
  })

  // 安全模式：最多锁 3 分钟自动解锁
  if (isSafeMode) {
    setTimeout(() => {
      if (lockWindows.length > 0) {
        console.log('[安全模式] 3 分钟超时，自动解锁')
        closeLockWindows()
        lockService.reset()
      }
    }, 3 * 60 * 1000)
  }
}

/**
 * 锁屏期间注册全局快捷键拦截（Cmd+Q / Alt+F4）
 * 仅在 forcePreventQuit && !isSafeMode 时生效
 */
function registerLockGlobalShortcuts() {
  if (isSafeMode) return
  const settings = settingsService?.getSettings()
  if (!settings?.forcePreventQuit) return

  const { globalShortcut } = require('electron')
  try {
    globalShortcut.register('CommandOrControl+Q', () => {
      console.log('[强制限制退出] 锁屏期间拦截 Cmd+Q')
    })
    globalShortcut.register('Alt+F4', () => {
      console.log('[强制限制退出] 锁屏期间拦截 Alt+F4')
    })
    console.log('[强制限制退出] 锁屏期间已注册全局快捷键拦截')
  } catch (err) {
    console.error('[强制限制退出] 注册全局快捷键失败:', err)
  }
}

function unregisterLockGlobalShortcuts() {
  if (isSafeMode) return
  const { globalShortcut } = require('electron')
  try {
    globalShortcut.unregister('CommandOrControl+Q')
    globalShortcut.unregister('Alt+F4')
  } catch {
    // 未注册时 unregister 会报错，忽略
  }
}

function closeLockWindows() {
  console.log(`[锁屏] closeLockWindows() 被调用, lockWindows.length=${lockWindows.length}`)

  // 1. 关闭 lockWindows 数组中的窗口
  lockWindows.forEach((win, i) => {
    if (win && !win.isDestroyed()) {
      console.log(`[锁屏] 销毁窗口 [${i}] id=${win.id}, url=${win.webContents.getURL()}`)
      win.destroy()
    } else {
      console.log(`[锁屏] 窗口 [${i}] 已被销毁，跳过`)
    }
  })
  lockWindows = []

  // 2. 兜底：扫描所有窗口，关闭残留的锁屏窗口（防止数组引用丢失导致窗口泄漏）
  const allWindows = BrowserWindow.getAllWindows()
  console.log(`[锁屏] 兜底扫描: 共 ${allWindows.length} 个窗口`)
  allWindows.forEach(win => {
    if (win.isDestroyed()) return
    const url = win.webContents.getURL()
    if (url.includes('#/lock') || url.includes('#/lock-secondary')) {
      console.log('[锁屏] 发现残留锁屏窗口，强制关闭: id=', win.id, 'url=', url)
      win.destroy()
    }
  })
}

function showDurationPicker(): Promise<number | null> {
  return new Promise((resolve) => {
    const pickerWindow = new BrowserWindow({
      width: 380,
      height: 520,
      resizable: false,
      minimizable: false,
      maximizable: false,
      alwaysOnTop: true,
      frame: false,
      transparent: true,
      vibrancy: 'under-window',
      webPreferences: {
        preload: path.join(__dirname, 'duration-picker-preload.cjs'),
        contextIsolation: true,
        nodeIntegration: false
      }
    })

    const htmlPath = isDev
      ? path.join(__dirname, '../electron/duration-picker.html')
      : path.join(__dirname, 'duration-picker.html')

    pickerWindow.loadFile(htmlPath)

    let resolved = false
    const cleanup = () => {
      if (!resolved) {
        resolved = true
        resolve(null)
      }
      ipcMain.removeAllListeners('duration-picker:confirm')
      ipcMain.removeAllListeners('duration-picker:cancel')
    }

    ipcMain.once('duration-picker:confirm', (_, minutes: number) => {
      resolved = true
      resolve(minutes)
      if (pickerWindow && !pickerWindow.isDestroyed()) {
        pickerWindow.close()
      }
    })

    ipcMain.once('duration-picker:cancel', () => {
      if (pickerWindow && !pickerWindow.isDestroyed()) {
        pickerWindow.close()
      }
    })

    pickerWindow.on('closed', cleanup)
  })
}

function createSettingsWindow() {
  if (settingsWindow && !settingsWindow.isDestroyed()) {
    settingsWindow.focus()
    return
  }

  settingsWindow = new BrowserWindow({
    width: 500,
    height: 700,
    resizable: false,
    minimizable: false,
    maximizable: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  const url = isDev ? `${VITE_DEV_SERVER_URL}#/settings` : `file://${path.join(__dirname, '../dist/index.html')}#/settings`
  settingsWindow.loadURL(url)

  // 转发渲染进程日志到终端（仅转发有标记的日志）
  settingsWindow.webContents.on('console-message', (_e, _level, message) => {
    if (message.includes('[')) {
      console.log('[Settings渲染]', message)
    }
  })

  settingsWindow.on('closed', () => {
    settingsWindow = null
  })
}

function createDiaryWindow() {
  if (diaryWindow && !diaryWindow.isDestroyed()) {
    diaryWindow.focus()
    return
  }

  diaryWindow = new BrowserWindow({
    width: 900,
    height: 650,
    minWidth: 700,
    minHeight: 500,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  const url = isDev ? `${VITE_DEV_SERVER_URL}#/diary` : `file://${path.join(__dirname, '../dist/index.html')}#/diary`
  diaryWindow.loadURL(url)

  diaryWindow.on('closed', () => {
    diaryWindow = null
  })
}

function createOnboardingWindow() {
  if (onboardingWindow && !onboardingWindow.isDestroyed()) {
    onboardingWindow.focus()
    return
  }

  onboardingWindow = new BrowserWindow({
    width: 500,
    height: 650,
    resizable: false,
    minimizable: false,
    maximizable: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  const url = isDev ? `${VITE_DEV_SERVER_URL}#/onboarding` : `file://${path.join(__dirname, '../dist/index.html')}#/onboarding`
  onboardingWindow.loadURL(url)

  onboardingWindow.on('closed', () => {
    onboardingWindow = null
  })
}

function createReminderWindow(minutesLeft: number) {
  if (reminderWindow && !reminderWindow.isDestroyed()) {
    reminderWindow.focus()
    return
  }

  reminderWindow = new BrowserWindow({
    width: 420,
    height: 360,
    resizable: false,
    minimizable: false,
    maximizable: false,
    alwaysOnTop: true,
    skipTaskbar: false,
    frame: false,
    transparent: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  // 居中显示
  reminderWindow.center()

  const url = isDev
    ? `${VITE_DEV_SERVER_URL}#/reminder?minutes=${minutesLeft}`
    : `file://${path.join(__dirname, '../dist/index.html')}#/reminder?minutes=${minutesLeft}`
  reminderWindow.loadURL(url)

  reminderWindow.on('closed', () => {
    reminderWindow = null
  })
}

function showExitConfirmWindow(purpose: 'quit' | 'logout' | 'session_recover' = 'quit') {
  exitConfirmPurpose = purpose === 'session_recover' ? 'quit' : purpose

  if (exitConfirmWindow && !exitConfirmWindow.isDestroyed()) {
    exitConfirmWindow.focus()
    return
  }

  exitConfirmWindow = new BrowserWindow({
    width: 480,
    height: 380,
    useContentSize: true,
    resizable: false,
    minimizable: false,
    maximizable: false,
    alwaysOnTop: true,
    skipTaskbar: false,
    frame: false,
    transparent: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  exitConfirmWindow.center()

  let hash = '#/exit-confirm'
  if (purpose === 'logout') hash = '#/exit-confirm?purpose=logout'
  else if (purpose === 'session_recover') hash = '#/exit-confirm?purpose=session_recover'
  const url = isDev
    ? `${VITE_DEV_SERVER_URL}${hash}`
    : `file://${path.join(__dirname, '../dist/index.html')}${hash}`
  exitConfirmWindow.loadURL(url)

  exitConfirmWindow.on('closed', () => {
    exitConfirmWindow = null
  })
}

function createEmailFailedWindow() {
  if (emailFailedWindow && !emailFailedWindow.isDestroyed()) {
    emailFailedWindow.focus()
    return
  }

  emailFailedWindow = new BrowserWindow({
    width: 420,
    height: 350,
    useContentSize: true,
    resizable: false,
    minimizable: false,
    maximizable: false,
    alwaysOnTop: true,
    skipTaskbar: false,
    frame: false,
    transparent: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })

  emailFailedWindow.center()

  const url = isDev
    ? `${VITE_DEV_SERVER_URL}#/email-failed`
    : `file://${path.join(__dirname, '../dist/index.html')}#/email-failed`
  emailFailedWindow.loadURL(url)

  emailFailedWindow.on('closed', () => {
    emailFailedWindow = null
  })
}

function createTray() {
  // 创建托盘图标（模板图像，系统自动适配深色/浅色模式）
  // 打包后资源在 process.resourcesPath，开发时在项目目录
  const resourcePath = app.isPackaged
    ? path.join(process.resourcesPath, 'tray')
    : path.join(__dirname, '../resources/tray')
  const iconPath = path.join(resourcePath, 'iconTemplate.png')
  const icon = nativeImage.createFromPath(iconPath)
  icon.setTemplateImage(true)

  tray = new Tray(icon)
  updateTrayMenu()

  tray.setToolTip('ZzzSweet - 睡香香')
}

// 延迟状态菜单刷新定时器
let delayMenuTimer: NodeJS.Timeout | null = null

function updateTrayMenu() {
  if (!tray) return

  const menuItems: Electron.MenuItemConstructorOptions[] = []

  // 如果在延迟期，显示延迟状态和"立即锁定"按钮
  if (lockService.isInDelayPeriod()) {
    const delayTime = lockService.getDelayUntilTime()
    menuItems.push(
      {
        label: `⏳ 延迟中：${delayTime} 后重新锁定`,
        enabled: false
      },
      {
        label: '🔒 立即锁定',
        click: async () => {
          lockService.cancelDelay()
          console.log('[托盘] 用户取消延迟，立即锁定')

          const result = await apiService.sendDailyPassword()
          if (!result.success) {
            console.error('[托盘] 邮件发送失败，取消锁定:', result.error)
            return
          }
          passwordService.markAsSent()
          lockService.lock()
          createLockWindows()
          updateTrayMenu()
        }
      },
      { type: 'separator' }
    )

    // 启动定时器，每分钟刷新菜单更新状态
    if (!delayMenuTimer) {
      delayMenuTimer = setInterval(() => {
        if (!lockService.isInDelayPeriod()) {
          // 延迟结束，停止刷新
          if (delayMenuTimer) {
            clearInterval(delayMenuTimer)
            delayMenuTimer = null
          }
        }
        updateTrayMenu()
      }, 60 * 1000)
    }
  } else {
    // 不在延迟期，清除定时器
    if (delayMenuTimer) {
      clearInterval(delayMenuTimer)
      delayMenuTimer = null
    }
  }

  // 自动更新状态提示
  if (updateInfo && (updateState === 'available' || updateState === 'downloading')) {
    menuItems.push(
      {
        label: updateState === 'downloading'
          ? `🔄 下载中 ${downloadProgress}% (v${updateInfo.version})`
          : `🔄 正在下载新版本 v${updateInfo.version}`,
        enabled: false
      },
      { type: 'separator' }
    )
  } else if (updateInfo && updateState === 'downloaded') {
    menuItems.push(
      {
        label: `✅ 立即更新到 v${updateInfo.version}`,
        click: async () => {
          const r = await runInstallUpdate()
          if (!r.success) log.warn('[updater] 托盘触发安装失败:', r.reason)
        }
      },
      { type: 'separator' }
    )
  }

  menuItems.push(
    {
      label: '设置                              ',
      click: () => createSettingsWindow()
    },
    {
      label: '日记',
      click: () => createDiaryWindow()
    },
    {
      label: '测试锁屏',
      click: async () => {
        console.log('========== 测试锁屏开始 ==========')

        if (!apiService.isAuthenticated()) {
          console.log('[测试锁屏] 未登录，打开设置窗口')
          createSettingsWindow()
          return
        }

        // 弹出时长选择窗口
        const minutes = await showDurationPicker()
        if (minutes === null) {
          console.log('[测试锁屏] 用户取消')
          return
        }
        console.log(`[测试锁屏] 用户选择 ${minutes} 分钟`)

        // 通过后端 API 发送密码邮件（强制重发）
        console.log('[测试锁屏] 开始发送邮件...')
        const result = await apiService.sendDailyPassword()
        console.log('[测试锁屏] 发送结果:', result)

        if (!result.success) {
          console.error('[测试锁屏] 邮件发送失败:', result.error)
          return
        }

        // 邮件发送成功，锁定屏幕
        passwordService.markAsSent()
        console.log('[测试锁屏] 密码已发送到信任邮箱')

        // 设置测试模式，防止调度器自动解锁
        lockService.setTestMode(true)

        // 设置测试锁屏持续时长
        lockService.setTestLockDuration(minutes)

        console.log('[测试锁屏] 开始锁定屏幕...')
        lockService.lock()
        createLockWindows()
        updateTrayMenu()
        console.log('========== 测试锁屏完成 ==========')
      }
    },
    { type: 'separator' },
    {
      label: '退出',
      click: () => {
        const settings = settingsService.getSettings()
        if (settings.forcePreventQuit && !isSafeMode) {
          console.log('[退出] 强制限制退出已开启，弹出退出确认窗口')
          showExitConfirmWindow()
        } else {
          app.quit()
        }
      }
    }
  )

  const contextMenu = Menu.buildFromTemplate(menuItems)
  tray.setContextMenu(contextMenu)
}

// 初始化服务
async function initServices() {
  settingsService = new SettingsService()
  passwordService = new PasswordService()
  lockService = new LockService()
  watchdogService = new WatchdogService()
  schedulerService = new SchedulerService(
    settingsService,
    passwordService,
    lockService
  )

  // 状态变化时更新托盘
  lockService.onStateChange((state) => {
    console.log(`[Main] lockService 状态变化 → ${state}`)
    updateTrayMenu()
    // 通知所有窗口
    const allWins = BrowserWindow.getAllWindows()
    console.log(`[Main] 通知 ${allWins.length} 个窗口状态变化`)
    allWins.forEach(win => {
      if (!win.isDestroyed()) {
        win.webContents.send('lock:stateChange', state)
      }
    })

    if (state === 'locked') {
      console.log('[Main] → 调用 createLockWindows()')
      createLockWindows()
      registerLockGlobalShortcuts()
    } else if (state === 'unlocked' || state === 'idle') {
      console.log(`[Main] → 状态为 ${state}, 调用 closeLockWindows()`)
      closeLockWindows()
      unregisterLockGlobalShortcuts()

      // 锁屏期间下载完成的更新：接力执行（unlock 那一刻是合适交接点）
      if (pendingAutoUpdateOnUnlock && updateState === 'downloaded') {
        pendingAutoUpdateOnUnlock = false
        console.log('[updater] 检测到 unlock + 待安装的更新，触发自动安装')
        runInstallUpdate().catch(err => log.error('[updater] unlock 接力安装失败:', err))
      }
    }
  })

  // 测试锁屏到期自动解锁
  lockService.onTestLockAutoUnlock(() => {
    console.log('[Main] 测试锁屏定时到期，执行自动解锁')
    lockService.setTestMode(false)
    lockService.unlock()
    updateTrayMenu()
  })

  // 密码延迟更新（发送给所有锁屏窗口）
  passwordService.onDelayUpdate((seconds) => {
    lockWindows.forEach(win => {
      if (win && !win.isDestroyed()) {
        win.webContents.send('password:delayUpdate', seconds)
      }
    })
  })

  // 锁屏前提醒
  schedulerService.onReminder((minutesLeft) => {
    console.log(`[提醒] 创建提醒窗口，距离锁屏还有 ${minutesLeft} 分钟`)
    createReminderWindow(minutesLeft)
  })

  // 邮件发送全部失败，锁屏取消通知
  schedulerService.onEmailFailed(() => {
    console.error('[调度] 邮件发送全部失败，本次锁屏已取消')
    createEmailFailedWindow()
  })

  // 注意：调度器启动和恢复锁屏逻辑已移至 startSchedulerIfNeeded()
  // 等待渲染进程首次同步 auth 状态后再启动，防止使用 electron-store 中的旧 token 误触发锁屏

  // 超时保底：30 秒后如果渲染进程仍未同步，强制启动调度器
  setTimeout(() => {
    if (!schedulerStarted) {
      console.log('[Main] 渲染进程 30 秒内未同步 auth 状态，超时启动调度器')
      startSchedulerIfNeeded()
    }
  }, 30_000)
}

/**
 * 启动调度器（仅执行一次）
 * 在渲染进程首次同步 auth 状态后调用，确保主进程 token 与渲染进程一致
 */
async function startSchedulerIfNeeded() {
  if (schedulerStarted) return
  schedulerStarted = true

  console.log('[Main] startSchedulerIfNeeded: authenticated=', apiService.isAuthenticated())

  // 恢复锁定状态（防止重启绕过锁屏）
  const settings = settingsService.getSettings()
  if (settings.enabled && apiService.isAuthenticated()) {
    const restored = lockService.restoreState(settings.lockStartTime, settings.lockEndTime)
    if (restored) {
      // 先发送邮件，成功才恢复锁屏
      const result = await apiService.sendDailyPassword()
      if (result.success) {
        passwordService.markAsSent()
        console.log('启动恢复锁屏：密码已发送')
        createLockWindows()
        updateTrayMenu()
      } else {
        console.error('启动恢复锁屏：邮件发送失败，取消锁屏', result.error)
        lockService.reset()
      }
    }
  }

  // 启动调度器
  schedulerService.start()
  console.log('[Main] 调度器已启动')
}

// 注册 IPC 处理器
function registerIPC() {
  // 密码验证
  ipcMain.handle('password:verify', async (_, password: string) => {
    const result = passwordService.verify(password)

    if (result.isCorrect) {
      // 关闭测试模式
      lockService.setTestMode(false)
      lockService.unlock()
    }

    return result
  })

  // 密码状态
  ipcMain.handle('password:getStatus', async () => {
    return {
      sent: passwordService.isPasswordSent(),
      date: new Date().toISOString().split('T')[0]
    }
  })

  // 重发密码邮件（带 1 分钟冷却）
  ipcMain.handle('password:resend', async () => {
    console.log('[Main IPC] password:resend 触发')
    const result = await apiService.resendPassword()
    console.log('[Main IPC] resend 返回:', result)
    return result
  })

  // 锁屏状态
  ipcMain.handle('lock:getState', async () => {
    return lockService.getState()
  })

  // 测试锁屏
  ipcMain.handle('lock:testLock', async (_, minutes?: number) => {
    console.log(`========== IPC 测试锁屏开始 (${minutes} 分钟) ==========`)

    if (!apiService.isAuthenticated()) {
      console.log('[IPC 测试锁屏] 未登录')
      return { success: false, error: '请先登录后再测试锁屏' }
    }

    // 通过后端 API 发送密码邮件
    console.log('[IPC 测试锁屏] 开始发送邮件...')
    const result = await apiService.sendDailyPassword()
    console.log('[IPC 测试锁屏] 发送结果:', result)

    if (!result.success) {
      console.error('[IPC 测试锁屏] 邮件发送失败:', result.error)
      // 邮件发送失败，不锁定屏幕
      return { success: false, error: result.error }
    }

    // 邮件发送成功，锁定屏幕
    passwordService.markAsSent()
    console.log('[IPC 测试锁屏] 密码已发送到信任邮箱')

    // 设置测试模式，防止调度器自动解锁
    lockService.setTestMode(true)

    // 设置测试锁屏持续时长
    if (minutes && minutes > 0) {
      lockService.setTestLockDuration(minutes)
    }

    console.log('[IPC 测试锁屏] 开始锁定屏幕...')
    lockService.lock()
    createLockWindows()
    updateTrayMenu()
    console.log('========== IPC 测试锁屏完成 ==========')

    return { success: true }
  })

  // 检查是否为测试模式
  ipcMain.handle('lock:isTestMode', async () => {
    return lockService.isInTestMode()
  })

  // 获取测试锁屏剩余秒数
  ipcMain.handle('lock:getTestLockRemaining', async () => {
    return lockService.getTestLockRemaining()
  })

  // 获取锁屏剩余时间和是否夜间锁屏
  ipcMain.handle('lock:getLockInfo', async () => {
    const settings = settingsService.getSettings()
    const now = new Date()

    // 计算剩余分钟数（到 lockEndTime）
    // 先判断当前是否还在锁定时段内，不在则剩余为 0
    const inLockPeriod = LockService.shouldLockAt(now, settings.lockStartTime, settings.lockEndTime)
    let remainingMinutes = 0
    if (inLockPeriod) {
      const [endH, endM] = settings.lockEndTime.split(':').map(Number)
      const end = new Date(now)
      end.setHours(endH, endM, 0, 0)
      if (end <= now) end.setDate(end.getDate() + 1)
      remainingMinutes = Math.max(0, Math.floor((end.getTime() - now.getTime()) / 60000))
    }

    return { remainingMinutes }
  })

  // 获取延迟状态
  ipcMain.handle('lock:getDelayStatus', async () => {
    // 自动跳过（剩余 ≤ 5 分钟）的延迟不在设置页显示
    if (lockService.isAutoDismissed()) {
      return { isInDelay: false, delayUntilTime: null }
    }
    const isInDelay = lockService.isInDelayPeriod()
    const delayUntilTime = lockService.getDelayUntilTime()
    return { isInDelay, delayUntilTime }
  })

  // 设置延迟锁定
  ipcMain.handle('lock:setDelay', async (_, minutes: number) => {
    const isAutoDismiss = minutes === -1
    const actualMinutes = isAutoDismiss ? 0 : minutes
    console.log(`[Main IPC] lock:setDelay 收到: minutes=${minutes}, autoDismiss=${isAutoDismiss}, testMode=${lockService.isInTestMode()}`)
    // 测试模式下不设置延迟（测试锁屏解锁不应影响正式的调度锁屏）
    if (!lockService.isInTestMode()) {
      const settings = settingsService.getSettings()
      lockService.setDelayLock(actualMinutes, settings.lockEndTime)
      lockService.setAutoDismissed(isAutoDismiss)
      console.log('[Main IPC] setDelayLock 完成')
    } else {
      console.log('[Main IPC] 测试模式，跳过 setDelayLock')
    }
    // 关闭测试模式
    lockService.setTestMode(false)
    console.log('[Main IPC] setTestMode(false) 完成')
    // 设置状态为 idle
    lockService.unlock()
    console.log('[Main IPC] unlock() 完成')
    updateTrayMenu()
  })

  // 同步 token（渲染进程登录 / 登出 / refresh 等"渲染端拿到了新值"的场景调用）
  // ⚠️ syncTokensFromRenderer 内部已加 expiresAt 防御，旧 token 不会覆盖主进程的新 token
  ipcMain.handle('auth:syncTokens', async (_, tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) => {
    console.log('[Main] 同步 token:', tokens ? '有' : '无', ', schedulerStarted=', schedulerStarted)
    apiService.syncTokensFromRenderer(tokens)

    // 渲染进程首次同步 auth 状态 → 启动调度器
    if (!schedulerStarted) {
      console.log('[Main] 收到渲染进程首次 auth 同步，启动调度器')
      await startSchedulerIfNeeded()
    }
  })

  // 渲染进程启动时拉取主进程权威 token（替代之前"渲染读 localStorage 推给主进程"的反向路径）
  // 同时兜底启动调度器：原来调度器启动挂在 auth:syncTokens 上，现在渲染启动改走 getTokens，要把启动副作用迁移过来
  ipcMain.handle('auth:getTokens', async () => {
    if (!schedulerStarted) {
      console.log('[Main] 收到 auth:getTokens 首次拉取，启动调度器')
      await startSchedulerIfNeeded()
    }
    return apiService.getTokens()
  })

  // 获取设置
  ipcMain.handle('settings:get', async () => {
    return settingsService.getSettings()
  })

  // 检查引导是否完成
  ipcMain.handle('onboarding:isCompleted', async () => {
    return settingsService.isOnboardingCompleted()
  })

  // 标记引导完成
  ipcMain.handle('onboarding:complete', async () => {
    settingsService.completeOnboarding()
  })

  // 保存设置
  ipcMain.handle('settings:save', async (_, settings) => {
    // 保留本地字段，避免渲染进程从后端同步 settings 时覆盖掉它们
    // （后端 schema 不存这些字段，渲染层 loadSettings 会丢失）
    // 仅当传入对象没显式带这些字段时才保留——用户主动切换时显式传 true/false 不会被吞
    const currentSettings = settingsService.getSettings()
    settings.onboardingCompleted = currentSettings.onboardingCompleted
    if (!('forcePreventQuit' in settings)) {
      settings.forcePreventQuit = currentSettings.forcePreventQuit
    }
    if (!('forcePreventQuitEnabledAt' in settings)) {
      settings.forcePreventQuitEnabledAt = currentSettings.forcePreventQuitEnabledAt
    }
    // trustedEmail 防护：传入为空但磁盘已有非空值时拒绝清空
    // 渲染层多个 save 路径会 spread 整个 store 过来，store 在 loadSettings 之前 / 后端为空 / 边界场景下
    // trustedEmail 可能是 ''，会把磁盘里用户主动验证设置过的值意外擦掉，导致 SchedulerService 检测到
    // !settings.trustedEmail 直接 return 不锁屏。仅 logout 通过专用 auth:clearLocalSettings 才能清空磁盘。
    if (!settings.trustedEmail && currentSettings.trustedEmail) {
      console.log('[Main] settings:save 保留 trustedEmail，拒绝把磁盘已有值覆盖成空')
      settings.trustedEmail = currentSettings.trustedEmail
    }
    // 锁定时间变更时清除旧的延迟，防止旧延迟阻止新的锁屏
    if (settings.lockStartTime !== currentSettings.lockStartTime || settings.lockEndTime !== currentSettings.lockEndTime) {
      console.log('[Main] 锁定时间已变更，清除旧延迟和邮件失败标记')
      lockService.clearDelay()
      schedulerService.resetEmailFailedFlag()
    }
    settingsService.saveSettings(settings)
    updateTrayMenu()
  })

  // 登出专用：明确清空本地敏感字段（绕过 settings:save 的 trustedEmail 防护）
  ipcMain.handle('auth:clearLocalSettings', async () => {
    const current = settingsService.getSettings()
    settingsService.saveSettings({
      ...current,
      trustedEmail: '',
    })
    console.log('[Main] auth:clearLocalSettings 已清空磁盘 trustedEmail')
  })

  // 获取开机启动状态
  ipcMain.handle('settings:getAutoLaunch', async () => {
    return app.getLoginItemSettings().openAtLogin
  })

  // 设置开机启动
  ipcMain.handle('settings:setAutoLaunch', async (_, enabled: boolean) => {
    app.setLoginItemSettings({
      openAtLogin: enabled,
      openAsHidden: true  // macOS: 启动时隐藏窗口
    })
  })

  // 版本与更新
  ipcMain.handle('app:getVersion', async () => {
    return currentVersion
  })

  ipcMain.handle('app:getDeviceId', async () => {
    return apiService.getDeviceId()
  })

  ipcMain.handle('app:getUpdateState', async () => {
    return { state: updateState, info: updateInfo, progress: downloadProgress }
  })

  ipcMain.handle('app:checkForUpdates', async () => {
    try {
      await autoUpdater.checkForUpdates()
      return { success: true }
    } catch (err) {
      log.error('[updater] manual checkForUpdates 失败:', err)
      return { success: false }
    }
  })

  ipcMain.handle('app:installUpdate', async () => {
    return runInstallUpdate()
  })

  // 窗口控制
  ipcMain.on('window:close', (event) => {
    const win = BrowserWindow.fromWebContents(event.sender)
    if (win) win.close()
  })

  ipcMain.on('window:minimize', (event) => {
    const win = BrowserWindow.fromWebContents(event.sender)
    if (win) win.minimize()
  })

  // 关闭提醒窗口（reminder 和 emailFailed 共用）
  ipcMain.on('reminder:close', (event) => {
    const win = BrowserWindow.fromWebContents(event.sender)
    if (win && !win.isDestroyed()) {
      win.close()
    }
  })

  // ===== 强制限制退出相关 IPC =====

  // 退出确认：用户输入了正确密码 → 放行 quit
  ipcMain.handle('exit:approveAndQuit', async () => {
    console.log('[强制限制退出] 密码验证通过，放行退出')
    isQuitApproved = true
    stopWatchdogHealthTimer()
    // 卸载 watchdog 防止 launchd 立刻拉起
    try {
      await watchdogService?.uninstall()
    } catch (err) {
      console.error('[强制限制退出] 卸载 watchdog 失败（继续退出）:', err)
    }
    // 关闭退出确认窗口
    if (exitConfirmWindow && !exitConfirmWindow.isDestroyed()) {
      exitConfirmWindow.close()
    }
    // 退出码 0 → launchd 不会重启
    app.exit(0)
  })

  // 取消退出
  ipcMain.on('exit:cancel', () => {
    console.log('[强制限制退出] 用户取消退出')
    pendingLogoutSender = null
    if (exitConfirmWindow && !exitConfirmWindow.isDestroyed()) {
      exitConfirmWindow.close()
    }
  })

  // 退出登录请求：开启 forcePreventQuit 时，强制走密码验证
  ipcMain.handle('exit:requestLogout', (event) => {
    const settings = settingsService?.getSettings()
    if (!settings?.forcePreventQuit || isSafeMode) {
      // 未开启 / safe mode → 让 renderer 走原直接登出流程
      return { needsVerify: false }
    }
    pendingLogoutSender = event.sender
    showExitConfirmWindow('logout')
    return { needsVerify: true }
  })

  // 退出确认：用户输入了正确密码 → 放行 logout（不退出软件）
  ipcMain.handle('exit:approveAndLogout', () => {
    console.log('[强制限制退出] 密码验证通过，放行登出')
    if (exitConfirmWindow && !exitConfirmWindow.isDestroyed()) {
      exitConfirmWindow.close()
    }
    if (pendingLogoutSender && !pendingLogoutSender.isDestroyed()) {
      pendingLogoutSender.send('auth:logoutApproved')
    }
    pendingLogoutSender = null
  })

  // 退出确认窗口：发送退出授权码邮件（purpose=exit，后端切换邮件文案）
  ipcMain.handle('exit:resendPassword', async () => {
    if (!apiService.isAuthenticated()) {
      return { success: false, error: '未登录，无法发送邮件' }
    }
    const result = await apiService.sendDailyPassword('exit')
    if (result.success) {
      passwordService.markAsSent()
    }
    return result
  })

  // 守护进程：是否安装
  ipcMain.handle('watchdog:isInstalled', async () => {
    return watchdogService?.isInstalled() ?? false
  })

  // 守护进程：安装
  ipcMain.handle('watchdog:install', async () => {
    if (isSafeMode) {
      console.log('[Watchdog] 安全模式，跳过 install')
      return { success: true, skipped: true }
    }
    try {
      await watchdogService.install()
      return { success: true }
    } catch (err) {
      return { success: false, error: err instanceof Error ? err.message : String(err) }
    }
  })

  // 守护进程：卸载
  ipcMain.handle('watchdog:uninstall', async () => {
    try {
      await watchdogService.uninstall()
      return { success: true }
    } catch (err) {
      return { success: false, error: err instanceof Error ? err.message : String(err) }
    }
  })

  // ===== 登录态恢复（session_recover）IPC =====
  // refresh token 真正失效时，不再静默 clearTokens，而是走"信任邮箱授权码"闸门

  // 主进程 ApiService 自己 refresh 401 时（如 SchedulerService 触发的）调此回调
  apiService.onSessionExpired(() => {
    console.log('[Main] apiService sessionExpired → 弹 ExitConfirm(session_recover)')
    showExitConfirmWindow('session_recover')
  })

  // 渲染进程 ApiClient 自己 refresh 401 时（如 authStore.checkAuth 触发的）通过此 IPC 通知
  ipcMain.handle('auth:sessionExpired', async () => {
    console.log('[Main] 渲染进程通知 sessionExpired → 弹 ExitConfirm(session_recover)')
    showExitConfirmWindow('session_recover')
  })

  // 申请登录态恢复授权码：调后端 /auth/logout-challenge 给信任邮箱发码
  ipcMain.handle('auth:requestSessionRecover', async (_, email: string) => {
    console.log('[Main] auth:requestSessionRecover email=', email)
    return apiService.requestSessionRecover(email)
  })

  // 验证授权码：调后端 /auth/logout-verify，成功后写入新 token（apiService 内部会 broadcast 给所有渲染进程）
  ipcMain.handle('auth:verifySessionRecover', async (_, payload: { email: string; code: string }) => {
    console.log('[Main] auth:verifySessionRecover email=', payload.email)
    const result = await apiService.verifySessionRecover(payload.email, payload.code)
    if (result.success) {
      // 关闭 ExitConfirm 窗口
      if (exitConfirmWindow && !exitConfirmWindow.isDestroyed()) {
        exitConfirmWindow.close()
      }
    }
    return result
  })
}

// 应用启动
app.whenReady().then(async () => {
  console.log(`[Main] isDev=${isDev}, isSafeMode=${isSafeMode}`)

  // 生产环境封杀 DevTools。锁屏/主窗口的 preload 暴露了 lock.setDelay 等"密码验证通过后"
  // 才该调用的解锁类 IPC；一旦能打开开发者工具控制台，即可执行 window.electronAPI.lock.setDelay(0)
  // 无密码直接解锁，绕过整个锁屏。此监听在建任何窗口前注册，覆盖全部当前及后续窗口（含锁屏窗口）。
  // 开发环境保留 DevTools（Layer 2/3 调试依赖）。
  if (!isDev) {
    app.on('web-contents-created', (_event, contents) => {
      contents.on('devtools-opened', () => {
        contents.closeDevTools()
      })
      contents.on('before-input-event', (event, input) => {
        const key = (input.key || '').toLowerCase()
        const mod = input.control || input.meta
        if (
          (mod && input.shift && key === 'i') ||   // Ctrl/Cmd+Shift+I
          (input.meta && input.alt && key === 'i') ||  // Cmd+Opt+I (macOS)
          key === 'f12'
        ) {
          event.preventDefault()
        }
      })
    })
  }

  await initServices()
  registerIPC()
  createMainWindow()
  createTray()

  // 监听显示器变化和系统唤醒，锁屏状态下重建锁屏窗口（修复合盖开盖后外接屏锁屏消失）
  const { screen: electronScreen, powerMonitor } = require('electron')

  // 防闪露重建：先创建新窗口，等全部就绪后再销毁旧窗口
  function rebuildLockWindows() {
    const { screen } = require('electron')
    const displays = screen.getAllDisplays()
    const primaryDisplay = screen.getPrimaryDisplay()
    const oldWindows = [...lockWindows]

    console.log(`[Main] 防闪露重建: 创建 ${displays.length} 个新窗口，保留 ${oldWindows.length} 个旧窗口`)

    const newWindows: BrowserWindow[] = []
    let readyCount = 0

    displays.forEach((display: Electron.Display) => {
      const isPrimary = display.id === primaryDisplay.id
      const win = createLockWindowForDisplay(display, isPrimary)
      newWindows.push(win)

      // 劫持 ready-to-show：等所有新窗口都就绪后，一起显示并销毁旧窗口
      // createLockWindowForDisplay 已注册了 ready-to-show 中的 show()，这里额外监听
      win.webContents.once('did-finish-load', () => {
        readyCount++
        console.log(`[Main] 新窗口就绪 ${readyCount}/${displays.length}`)
        if (readyCount >= displays.length) {
          // 所有新窗口就绪，销毁旧窗口
          console.log(`[Main] 全部就绪，销毁 ${oldWindows.length} 个旧窗口`)
          oldWindows.forEach(w => {
            if (w && !w.isDestroyed()) w.destroy()
          })
        }
      })
    })

    // 替换引用
    lockWindows = newWindows

    // 兜底：3秒后如果还没全部就绪，强制销毁旧窗口
    setTimeout(() => {
      oldWindows.forEach(w => {
        if (w && !w.isDestroyed()) {
          console.log('[Main] 兜底销毁旧窗口')
          w.destroy()
        }
      })
    }, 3000)
  }

  electronScreen.on('display-added', () => {
    console.log('[Main] 检测到新显示器连接')
    if (lockService.isLocked()) {
      rebuildLockWindows()
    }
  })

  electronScreen.on('display-removed', () => {
    console.log('[Main] 检测到显示器断开')
    if (lockService.isLocked()) {
      rebuildLockWindows()
    }
  })

  powerMonitor.on('resume', () => {
    console.log('[Main] 系统从睡眠中恢复')
    if (!lockService.isLocked()) return

    const forceLockWindowsToFront = () => {
      const aliveWindows = lockWindows.filter(win => !win.isDestroyed())
      if (aliveWindows.length === 0) return false
      aliveWindows.forEach(win => {
        win.show()
        if (!isSafeMode) {
          win.setFullScreen(true)
          win.setAlwaysOnTop(true, 'screen-saver')
          win.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true })
        }
        win.moveTop()
      })
      aliveWindows[0]?.focus()
      return true
    }

    // 立即拉回一次
    if (!forceLockWindowsToFront()) {
      console.log('[Main] 锁屏窗口已全部销毁，重建')
      closeLockWindows()
      createLockWindows()
      return
    }

    // macOS 唤醒后窗口状态恢复有延迟，持续强制拉回 3 秒
    console.log('[Main] 开始持续强制锁屏窗口置顶（3秒）')
    let count = 0
    const interval = setInterval(() => {
      count++
      if (count >= 15 || !lockService.isLocked()) {
        clearInterval(interval)
        console.log('[Main] 停止强制置顶')
        return
      }
      forceLockWindowsToFront()
    }, 200)
  })

  // 自动更新事件 → 广播给所有渲染进程 + 刷新托盘菜单
  function broadcastUpdate() {
    const payload = { state: updateState, info: updateInfo, progress: downloadProgress }
    for (const w of BrowserWindow.getAllWindows()) {
      if (!w.isDestroyed()) w.webContents.send('app:updateState', payload)
    }
    updateTrayMenu()
  }

  autoUpdater.on('checking-for-update', () => {
    log.info('[updater] checking-for-update')
    updateState = 'checking'
    broadcastUpdate()
  })
  autoUpdater.on('update-available', (info) => {
    log.info('[updater] update-available:', info.version)
    updateState = 'available'
    updateInfo = {
      version: info.version,
      releaseNotes: typeof info.releaseNotes === 'string' ? info.releaseNotes : ''
    }
    broadcastUpdate()
  })
  autoUpdater.on('update-not-available', () => {
    log.info('[updater] update-not-available')
    updateState = 'idle'
    broadcastUpdate()
  })
  autoUpdater.on('error', (err) => {
    log.error('[updater] error:', err)
    updateState = 'error'
    broadcastUpdate()
  })
  autoUpdater.on('download-progress', (p) => {
    updateState = 'downloading'
    downloadProgress = Math.round(p.percent)
    broadcastUpdate()
  })
  autoUpdater.on('update-downloaded', (info) => {
    log.info('[updater] update-downloaded:', info.version)
    updateState = 'downloaded'
    updateInfo = {
      version: info.version,
      releaseNotes: typeof info.releaseNotes === 'string' ? info.releaseNotes : (updateInfo?.releaseNotes ?? '')
    }
    broadcastUpdate()
    // 自动触发安装（退出闸门唯一例外）；锁屏中会延迟到 unlock 接力
    tryAutoInstallUpdate()
  })

  // 启动 5 秒后首次检查；之后每 4 小时一次
  setTimeout(() => {
    autoUpdater.checkForUpdates().catch(err => log.error('[updater] checkForUpdates 失败:', err))
  }, 5000)
  setInterval(() => {
    autoUpdater.checkForUpdates().catch(err => log.error('[updater] checkForUpdates 失败:', err))
  }, 4 * 60 * 60 * 1000)

  // 安全模式：注册逃生机制
  if (isSafeMode) {
    const { globalShortcut } = require('electron')
    const fs = require('fs')

    // 逃生机制 1: 快捷键 Ctrl+Shift+Alt+Escape
    globalShortcut.register('CommandOrControl+Shift+Alt+Escape', () => {
      console.log('[安全模式] 紧急解锁快捷键触发!')
      closeLockWindows()
      lockService.reset()
    })

    // 逃生机制 2: 文件触发器（另一个终端执行 touch ~/.zzzsweet-emergency-unlock）
    const emergencyFile = path.join(app.getPath('home'), '.zzzsweet-emergency-unlock')
    setInterval(() => {
      if (fs.existsSync(emergencyFile)) {
        console.log('[安全模式] 检测到紧急解锁文件!')
        closeLockWindows()
        lockService.reset()
        try { fs.unlinkSync(emergencyFile) } catch {}
      }
    }, 2000)

    console.log('[安全模式] 已启用 — 快捷键: Ctrl+Shift+Alt+Esc | 文件: touch ~/.zzzsweet-emergency-unlock')
  }

  // 首次启动时自动打开引导窗口
  const onboardingDone = settingsService.isOnboardingCompleted()
  console.log('[Main] onboardingCompleted =', onboardingDone, ', settings =', JSON.stringify(settingsService.getSettings()))
  if (!onboardingDone) {
    console.log('[Main] → 创建 onboarding 窗口')
    createOnboardingWindow()
  } else {
    console.log('[Main] → onboarding 已完成, 跳过')
  }

  // 同步开机启动设置（默认开启）
  const settings = settingsService.getSettings()
  const currentAutoLaunch = app.getLoginItemSettings().openAtLogin
  if (settings.autoLaunch !== currentAutoLaunch) {
    app.setLoginItemSettings({
      openAtLogin: settings.autoLaunch,
      openAsHidden: true
    })
  }

  // 强制限制退出：启动时容灾——若策略开启但 plist 缺失/路径漂移，重新安装
  if (settings.forcePreventQuit && !isSafeMode) {
    try {
      await watchdogService.install()
      console.log('[强制限制退出] 启动容灾：watchdog 已就位')
    } catch (err) {
      console.error('[强制限制退出] 启动容灾安装 watchdog 失败:', err)
    }
  }

  // 运行期自愈：每 4 秒确保两只狗都已加载。对抗"运行中被 launchctl bootout 掉一只/两只但
  // 没杀主进程"的手动移除——存活的主进程会秒级把缺失的 agent 重建 + load 回来。
  // 每 tick 读当前设置，故运行时开启 forcePreventQuit 也能被覆盖；safe mode / 已授权退出时不干活。
  if (!isSafeMode) {
    watchdogHealthTimer = setInterval(() => {
      if (isQuitApproved) return
      if (!settingsService.getSettings().forcePreventQuit) return
      watchdogService.ensureHealthy().catch((err) =>
        console.error('[强制限制退出] watchdog 自愈异常:', err)
      )
    }, 4000)
  }

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      createMainWindow()
    }
  })
})

// 应用退出
app.on('window-all-closed', () => {
  // macOS 上保持应用运行（托盘模式）
  if (process.platform !== 'darwin') {
    app.quit()
  }
})

app.on('before-quit', (event) => {
  const settings = settingsService?.getSettings()
  if (settings?.forcePreventQuit && !isSafeMode && !isQuitApproved) {
    console.log('[强制限制退出] 拦截 before-quit，弹出退出确认窗口')
    event.preventDefault()
    showExitConfirmWindow()
    return
  }
  schedulerService?.stop()
})
