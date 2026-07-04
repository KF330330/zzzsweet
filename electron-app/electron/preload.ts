import { contextBridge, ipcRenderer } from 'electron'

// 暴露安全的 API 给渲染进程
contextBridge.exposeInMainWorld('electronAPI', {
  auth: {
    syncTokens: (tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) =>
      ipcRenderer.invoke('auth:syncTokens', tokens),
    getTokens: () => ipcRenderer.invoke('auth:getTokens'),
    onTokensUpdated: (callback: (tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) => void) => {
      const listener = (_: unknown, tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) => callback(tokens)
      ipcRenderer.on('auth:tokensUpdated', listener)
      return () => ipcRenderer.removeListener('auth:tokensUpdated', listener)
    },
    // 渲染进程通知主进程"我这边遇到了 refresh 401"，主进程会弹 ExitConfirm session_recover 窗口
    sessionExpired: () => ipcRenderer.invoke('auth:sessionExpired'),
    // 信任邮箱授权码 - 申请：主进程会调后端 /auth/logout-challenge 给信任邮箱发码
    requestSessionRecover: (email: string) => ipcRenderer.invoke('auth:requestSessionRecover', email),
    // 信任邮箱授权码 - 验证：主进程会调后端 /auth/logout-verify，成功后写入新 token
    verifySessionRecover: (email: string, code: string) => ipcRenderer.invoke('auth:verifySessionRecover', { email, code }),
    clearLocalSettings: () => ipcRenderer.invoke('auth:clearLocalSettings')
  },
  password: {
    verify: (password: string) => ipcRenderer.invoke('password:verify', password),
    getStatus: () => ipcRenderer.invoke('password:getStatus'),
    resend: () => ipcRenderer.invoke('password:resend')
  },
  lock: {
    getState: () => ipcRenderer.invoke('lock:getState'),
    testLock: (minutes?: number) => ipcRenderer.invoke('lock:testLock', minutes),
    setDelay: (minutes: number) => ipcRenderer.invoke('lock:setDelay', minutes),
    isTestMode: () => ipcRenderer.invoke('lock:isTestMode'),
    getLockInfo: () => ipcRenderer.invoke('lock:getLockInfo'),
    getDelayStatus: () => ipcRenderer.invoke('lock:getDelayStatus'),
    getTestLockRemaining: () => ipcRenderer.invoke('lock:getTestLockRemaining')
  },
  settings: {
    get: () => ipcRenderer.invoke('settings:get'),
    save: (settings: unknown) => ipcRenderer.invoke('settings:save', settings),
    getAutoLaunch: () => ipcRenderer.invoke('settings:getAutoLaunch'),
    setAutoLaunch: (enabled: boolean) => ipcRenderer.invoke('settings:setAutoLaunch', enabled)
  },
  onboarding: {
    isCompleted: () => ipcRenderer.invoke('onboarding:isCompleted'),
    complete: () => ipcRenderer.invoke('onboarding:complete')
  },
  window: {
    close: () => ipcRenderer.send('window:close'),
    minimize: () => ipcRenderer.send('window:minimize')
  },
  reminder: {
    close: () => ipcRenderer.send('reminder:close')
  },
  app: {
    getVersion: () => ipcRenderer.invoke('app:getVersion'),
    getDeviceId: () => ipcRenderer.invoke('app:getDeviceId'),
    getUpdateState: () => ipcRenderer.invoke('app:getUpdateState'),
    checkForUpdates: () => ipcRenderer.invoke('app:checkForUpdates'),
    installUpdate: () => ipcRenderer.invoke('app:installUpdate'),
    onUpdateState: (callback: (payload: { state: string; info: { version: string; releaseNotes?: string } | null; progress: number }) => void) => {
      const listener = (_: unknown, payload: any) => callback(payload)
      ipcRenderer.on('app:updateState', listener)
      return () => ipcRenderer.removeListener('app:updateState', listener)
    },
    platform: process.platform
  },
  exit: {
    approveAndQuit: () => ipcRenderer.invoke('exit:approveAndQuit'),
    cancel: () => ipcRenderer.send('exit:cancel'),
    resendPassword: () => ipcRenderer.invoke('exit:resendPassword'),
    requestLogout: () => ipcRenderer.invoke('exit:requestLogout'),
    approveAndLogout: () => ipcRenderer.invoke('exit:approveAndLogout'),
    onLogoutApproved: (callback: () => void) => {
      const listener = () => callback()
      ipcRenderer.on('auth:logoutApproved', listener)
      return () => ipcRenderer.removeListener('auth:logoutApproved', listener)
    }
  },
  watchdog: {
    isInstalled: () => ipcRenderer.invoke('watchdog:isInstalled'),
    install: () => ipcRenderer.invoke('watchdog:install'),
    uninstall: () => ipcRenderer.invoke('watchdog:uninstall')
  },
  onLockStateChange: (callback: (state: string) => void) => {
    ipcRenderer.on('lock:stateChange', (_, state) => callback(state))
  },
  onDelayUpdate: (callback: (seconds: number) => void) => {
    ipcRenderer.on('password:delayUpdate', (_, seconds) => callback(seconds))
  }
})
