/**
 * 密码服务
 * 移植自 Python core/password.py
 */

export interface VerifyResult {
  isCorrect: boolean
  failedAttempts: number
  isInDelayPeriod: boolean
  remainingSeconds: number
}

export class PasswordService {
  // 常量
  static readonly PASSWORD_LENGTH = 6
  static readonly MAX_ATTEMPTS_BEFORE_DELAY = 5
  static readonly DELAY_SECONDS = 30

  private dailyPasswords: Map<string, string> = new Map()
  private sentDates: Set<string> = new Set()
  private failedAttempts: number = 0
  private lastFailedTime: Date | null = null
  private delayCallback: ((seconds: number) => void) | null = null
  private delayTimer: NodeJS.Timeout | null = null

  /**
   * 生成每日密码
   */
  generatePassword(forDate: Date = new Date()): string {
    const dateKey = this.getDateKey(forDate)

    // 如果已有该日期的密码，直接返回
    if (this.dailyPasswords.has(dateKey)) {
      return this.dailyPasswords.get(dateKey)!
    }

    // 生成6位密码 (000000-999999)
    const password = String(Math.floor(Math.random() * 1000000)).padStart(6, '0')
    this.dailyPasswords.set(dateKey, password)

    return password
  }

  /**
   * 获取指定日期的密码
   */
  getPassword(forDate: Date = new Date()): string | null {
    const dateKey = this.getDateKey(forDate)
    return this.dailyPasswords.get(dateKey) || null
  }

  /**
   * 验证密码
   */
  verify(input: string, forDate: Date = new Date()): VerifyResult {
    const dateKey = this.getDateKey(forDate)
    const storedPassword = this.dailyPasswords.get(dateKey)

    // 检查是否在延迟期
    if (this.isInDelayPeriod()) {
      return {
        isCorrect: false,
        failedAttempts: this.failedAttempts,
        isInDelayPeriod: true,
        remainingSeconds: this.getRemainingDelaySeconds()
      }
    }

    if (!storedPassword) {
      return {
        isCorrect: false,
        failedAttempts: this.failedAttempts,
        isInDelayPeriod: false,
        remainingSeconds: 0
      }
    }

    const isCorrect = input === storedPassword

    if (isCorrect) {
      this.failedAttempts = 0
      this.lastFailedTime = null
      this.stopDelayTimer()
    } else {
      this.failedAttempts++
      this.lastFailedTime = new Date()

      // 触发延迟
      if (this.failedAttempts >= PasswordService.MAX_ATTEMPTS_BEFORE_DELAY) {
        this.startDelayTimer()
      }
    }

    return {
      isCorrect,
      failedAttempts: this.failedAttempts,
      isInDelayPeriod: this.isInDelayPeriod(),
      remainingSeconds: this.getRemainingDelaySeconds()
    }
  }

  /**
   * 检查是否在延迟期
   */
  isInDelayPeriod(): boolean {
    if (this.failedAttempts < PasswordService.MAX_ATTEMPTS_BEFORE_DELAY) {
      return false
    }
    if (!this.lastFailedTime) return false

    const elapsed = (Date.now() - this.lastFailedTime.getTime()) / 1000
    return elapsed < PasswordService.DELAY_SECONDS
  }

  /**
   * 获取剩余延迟秒数
   */
  getRemainingDelaySeconds(): number {
    if (!this.isInDelayPeriod() || !this.lastFailedTime) return 0

    const elapsed = (Date.now() - this.lastFailedTime.getTime()) / 1000
    return Math.max(0, Math.ceil(PasswordService.DELAY_SECONDS - elapsed))
  }

  /**
   * 标记密码已发送
   */
  markAsSent(forDate: Date = new Date()): void {
    const dateKey = this.getDateKey(forDate)
    this.sentDates.add(dateKey)
  }

  /**
   * 检查密码是否已发送
   */
  isPasswordSent(forDate: Date = new Date()): boolean {
    const dateKey = this.getDateKey(forDate)
    return this.sentDates.has(dateKey)
  }

  /**
   * 设置延迟更新回调
   */
  onDelayUpdate(callback: (seconds: number) => void): void {
    this.delayCallback = callback
  }

  /**
   * 重置失败次数
   */
  resetFailedAttempts(): void {
    this.failedAttempts = 0
    this.lastFailedTime = null
    this.stopDelayTimer()
  }

  private getDateKey(date: Date): string {
    return date.toISOString().split('T')[0]
  }

  private startDelayTimer(): void {
    this.stopDelayTimer()

    const tick = () => {
      const remaining = this.getRemainingDelaySeconds()
      if (this.delayCallback) {
        this.delayCallback(remaining)
      }

      if (remaining > 0) {
        this.delayTimer = setTimeout(tick, 1000)
      } else {
        this.resetFailedAttempts()
      }
    }

    tick()
  }

  private stopDelayTimer(): void {
    if (this.delayTimer) {
      clearTimeout(this.delayTimer)
      this.delayTimer = null
    }
  }
}
