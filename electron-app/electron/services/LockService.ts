/**
 * 锁屏服务
 * 移植自 Python core/lock_state.py
 *
 * 状态机：
 *   Idle ──到达锁定时间──▶ Locked ──正确密码/解锁时间──▶ Unlocked ──▶ Idle
 *                            │
 *                            └── 错误密码 ──▶ Locked（保持）
 */

import Store from 'electron-store'
import { apiService } from './ApiService'

interface LockStateStore {
  isLocked: boolean
  lockedDate: string  // YYYY-MM-DD 格式
}

export type LockState = 'idle' | 'locked' | 'unlocked'

export class LockService {
  private state: LockState = 'idle'
  private store: Store<LockStateStore>
  private lockedAt: Date | null = null
  private unlockedAt: Date | null = null
  private stateChangeCallback: ((state: LockState) => void) | null = null
  private testMode: boolean = false
  private delayUntil: Date | null = null  // 延迟锁定截止时间
  private autoDismissed: boolean = false  // 短时段自动跳过标志
  private testLockEndTime: Date | null = null  // 测试锁屏到期时间
  private testLockTimer: ReturnType<typeof setTimeout> | null = null  // 测试锁屏定时器
  private testLockAutoUnlockCallback: (() => void) | null = null  // 到期自动解锁回调

  constructor() {
    this.store = new Store<LockStateStore>({
      name: 'zzzsweet-lock-state',
      defaults: {
        isLocked: false,
        lockedDate: ''
      }
    })
  }

  /**
   * 恢复锁定状态（应用启动时调用）
   * @param lockStartTime 锁定开始时间
   * @param lockEndTime 锁定结束时间
   * @returns 是否恢复了锁定状态
   */
  restoreState(lockStartTime: string, lockEndTime: string): boolean {
    const stored = this.store.store
    if (!stored.isLocked) {
      return false
    }

    const now = new Date()
    const shouldLock = LockService.shouldLockAt(now, lockStartTime, lockEndTime)

    // 只有在锁定时间段内才恢复锁定
    if (shouldLock) {
      this.state = 'locked'
      this.lockedAt = new Date()
      return true
    }

    // 不在锁定时间段，清除持久化状态
    this.clearPersistedState()
    return false
  }

  /**
   * 获取当前状态
   */
  getState(): LockState {
    return this.state
  }

  /**
   * 是否处于锁定状态
   */
  isLocked(): boolean {
    return this.state === 'locked'
  }

  /**
   * 是否处于待机状态
   */
  isIdle(): boolean {
    return this.state === 'idle'
  }

  /**
   * 触发锁屏
   */
  lock(): boolean {
    if (this.state === 'locked') {
      console.log('[LockService] lock() 忽略：已经是 locked 状态')
      return false // 已锁定，幂等
    }

    const oldState = this.state
    this.state = 'locked'
    this.lockedAt = new Date()

    // 持久化锁定状态
    this.persistState()

    console.log(`[LockService] 状态变化: ${oldState} → locked (testMode=${this.testMode})`)
    this.notifyStateChange(oldState)
    void apiService.trackEvent('scheduler.lock_triggered', { test_mode: this.testMode }, 'system_event')
    return true
  }

  /**
   * 解锁
   */
  unlock(): boolean {
    if (this.state !== 'locked') {
      console.log(`[LockService] unlock() 忽略：当前状态是 ${this.state}，非 locked`)
      return false
    }

    // 清理测试锁屏定时器
    this.clearTestLockTimer()

    const oldState = this.state
    this.state = 'unlocked'
    this.unlockedAt = new Date()

    // 清除持久化状态
    this.clearPersistedState()

    console.log(`[LockService] 状态变化: ${oldState} → unlocked`)
    this.notifyStateChange(oldState)

    // 自动转换到 idle
    setTimeout(() => {
      this.transitionToIdle()
    }, 100)

    return true
  }

  /**
   * 转换到待机状态
   */
  transitionToIdle(): boolean {
    if (this.state !== 'unlocked') {
      return false
    }

    const oldState = this.state
    this.state = 'idle'

    this.notifyStateChange(oldState)
    return true
  }

  /**
   * 重置状态
   */
  reset(): void {
    this.state = 'idle'
    this.lockedAt = null
    this.unlockedAt = null
    this.testMode = false
    this.clearTestLockTimer()
  }

  /**
   * 设置测试模式
   */
  setTestMode(mode: boolean): void {
    console.log(`[LockService] setTestMode: ${this.testMode} → ${mode}`)
    this.testMode = mode
  }

  /**
   * 是否处于测试模式
   */
  isInTestMode(): boolean {
    return this.testMode
  }

  /**
   * 设置测试锁屏自动解锁回调
   */
  onTestLockAutoUnlock(callback: () => void): void {
    this.testLockAutoUnlockCallback = callback
  }

  /**
   * 设置测试锁屏持续时长
   * @param minutes 持续分钟数
   */
  setTestLockDuration(minutes: number): void {
    this.clearTestLockTimer()
    this.testLockEndTime = new Date(Date.now() + minutes * 60 * 1000)
    console.log(`[LockService] 测试锁屏定时: ${minutes} 分钟，到期时间: ${this.testLockEndTime.toLocaleTimeString()}`)

    this.testLockTimer = setTimeout(() => {
      console.log('[LockService] 测试锁屏定时到期，自动解锁')
      if (this.testLockAutoUnlockCallback) {
        this.testLockAutoUnlockCallback()
      }
    }, minutes * 60 * 1000)
  }

