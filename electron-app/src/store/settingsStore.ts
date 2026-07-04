import { create } from 'zustand'
import type { Settings } from '../types'
import { defaultSettings } from '../types'
import { apiClient } from '../services/api'

interface SettingsStore {
  settings: Settings
  originalSettings: Settings
  isLoading: boolean
  isDirty: boolean

  // Actions
  loadSettings: () => Promise<void>
  updateSettings: (partial: Partial<Settings>) => void
  saveSettings: () => Promise<void>

  // 独立保存方法
  saveGeneralSettings: (enabled: boolean) => Promise<{ success: boolean; error?: string }>
  saveQuotesSettings: (quotes: string[]) => Promise<{ success: boolean; error?: string }>
  saveTimeSettings: (lockStartTime: string, lockEndTime: string) => Promise<{ success: boolean; error?: string }>

  // 需要验证码的设置
  hasSecureSettingsChanged: () => boolean
  requestAuthCode: (targetEmail?: string) => Promise<{ success: boolean; error?: string }>
  verifyAndSaveSecure: (code: string, fields: { lockStartTime?: string; lockEndTime?: string; enabled?: boolean; trustedEmail?: string }) => Promise<{ success: boolean; error?: string }>

  // 废弃
  hasTimeSettingsChanged: () => boolean
  verifyAndSave: (code: string) => Promise<{ success: boolean; error?: string }>
}

