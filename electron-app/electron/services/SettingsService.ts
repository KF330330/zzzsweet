/**
 * 设置服务
 * 使用 electron-store 持久化存储
 */

import Store from 'electron-store'

export interface Settings {
  enabled: boolean
  lockStartTime: string
  lockEndTime: string
  trustedEmail: string
  motivationalQuotes: string[]
  autoLaunch: boolean
  timezone: string
  onboardingCompleted: boolean
  forcePreventQuit: boolean
  forcePreventQuitEnabledAt: number | null
}

const defaultSettings: Settings = {
  enabled: true,
  lockStartTime: '23:00',
  lockEndTime: '07:00',
  trustedEmail: '',  // 空字符串表示未设置，锁屏功能不会启用
  motivationalQuotes: [
    '早睡早起身体好',
    '放下手机，好好休息',
    '今天的疲惫，明天的精神',
    '好好睡觉，明天更好'
  ],
  autoLaunch: true,
  timezone: 'Asia/Shanghai',
  onboardingCompleted: false,
  forcePreventQuit: false,
  forcePreventQuitEnabledAt: null
}

interface StoreSchema {
  settings: Settings
}

export class SettingsService {
  private store: Store<StoreSchema>

  constructor() {
    this.store = new Store<StoreSchema>({
      name: 'zzzsweet-settings',
      defaults: {
        settings: defaultSettings
      }
    })
  }

  /**
   * 获取所有设置
   */
  getSettings(): Settings {
    const stored = this.store.get('settings') as Settings
    // 合并默认值，确保新字段有默认值（兼容老数据）
    return { ...defaultSettings, ...stored }
  }

  /**
   * 保存设置
   */
  saveSettings(settings: Settings): void {
    this.store.set('settings', settings)
  }

  /**
   * 获取随机励志语
   */
  getRandomQuote(): string {
    const settings = this.getSettings()
    const quotes = settings.motivationalQuotes
    if (quotes.length === 0) {
      return '早睡早起身体好'
    }
    return quotes[Math.floor(Math.random() * quotes.length)]
  }

  /**
   * 重置为默认设置
   */
  reset(): void {
    this.store.set('settings', defaultSettings)
  }

  /**
   * 检查是否已完成引导
   */
  isOnboardingCompleted(): boolean {
    return this.getSettings().onboardingCompleted
  }

  /**
   * 标记引导已完成
   */
  completeOnboarding(): void {
    const settings = this.getSettings()
    settings.onboardingCompleted = true
    this.saveSettings(settings)
  }
}