  /**
   * 获取测试锁屏剩余秒数
   */
  getTestLockRemaining(): number {
    if (!this.testLockEndTime) return 0
    const remaining = Math.max(0, Math.ceil((this.testLockEndTime.getTime() - Date.now()) / 1000))
    return remaining
  }

  /**
   * 清理测试锁屏定时器
   */
  clearTestLockTimer(): void {
    if (this.testLockTimer) {
      clearTimeout(this.testLockTimer)
      this.testLockTimer = null
    }
    this.testLockEndTime = null
  }

  /**
   * 设置延迟锁定时间
   * @param minutes 延迟分钟数，0 表示到 lockEndTime
   * @param lockEndTime 锁定结束时间（仅当 minutes=0 时使用）
   */
  setDelayLock(minutes: number, lockEndTime?: string): void {
    if (minutes === 0 && lockEndTime) {
      // 今晚不再锁定：计算到 lockEndTime 的时间
      const now = new Date()
      const [hours, mins] = lockEndTime.split(':').map(Number)
      const endTime = new Date(now)
      endTime.setHours(hours, mins, 0, 0)

      // 如果结束时间已过（跨日情况），加一天
      if (endTime <= now) {
        endTime.setDate(endTime.getDate() + 1)
      }

      this.delayUntil = endTime
    } else {
      // 指定分钟数后再锁定
      this.delayUntil = new Date(Date.now() + minutes * 60 * 1000)
    }
  }

  /**
   * 是否在延迟期内
   */
  isInDelayPeriod(): boolean {
    if (!this.delayUntil) {
      return false
    }
    return new Date() < this.delayUntil
  }

  /**
   * 清除延迟锁定
   */
  clearDelay(): void {
    this.delayUntil = null
    this.autoDismissed = false
  }

  setAutoDismissed(value: boolean): void {
    this.autoDismissed = value
  }

  isAutoDismissed(): boolean {
    return this.autoDismissed
  }

  /**
   * 获取延迟截止时间
   */
  getDelayUntil(): Date | null {
    return this.delayUntil
  }

  /**
   * 获取延迟截止时间的格式化字符串（如 "23:15"）
   */
  getDelayUntilTime(): string | null {
    if (!this.delayUntil || !this.isInDelayPeriod()) {
      return null
    }
    const h = this.delayUntil.getHours().toString().padStart(2, '0')
    const m = this.delayUntil.getMinutes().toString().padStart(2, '0')
    return `${h}:${m}`
  }

  /**
   * 取消延迟（由调用方决定是否触发锁屏）
   */
  cancelDelay(): void {
    this.delayUntil = null
  }

  /**
   * 设置状态变化回调
   */
  onStateChange(callback: (state: LockState) => void): void {
    this.stateChangeCallback = callback
  }

  private notifyStateChange(oldState: LockState): void {
    if (this.stateChangeCallback) {
      this.stateChangeCallback(this.state)
    }
  }

  /**
   * 持久化锁定状态
   */
  private persistState(): void {
    const today = new Date().toISOString().split('T')[0]
    this.store.set('isLocked', true)
    this.store.set('lockedDate', today)
  }

  /**
   * 清除持久化状态
   */
  private clearPersistedState(): void {
    this.store.set('isLocked', false)
    this.store.set('lockedDate', '')
  }

  /**
   * 判断指定时间是否应该锁定
   * 支持跨日期锁定（如 23:00-07:00）
   */
  static shouldLockAt(
    currentTime: Date,
    lockStartTime: string,
    lockEndTime: string
  ): boolean {
    const current = LockService.timeToMinutes(currentTime)
    const start = LockService.parseTimeToMinutes(lockStartTime)
    const end = LockService.parseTimeToMinutes(lockEndTime)

    // 跨日期情况：如 23:00-07:00
    if (start > end) {
      // 23:00-23:59 或 00:00-07:00
      return current >= start || current < end
    } else {
      // 正常情况：如 09:00-17:00
      return current >= start && current < end
    }
  }

  /**
   * 计算距离锁屏时间还有多少分钟
   * 支持跨日期（如 lockStartTime = "00:30"）
   *
   * @returns 距离锁屏的分钟数，如果已在锁屏时间段则返回 -1
   */
  static getMinutesUntilLock(
    currentTime: Date,
    lockStartTime: string,
    lockEndTime: string
  ): number {
    // 如果已在锁屏时间段，返回 -1
    if (LockService.shouldLockAt(currentTime, lockStartTime, lockEndTime)) {
      return -1
    }

    const currentMinutes = LockService.timeToMinutes(currentTime)
    const startMinutes = LockService.parseTimeToMinutes(lockStartTime)

    // 锁屏时间在今天晚些时候（如当前 22:00，锁屏 23:00）
    if (startMinutes > currentMinutes) {
      return startMinutes - currentMinutes
    }

    // 锁屏时间在明天（跨日期，如当前 08:00，锁屏 00:30）
    const minutesUntilMidnight = 24 * 60 - currentMinutes
    return minutesUntilMidnight + startMinutes
  }

  private static timeToMinutes(date: Date): number {
    return date.getHours() * 60 + date.getMinutes()
  }

  static parseTime(timeStr: string): number {
    return LockService.parseTimeToMinutes(timeStr)
  }

  private static parseTimeToMinutes(timeStr: string): number {
    const [hours, minutes] = timeStr.split(':').map(Number)
    return hours * 60 + (minutes || 0)
  }
}