export const useSettingsStore = create<SettingsStore>((set, get) => ({
  settings: defaultSettings,
  originalSettings: defaultSettings,
  isLoading: false,
  isDirty: false,

  loadSettings: async () => {
    set({ isLoading: true })
    try {
      // 从后端 API 获取设置
      const response = await apiClient.get<{
        lock_start_time: string
        lock_end_time: string
        enabled: boolean
        trusted_email: string | null
        timezone: string
        motivational_quotes: string[]
      }>('/settings')

      if (response.success && response.data) {
        const settings: Settings = {
          lockStartTime: response.data.lock_start_time,
          lockEndTime: response.data.lock_end_time,
          enabled: response.data.enabled,
          trustedEmail: response.data.trusted_email || '',  // null 转为空字符串
          timezone: response.data.timezone,
          motivationalQuotes: response.data.motivational_quotes,
          autoLaunch: defaultSettings.autoLaunch, // 本地设置
        }

        // 获取本地自启动设置
        if (window.electronAPI?.settings?.getAutoLaunch) {
          settings.autoLaunch = await window.electronAPI.settings.getAutoLaunch()
        }

        // 同步设置到主进程（用于锁屏调度器）—— 非对称同步：
        //   后端 trusted_email 非空 → 全量写盘（修 logout-login 后磁盘不恢复的 UX 坑）
        //   后端为空 / null         → 保留磁盘原值（防 backend transient bug 把已设值清空）
        // 真正的清空通道是 logout 走 auth:clearLocalSettings 专用 IPC
        if (window.electronAPI?.settings?.save) {
          if (settings.trustedEmail) {
            await window.electronAPI.settings.save(settings)
          } else {
            const currentSettings = await window.electronAPI.settings.get()
            await window.electronAPI.settings.save({
              ...settings,
              trustedEmail: currentSettings?.trustedEmail ?? '',
            })
          }
        }

        set({ settings, originalSettings: settings, isLoading: false, isDirty: false })
      } else {
        // API 失败，尝试从主进程本地缓存加载
        await loadFromLocalCache()
      }
    } catch (error) {
      console.error('Failed to load settings:', error)
      // 异常时也尝试本地缓存
      await loadFromLocalCache()
    }

    async function loadFromLocalCache() {
      if (window.electronAPI?.settings?.get) {
        const cached = await window.electronAPI.settings.get()
        if (cached && (cached.trustedEmail || cached.lockStartTime)) {
          set({
            settings: { ...get().settings, ...cached },
            originalSettings: { ...get().settings, ...cached },
            isLoading: false,
          })
          return
        }
      }
      set({ isLoading: false })
    }
  },

  updateSettings: (partial) => {
    set((state) => ({
      settings: { ...state.settings, ...partial },
      isDirty: true,
    }))
  },

  saveSettings: async () => {
    const { settings } = get()

    // 保存本地自启动设置
    if (window.electronAPI?.settings?.setAutoLaunch) {
      await window.electronAPI.settings.setAutoLaunch(settings.autoLaunch)
    }

    // 保存到后端（不需要验证码的设置）
    const response = await apiClient.put('/settings', {
      motivational_quotes: settings.motivationalQuotes,
    })

    if (response.success) {
      set({ isDirty: false })
    }
  },

  // 保存通用设置（enabled）- 不需要验证码
  saveGeneralSettings: async (enabled: boolean) => {
    try {
      const response = await apiClient.put('/settings', { enabled })
      if (response.success) {
        const { settings } = get()
        const newSettings = { ...settings, enabled }
        // 同步到主进程
        if (window.electronAPI?.settings?.save) {
          await window.electronAPI.settings.save(newSettings)
        }
        set((state) => ({
          settings: newSettings,
          originalSettings: { ...state.originalSettings, enabled },
        }))
        return { success: true }
      }
      return { success: false, error: response.error || '保存失败' }
    } catch (error) {
      return { success: false, error: error instanceof Error ? error.message : String(error) }
    }
  },

  // 保存励志语 - 不需要验证码
  saveQuotesSettings: async (quotes: string[]) => {
    try {
      const response = await apiClient.put('/settings', { motivational_quotes: quotes })
      if (response.success) {
        set((state) => ({
          settings: { ...state.settings, motivationalQuotes: quotes },
          originalSettings: { ...state.originalSettings, motivationalQuotes: quotes },
        }))
        return { success: true }
      }
      return { success: false, error: response.error || '保存失败' }
    } catch (error) {
      return { success: false, error: error instanceof Error ? error.message : String(error) }
    }
  },

  // 保存锁定时间 - 首次态（未设信任邮箱）使用，后端不要求验证码
  saveTimeSettings: async (lockStartTime: string, lockEndTime: string) => {
    try {
      const response = await apiClient.put('/settings', {
        lock_start_time: lockStartTime,
        lock_end_time: lockEndTime,
      })
      if (response.success) {
        const { settings } = get()
        const newSettings = { ...settings, lockStartTime, lockEndTime }
        if (window.electronAPI?.settings?.save) {
          await window.electronAPI.settings.save(newSettings)
        }
        set((state) => ({
          settings: newSettings,
          originalSettings: { ...state.originalSettings, lockStartTime, lockEndTime },
        }))
        return { success: true }
      }
      return { success: false, error: response.error || '保存失败' }
    } catch (error) {
      return { success: false, error: error instanceof Error ? error.message : String(error) }
    }
  },

  hasSecureSettingsChanged: () => {
    const { settings, originalSettings } = get()
    return settings.lockStartTime !== originalSettings.lockStartTime ||
           settings.lockEndTime !== originalSettings.lockEndTime ||
           settings.trustedEmail !== originalSettings.trustedEmail
  },

  hasTimeSettingsChanged: () => {
    const { settings, originalSettings } = get()
    return settings.enabled !== originalSettings.enabled ||
           settings.lockStartTime !== originalSettings.lockStartTime ||
           settings.lockEndTime !== originalSettings.lockEndTime ||
           settings.trustedEmail !== originalSettings.trustedEmail
  },

  requestAuthCode: async (targetEmail?: string) => {
    try {
      const payload: { type: string; target_email?: string } = {
        type: 'settings_change',
      }
      if (targetEmail) {
        payload.target_email = targetEmail
      }
      const response = await apiClient.post<{ message: string }>('/settings/request-code', payload)
      return { success: response.success, error: response.error || undefined }
    } catch (error) {
      return {
        success: false,
        error: error instanceof Error ? error.message : String(error),
      }
    }
  },

  verifyAndSave: async (code: string) => {
    const { settings } = get()

    try {
      // 使用验证码更新关键设置
      const response = await apiClient.put('/settings', {
        lock_start_time: settings.lockStartTime,
        lock_end_time: settings.lockEndTime,
        enabled: settings.enabled,
        trusted_email: settings.trustedEmail,
        timezone: settings.timezone,
        motivational_quotes: settings.motivationalQuotes,
        verification_code: code,
      })

      if (response.success) {
        // 同步设置到主进程（用于锁屏调度器）
        if (window.electronAPI?.settings?.save) {
          await window.electronAPI.settings.save(settings)
        }
        set({ isDirty: false, originalSettings: settings })
        return { success: true }
      }

      return { success: false, error: response.error || '保存失败' }
    } catch (error) {
      return {
        success: false,
        error: error instanceof Error ? error.message : String(error),
      }
    }
  },

  // 使用验证码保存特定字段（锁定时间或信任邮箱）
  verifyAndSaveSecure: async (code: string, fields: { lockStartTime?: string; lockEndTime?: string; enabled?: boolean; trustedEmail?: string }) => {
    const { settings } = get()

    try {
      const payload: Record<string, unknown> = { verification_code: code }

      if (fields.lockStartTime !== undefined) payload.lock_start_time = fields.lockStartTime
      if (fields.lockEndTime !== undefined) payload.lock_end_time = fields.lockEndTime
      if (fields.enabled !== undefined) payload.enabled = fields.enabled
      if (fields.trustedEmail !== undefined) payload.trusted_email = fields.trustedEmail

      const response = await apiClient.put('/settings', payload)

      if (response.success) {
        const newSettings = { ...settings, ...fields }
        // 同步设置到主进程
        if (window.electronAPI?.settings?.save) {
          await window.electronAPI.settings.save(newSettings)
        }
        set((state) => ({
          settings: newSettings,
          originalSettings: { ...state.originalSettings, ...fields },
        }))
        return { success: true }
      }

      return { success: false, error: response.error || '保存失败' }
    } catch (error) {
      return {
        success: false,
        error: error instanceof Error ? error.message : String(error),
      }
    }
  },
}))
