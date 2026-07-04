/**
 * 调度服务
 * 移植自 Python core/scheduler.py
 *
 * 职责：
 * - 监控时间变化
 * - 触发锁定/解锁事件
 * - 触发每日密码发送（通过后端 API）
 */

import { SettingsService } from './SettingsService'
import { PasswordService } from './PasswordService'
import { LockService } from './LockService'
import { apiService } from './ApiService'

export class SchedulerService {
  private settingsService: SettingsService
  private passwordService: PasswordService
  private lockService: LockService

  private timer: NodeJS.Timeout | null = null
  private isRunning: boolean = false

  // 检查间隔：10秒
  private readonly CHECK_INTERVAL = 10 * 1000

  // 邮件快速重试
  private readonly MAX_RETRY_COUNT = 3
  private readonly RETRY_INTERVAL_MS = 30 * 1000 // 30秒

  // 邮件慢速重试（快速重试全部失败后的兜底）
  private readonly SLOW_RETRY_INTERVAL_MS = 2 * 60 * 1000 // 2分钟

  // 提醒功能
  private readonly REMINDER_MINUTES_BEFORE = 15
  private reminderShownToday: boolean = false
  private lastReminderDate: string = ''
  private onReminderCallback: ((minutesLeft: number) => void) | null = null
  private onEmailFailedCallback: (() => void) | null = null
  private isSendingEmail: boolean = false  // 正在发送邮件中，防止重入
  private nextRetryTime: Date | null = null  // 下次允许慢速重试的时间
  private emailFailedNotified: boolean = false  // 是否已弹过失败弹窗（每时段只弹一次）
  private checkCount: number = 0

  constructor(
    settingsService: SettingsService,
    passwordService: PasswordService,
    lockService: LockService
  ) {
    this.settingsService = settingsService
    this.passwordService = passwordService
    this.lockService = lockService
  }

  /**
   * 启动调度器
   */
  start(): void {
    if (this.isRunning) return

    this.isRunning = true
    this.check() // 立即检查一次
    this.timer = setInterval(() => this.check(), this.CHECK_INTERVAL)
  }

  /**
   * 停止调度器
   */
  stop(): void {
    this.isRunning = false
    if (this.timer) {
      clearInterval(this.timer)
      this.timer = null
    }
  }

  /**
   * 重置邮件失败标记（用户修改锁屏时间后允许重新尝试）
   */
  resetEmailFailedFlag(): void {
    this.nextRetryTime = null
    this.emailFailedNotified = false
  }

  /**
   * 注册提醒回调（锁屏前 15 分钟触发）
   */
  onReminder(callback: (minutesLeft: number) => void): void {
    this.onReminderCallback = callback
  }

  /**
   * 检查当前时间并触发相应事件
   */
  private async check(): Promise<void> {
    const now = new Date()
    const settings = this.settingsService.getSettings()

    // 诊断日志：每 6 次 check（约60秒）输出一次
    const shouldLockNow = LockService.shouldLockAt(now, settings.lockStartTime, settings.lockEndTime)
    this.checkCount++
    if (this.checkCount % 6 === 1) {
      console.log('[调度器] check:', {
        enabled: settings.enabled,
        authenticated: apiService.isAuthenticated(),
        trustedEmail: settings.trustedEmail ? '有' : '无',
        lockTime: settings.lockStartTime + '-' + settings.lockEndTime,
        shouldLock: shouldLockNow,
        state: this.lockService.getState(),
        isDelayPeriod: this.lockService.isInDelayPeriod(),
        now: now.toTimeString().slice(0, 8)
      })
    }

    // 如果功能未启用，跳过所有检查
    if (!settings.enabled) {
      return
    }

    // 如果用户未登录，跳过所有检查（未登录无法发送邮件，不应尝试锁屏）
    if (!apiService.isAuthenticated()) {
      return
    }

    // 如果未设置信任邮箱，不启用锁屏功能
    // （用户必须登录并设置信任邮箱后才能使用锁屏）
    if (!settings.trustedEmail) {
      return
    }

    // 检查是否需要显示提醒（在锁屏检查之前）
    this.checkReminder(now, settings)

    // 检查是否应该锁定
    const shouldLock = LockService.shouldLockAt(
      now,
      settings.lockStartTime,
      settings.lockEndTime
    )

    // 如果在延迟期内，不锁定
    if (this.lockService.isInDelayPeriod()) {
      return
    }

    // 延迟期刚结束，需要重新锁定（发送邮件）
    const delayUntil = this.lockService.getDelayUntil()
    if (delayUntil && now >= delayUntil && shouldLock && this.lockService.isIdle()) {
      this.lockService.clearDelay()
      await this.onDelayExpired()
      return
    }

    if (shouldLock && this.lockService.isIdle() && !this.isSendingEmail) {
      // 判断是首次尝试还是慢速重试
      if (this.nextRetryTime === null) {
        // 首次尝试：走快速重试流程
        console.log('[调度器] 准备锁屏: trustedEmail=', settings.trustedEmail, 'lockTime=', settings.lockStartTime, '-', settings.lockEndTime)
        await this.onLockRequired()
      } else if (now >= this.nextRetryTime) {
        // 慢速重试：单次尝试
        console.log('[调度器] 慢速重试：尝试重新发送邮件...')
        await this.onSlowRetry()
      }
    } else if (!shouldLock) {
      // 离开锁屏时段，重置所有标记
      this.nextRetryTime = null
      this.emailFailedNotified = false
      if (this.lockService.isLocked()) {
        // 到达解锁时间，但测试模式下不自动解锁
        if (!this.lockService.isInTestMode()) {
          this.lockService.unlock()
        }
      }
    }
  }

