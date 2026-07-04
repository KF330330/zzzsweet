// 锁屏状态
export type LockState = 'idle' | 'locked' | 'unlocked'

// 设置（已移除 SMTP 配置，改为服务端发送邮件）
export interface Settings {
  enabled: boolean           // 是否启用锁定功能
  lockStartTime: string      // "23:00"
  lockEndTime: string        // "07:00"
  trustedEmail: string       // 信任邮箱
  motivationalQuotes: string[] // 励志语列表
  autoLaunch: boolean        // 开机自启动
  timezone: string           // 时区
  forcePreventQuit?: boolean // 强制限制退出（本地策略，仅 Electron 主进程读写）
  forcePreventQuitEnabledAt?: number | null
}

// 默认设置
export const defaultSettings: Settings = {
  enabled: true,
  lockStartTime: '23:00',
  lockEndTime: '07:00',
  trustedEmail: '',
  motivationalQuotes: [
    '早睡早起身体好',
    '放下手机，好好休息',
    '今天的疲惫，明天的精神',
    '好好睡觉，明天更好'
  ],
  autoLaunch: true,
  timezone: 'Asia/Shanghai',
  forcePreventQuit: false,
  forcePreventQuitEnabledAt: null
}

// 密码验证结果
export interface VerifyResult {
  success: boolean
  message: string
  failedAttempts: number
  isLocked: boolean
  remainingSeconds: number
}

// 密码状态
export interface PasswordStatus {
  date: string
  isSent: boolean
  sentAt: string | null
  retryCount: number
  canRetry: boolean
}

// 自动更新状态（electron-updater 驱动）
export type UpdateState = 'idle' | 'checking' | 'available' | 'downloading' | 'downloaded' | 'error'

export interface UpdateInfo {
  version: string
  releaseNotes?: string
}

export interface UpdateStatePayload {
  state: UpdateState
  info: UpdateInfo | null
  progress: number  // 0–100
}

// IPC API 类型
export interface ElectronAPI {
  auth: {
    syncTokens: (tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) => Promise<void>
    getTokens: () => Promise<{ accessToken: string; refreshToken: string; expiresAt: number } | null>
    onTokensUpdated: (callback: (tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) => void) => () => void
    sessionExpired: () => Promise<void>
    requestSessionRecover: (email: string) => Promise<{ success: boolean; error?: string }>
    verifySessionRecover: (email: string, code: string) => Promise<{ success: boolean; error?: string }>
    clearLocalSettings: () => Promise<void>
  }
  password: {
    verify: (password: string) => Promise<VerifyResult>
    getStatus: () => Promise<PasswordStatus>
    resend: () => Promise<{
      success: boolean
      error?: string
      cooldownRemainingSeconds?: number
      limitReached?: boolean
      resendUsed?: number
      resendLimit?: number
    }>
  }
  lock: {
    getState: () => Promise<LockState>
    testLock: (minutes?: number) => Promise<{ success: boolean; error?: string }>
    setDelay: (minutes: number) => Promise<void>
    isTestMode: () => Promise<boolean>
    getLockInfo: () => Promise<{ remainingMinutes: number; isNightLock: boolean }>
    getDelayStatus: () => Promise<{ isInDelay: boolean; delayUntilTime: string | null }>
    getTestLockRemaining: () => Promise<number>
  }
  settings: {
    get: () => Promise<Settings>
    save: (settings: Settings) => Promise<void>
    getAutoLaunch: () => Promise<boolean>
    setAutoLaunch: (enabled: boolean) => Promise<void>
  }
  onboarding: {
    isCompleted: () => Promise<boolean>
    complete: () => Promise<void>
  }
  window: {
    close: () => void
    minimize: () => void
  }
  reminder: {
    close: () => void
  }
  app: {
    getVersion: () => Promise<string>
    getDeviceId: () => Promise<string>
    getUpdateState: () => Promise<UpdateStatePayload>
    checkForUpdates: () => Promise<{ success: boolean }>
    installUpdate: () => Promise<{ success: boolean; reason?: string }>
    onUpdateState: (callback: (payload: UpdateStatePayload) => void) => () => void
    platform: string
  }
  exit: {
    approveAndQuit: () => Promise<void>
    cancel: () => void
    resendPassword: () => Promise<{ success: boolean; error?: string }>
    requestLogout: () => Promise<{ needsVerify: boolean }>
    approveAndLogout: () => Promise<void>
    onLogoutApproved: (callback: () => void) => () => void
  }
  watchdog: {
    isInstalled: () => Promise<boolean>
    install: () => Promise<{ success: boolean; error?: string; skipped?: boolean }>
    uninstall: () => Promise<{ success: boolean; error?: string }>
  }
  onLockStateChange: (callback: (state: LockState) => void) => void
  onDelayUpdate: (callback: (seconds: number) => void) => void
}

declare global {
  interface Window {
    electronAPI: ElectronAPI
  }
}