  /**
   * 进入锁屏时间：发送密码邮件，成功后才锁定
   * 快速重试3次(间隔30秒) → 全部失败 → 弹窗通知 → 进入慢速重试模式
   */
  private async onLockRequired(): Promise<void> {
    this.isSendingEmail = true
    try {
      await this.doSendAndLock()
    } finally {
      this.isSendingEmail = false
    }
  }

  private async doSendAndLock(): Promise<void> {
    // 首次尝试发送密码邮件
    const result = await apiService.sendDailyPassword()

    if (result.success) {
      this.passwordService.markAsSent()
      console.log('进入锁屏时间：密码已发送')
      this.lockService.lock()
      return
    }

    console.error('进入锁屏时间：首次邮件发送失败', result.error)

    // 快速重试最多 3 次，间隔 30 秒
    for (let i = 1; i <= this.MAX_RETRY_COUNT; i++) {
      console.log(`邮件快速重试 ${i}/${this.MAX_RETRY_COUNT}...`)
      await this.sleep(this.RETRY_INTERVAL_MS)

      const retryResult = await apiService.sendDailyPassword()
      if (retryResult.success) {
        this.passwordService.markAsSent()
        console.log(`快速重试第 ${i} 次成功：密码已发送`)
        this.lockService.lock()
        return
      }
      console.error(`快速重试第 ${i} 次失败`, retryResult.error)
    }

    // 全部快速重试失败 → 弹窗通知（仅一次），进入慢速重试模式
    console.error('所有快速重试均失败，进入慢速重试模式（每2分钟）')
    this.nextRetryTime = new Date(Date.now() + this.SLOW_RETRY_INTERVAL_MS)
    if (!this.emailFailedNotified) {
      this.emailFailedNotified = true
      this.onEmailFailedCallback?.()
    }
  }

  /**
   * 慢速重试：单次尝试发送邮件，失败则设置下次重试时间
   */
  private async onSlowRetry(): Promise<void> {
    this.isSendingEmail = true
    try {
      const result = await apiService.sendDailyPassword()
      if (result.success) {
        this.passwordService.markAsSent()
        console.log('[慢速重试] 邮件发送成功，锁定屏幕')
        this.nextRetryTime = null
        this.lockService.lock()
      } else {
        console.error('[慢速重试] 邮件发送失败，下次重试:', new Date(Date.now() + this.SLOW_RETRY_INTERVAL_MS).toTimeString().slice(0, 8))
        this.nextRetryTime = new Date(Date.now() + this.SLOW_RETRY_INTERVAL_MS)
      }
    } finally {
      this.isSendingEmail = false
    }
  }

  /**
   * 延迟期结束处理：发送新密码、锁定
   */
  private async onDelayExpired(): Promise<void> {
    // 通过后端 API 发送新密码邮件（强制重发）
    const result = await apiService.sendDailyPassword()

    if (result.success) {
      this.passwordService.markAsSent()
      console.log('延迟期结束：新密码已发送')
    } else {
      console.error('延迟期结束：邮件发送失败', result.error)
      // 发送失败，不锁定屏幕
      return
    }

    // 锁定屏幕
    this.lockService.lock()
  }

  /**
   * 注册邮件发送全部失败的回调（用于通知用户锁屏已取消）
   */
  onEmailFailed(callback: () => void): void {
    this.onEmailFailedCallback = callback
  }

  private sleep(ms: number): Promise<void> {
    return new Promise((resolve) => setTimeout(resolve, ms))
  }

  /**
   * 检查是否需要显示锁屏前提醒
   */
  private checkReminder(now: Date, settings: { lockStartTime: string; lockEndTime: string }): void {
    // 日期变化时重置提醒标志
    const today = now.toISOString().split('T')[0]
    if (this.lastReminderDate !== today) {
      this.reminderShownToday = false
      this.lastReminderDate = today
    }

    // 已经提醒过了，跳过
    if (this.reminderShownToday) {
      return
    }

    // 在延迟期内，跳过（用户主动延迟了锁屏）
    if (this.lockService.isInDelayPeriod()) {
      return
    }

    // 已经锁屏了，跳过
    if (this.lockService.isLocked()) {
      return
    }

    // 计算距离锁屏的分钟数
    const minutesUntil = LockService.getMinutesUntilLock(
      now,
      settings.lockStartTime,
      settings.lockEndTime
    )

    // 在提醒时间范围内（15 分钟内且未锁屏）
    if (minutesUntil > 0 && minutesUntil <= this.REMINDER_MINUTES_BEFORE) {
      this.reminderShownToday = true
      console.log(`[提醒] 距离锁屏还有 ${minutesUntil} 分钟`)
      if (this.onReminderCallback) {
        this.onReminderCallback(minutesUntil)
      }
    }
  }
}
