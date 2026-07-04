/**
 * Electron 主进程 API 客户端
 * 用于调用后端 API
 */

import Store from 'electron-store'
import { app, BrowserWindow } from 'electron'
import { randomUUID } from 'node:crypto'

// API 地址配置
// 打包后连生产服务器，开发时连本地
const API_BASE_URL = app.isPackaged
  ? 'http://api.zzzsweet.com:8000/api/v1'
  : 'http://localhost:8000/api/v1'

// 埋点用平台标识
const DEVICE_TYPE = process.platform === 'darwin' ? 'macos' : process.platform === 'win32' ? 'windows' : 'linux'

interface ApiResponse<T> {
  success: boolean
  data: T | null
  error: string | null
  status?: number // HTTP 状态码，0 = 网络层失败
  timestamp: string
}

interface TokenData {
  accessToken: string
  refreshToken: string
  expiresAt: number
}

interface StoreSchema {
  auth_tokens: TokenData | null
  device_id?: string
}

export class ApiService {
  private store: Store<StoreSchema>
  private tokenData: TokenData | null = null
  private sessionExpiredHandler: (() => void) | null = null

  constructor() {
    this.store = new Store<StoreSchema>({
      name: 'zzzsweet-auth',
      defaults: {
        auth_tokens: null
      }
    })
    this.loadTokens()
  }

  /**
   * 注册"refresh token 失效"回调（main.ts 设置一次）
   * refresh 拿到 401 时不再静默 clearTokens，而是通过此回调触发
   * 信任邮箱授权码恢复流程（ExitConfirm session_recover mode）
   */
  onSessionExpired(handler: () => void) {
    this.sessionExpiredHandler = handler
  }

  private loadTokens() {
    this.tokenData = this.store.get('auth_tokens')
    console.log('[ApiService] 启动加载 token:', this.tokenData ? `有 (accessToken: ${this.tokenData.accessToken.substring(0, 20)}...)` : '无')
  }

  private saveTokens(data: TokenData) {
    this.tokenData = data
    this.store.set('auth_tokens', data)
    this.broadcastTokensToRenderers(data)
  }

  clearTokens() {
    console.log('[ApiService] clearTokens: 清除 token')
    this.tokenData = null
    this.store.delete('auth_tokens')
    this.broadcastTokensToRenderers(null)
  }

  setTokens(accessToken: string, refreshToken: string, expiresIn: number) {
    const expiresAt = Date.now() + expiresIn * 1000
    this.saveTokens({ accessToken, refreshToken, expiresAt })
  }

  /**
   * 主进程是 token 的唯一权威源；任何 token 变化都广播到所有渲染进程
   * 渲染进程收到后只更新自己的内存 + localStorage，不会再 syncTokens 推回主进程
   */
  private broadcastTokensToRenderers(tokens: TokenData | null) {
    for (const win of BrowserWindow.getAllWindows()) {
      if (!win.isDestroyed()) {
        win.webContents.send('auth:tokensUpdated', tokens)
      }
    }
  }

  /**
   * 返回主进程当前持有的 token（供渲染进程启动时拉取权威值）
   */
  getTokens(): TokenData | null {
    return this.tokenData
  }

  /**
   * 从渲染进程同步 token（仅在渲染进程登录/登出/refresh 这种"渲染端拿到了更新"的场景被调用）
   *
   * 关键防御：旧 token 不允许覆盖新 token
   * - 传入 null（登出）→ 总是接受
   * - 主进程无 token → 接受（首次登录/迁移场景）
   * - 传入 token 比当前更新（expiresAt 更晚）→ 接受
   * - 否则 → 拒绝（启动时 loadTokens 读到旧 localStorage 推上来 = 这条路径）
   */
  syncTokensFromRenderer(tokens: { accessToken: string; refreshToken: string; expiresAt: number } | null) {
    if (tokens === null) {
      if (this.tokenData !== null) {
        console.log('[ApiService] syncTokensFromRenderer 收到 null → 清除')
        this.tokenData = null
        this.store.delete('auth_tokens')
        this.broadcastTokensToRenderers(null) // 通知所有窗口同步清除（接收方幂等处理）
      }
      return
    }

    const current = this.tokenData
    if (current && tokens.expiresAt <= current.expiresAt) {
      console.log('[ApiService] syncTokensFromRenderer 拒绝旧 token:',
        `incoming expiresAt=${tokens.expiresAt} <= current=${current.expiresAt}`)
      // 反向 push 当前权威 token，让发起方纠正自己的 localStorage
      this.broadcastTokensToRenderers(current)
      return
    }

    console.log('[ApiService] syncTokensFromRenderer 接受新 token:',
      `${tokens.accessToken.substring(0, 20)}... expiresAt=${tokens.expiresAt}`)
    this.tokenData = tokens
    this.store.set('auth_tokens', tokens)
    this.broadcastTokensToRenderers(tokens) // 通知所有窗口（含发起方，幂等）
  }

  isAuthenticated(): boolean {
    return this.tokenData !== null && this.tokenData.accessToken !== ''
  }

  getAccessToken(): string | null {
    return this.tokenData?.accessToken || null
  }

  private async refreshAccessToken(): Promise<'success' | 'auth_invalid' | 'server_error'> {
    if (!this.tokenData?.refreshToken) {
      console.log('[ApiService] 无 refresh token')
      return 'auth_invalid'
    }

    try {
      console.log('[ApiService] 正在刷新 token...')
      const response = await fetch(`${API_BASE_URL}/auth/refresh`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ refresh_token: this.tokenData.refreshToken }),
      })

      console.log('[ApiService] 刷新响应状态:', response.status)

      if (!response.ok) {
        if (response.status === 401) {
          // refresh token 真正失效
          // ⚠️ 不再静默 clearTokens：ZzzSweet 的产品原则是任何脱离锁屏的事都要走信任邮箱授权码
          // 改为通知 main.ts 触发 ExitConfirm session_recover 流程
          console.log('[ApiService] 刷新失败: 401 → refresh token 失效，触发 sessionExpired')
          this.sessionExpiredHandler?.()
          return 'auth_invalid'
        }
        // 5xx 等服务器错误，保留 token
        console.log('[ApiService] 刷新失败: 服务器错误 status=', response.status, ', 保留 token')
        return 'server_error'
      }

      const result = await response.json() as ApiResponse<{
        access_token: string
        refresh_token: string
        expires_in: number
      }>

      console.log('[ApiService] 刷新响应:', result.success ? '成功' : '失败')

      if (result.success && result.data) {
        this.setTokens(
          result.data.access_token,
          result.data.refresh_token,
          result.data.expires_in
        )
        return 'success'
      }

      console.log('[ApiService] 刷新: 响应 200 但 data 异常，触发 sessionExpired')
      this.sessionExpiredHandler?.()
      return 'auth_invalid'
    } catch (err) {
      console.error('[ApiService] 刷新异常:', err)
      // 网络错误，保留 token
      return 'server_error'
    }
  }

  private async request<T>(
    endpoint: string,
    options: RequestInit = {},
    retry = true
  ): Promise<ApiResponse<T>> {
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      ...(options.headers as Record<string, string>),
    }

    if (this.tokenData?.accessToken) {
      headers['Authorization'] = `Bearer ${this.tokenData.accessToken}`
    }

    try {
      const response = await fetch(`${API_BASE_URL}${endpoint}`, {
        ...options,
        headers,
      })

      // Token 过期，尝试刷新
      console.log('[ApiService] 响应状态:', endpoint, response.status)
      if (response.status === 401 && retry && this.tokenData?.refreshToken) {
        console.log('[ApiService] Token 过期，尝试刷新...')
        const refreshResult = await this.refreshAccessToken()
        console.log('[ApiService] 刷新结果:', refreshResult)
        if (refreshResult === 'success') {
          return this.request(endpoint, options, false)
        }
        if (refreshResult === 'server_error') {
          console.log('[ApiService]', endpoint, '→ refresh 因服务器不可用失败, 返回 status=503')
          return {
            success: false,
            data: null,
            error: '服务器暂时不可用',
            status: 503,
            timestamp: new Date().toISOString(),
          }
        }
        // auth_invalid: 继续解析原始 401
      }

      // 安全解析 JSON（502/503 可能返回空 body 或 HTML）
      let result: any
      try {
        result = await response.json()
      } catch (parseErr) {
        console.log('[ApiService]', endpoint, '→ JSON 解析失败, status=', response.status)
        return {
          success: false,
          data: null,
          error: '服务器响应异常',
          status: response.status,
          timestamp: new Date().toISOString(),
        }
      }

      if (!response.ok) {
        return {
          success: false,
          data: null,
          error: result.detail || result.error || '请求失败',
          status: response.status,
          timestamp: new Date().toISOString(),
        }
      }

      return result as ApiResponse<T>
    } catch (error) {
      // Node fetch 失败时真实原因（ETIMEDOUT/ECONNREFUSED/EHOSTUNREACH 等）藏在 error.cause 里
      console.log('[ApiService]', endpoint, '→ 网络异常:', error, 'cause:', (error as any)?.cause ?? '(无)')
      return {
        success: false,
        data: null,
        error: error instanceof Error ? error.message : '网络错误',
        status: 0,
        timestamp: new Date().toISOString(),
      }
    }
  }

  async get<T>(endpoint: string): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'GET' })
  }

  async post<T>(endpoint: string, data?: unknown): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, {
      method: 'POST',
      body: data ? JSON.stringify(data) : undefined,
    })
  }

  async put<T>(endpoint: string, data?: unknown): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, {
      method: 'PUT',
      body: data ? JSON.stringify(data) : undefined,
    })
  }

  /**
   * 设备唯一标识（埋点用）：首次生成后持久化到 electron-store
   */
  getDeviceId(): string {
    let deviceId = this.store.get('device_id')
    if (!deviceId) {
      deviceId = randomUUID()
      this.store.set('device_id', deviceId)
    }
    return deviceId
  }

  /**
   * 主进程事件上报（fire-and-forget）
   *
   * ⚠️ 故意用裸 fetch 而不走 this.request()：
   * request() 的 401→refresh 失败链路会触发 sessionExpiredHandler 弹窗，
   * 埋点绝不能产生任何 UI 副作用，失败一律静默丢弃。
   */
  async trackEvent(
    eventName: string,
    properties?: Record<string, unknown>,
    category: 'user_behavior' | 'system_event' | 'error_event' = 'user_behavior'
  ): Promise<void> {
    try {
      if (!this.tokenData?.accessToken) return
      await fetch(`${API_BASE_URL}/analytics/events`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${this.tokenData.accessToken}`,
        },
        body: JSON.stringify({
          events: [{
            event_name: eventName,
            event_category: category,
            timestamp: new Date().toISOString(),
            device_id: this.getDeviceId(),
            device_type: DEVICE_TYPE,
            app_version: app.getVersion(),
            properties: properties ?? {},
          }],
        }),
        signal: AbortSignal.timeout(5000),
      })
    } catch {
      // 埋点失败完全静默，不影响任何主流程
    }
  }

  /**
   * 发送每日密码邮件（每次生成新密码）
   * @param purpose "lock"（默认，锁屏解锁）/ "exit"（强制限制退出场景，邮件文案为「退出授权码」）
   */
  async sendDailyPassword(purpose: 'lock' | 'exit' = 'lock'): Promise<{ success: boolean; error?: string }> {
    console.log('[ApiService] 发送每日密码邮件...', `purpose=${purpose}`)
    console.log('[ApiService] tokenData:', this.tokenData ? `有 (expires: ${this.tokenData.expiresAt})` : '无')

    if (!this.isAuthenticated()) {
      console.error('[ApiService] 未登录，无法发送邮件')
      return { success: false, error: '未登录，请先登录' }
    }

    console.log('[ApiService] 调用 API: /password/send')
    const result = await this.post<{ success: boolean; message?: string }>('/password/send', { purpose })
    console.log('[ApiService] 发送结果:', JSON.stringify(result, null, 2))

    // 必须检查 result.data.success，这才是邮件发送的真正结果
    if (result.success && result.data && result.data.success) {
      console.log('[ApiService] 邮件发送成功')
      void this.trackEvent('email.password_sent', { purpose }, 'system_event')
      return { success: true }
    }

    // 优先使用 data 中的 message，其次是外层 error
    const errorMsg = result.data?.message || result.error || '发送失败'
    console.error('[ApiService] 邮件发送失败:', errorMsg)
    void this.trackEvent('email.password_failed', { purpose, error: errorMsg }, 'error_event')
    return { success: false, error: errorMsg }
  }

  /**
   * 重新发送解锁密码邮件（带 1 分钟冷却 + 每锁屏周期 8 次上限）
   */
  async resendPassword(): Promise<{
    success: boolean
    error?: string
    cooldownRemainingSeconds?: number
    limitReached?: boolean
    resendUsed?: number
    resendLimit?: number
  }> {
    console.log('[ApiService] 重发密码邮件...')

    if (!this.isAuthenticated()) {
      console.error('[ApiService] 未登录，无法重发邮件')
      return { success: false, error: '未登录，请先登录' }
    }

    const result = await this.post<{
      success: boolean
      message?: string
      cooldown_remaining_seconds?: number
      limit_reached?: boolean
      resend_used?: number
      resend_limit?: number
    }>('/password/resend')
    console.log('[ApiService] 重发结果:', JSON.stringify(result, null, 2))

    if (result.success && result.data && result.data.success) {
      console.log('[ApiService] 重发邮件成功')
      void this.trackEvent('password.resend_clicked', { success: true })
      return {
        success: true,
        resendUsed: result.data.resend_used,
        resendLimit: result.data.resend_limit,
      }
    }

    const cooldown = result.data?.cooldown_remaining_seconds
    const limitReached = result.data?.limit_reached
    const errorMsg = result.data?.message || result.error || '重发失败'
    console.warn('[ApiService] 重发失败:', errorMsg, cooldown ? `冷却剩余 ${cooldown}s` : '', limitReached ? '(已达上限)' : '')
    void this.trackEvent('password.resend_clicked', { success: false, limit_reached: limitReached ?? false })
    return {
      success: false,
      error: errorMsg,
      cooldownRemainingSeconds: cooldown,
      limitReached,
      resendUsed: result.data?.resend_used,
      resendLimit: result.data?.resend_limit,
    }
  }

  /**
   * 验证解锁密码
   */
  async verifyPassword(password: string): Promise<{
    success: boolean
    isCorrect?: boolean
    error?: string
  }> {
    const result = await this.post<{
      is_correct: boolean
      failed_attempts: number
      is_in_delay: boolean
      remaining_delay_seconds: number
    }>('/password/verify', { password })

    if (result.success && result.data) {
      return {
        success: true,
        isCorrect: result.data.is_correct
      }
    }

    return { success: false, error: result.error || '验证失败' }
  }

  /**
   * 登录态恢复 - 申请：调后端 /auth/logout-challenge，让信任邮箱收到 6 位授权码
   * 无鉴权调用（token 已失效场景）
   */
  async requestSessionRecover(email: string): Promise<{ success: boolean; error?: string }> {
    try {
      const response = await fetch(`${API_BASE_URL}/auth/logout-challenge`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email }),
      })
      if (!response.ok) {
        return { success: false, error: `请求失败 (${response.status})` }
      }
      const result = await response.json() as ApiResponse<{ message?: string }>
      return result.success ? { success: true } : { success: false, error: result.error || '请求失败' }
    } catch (err) {
      return { success: false, error: err instanceof Error ? err.message : '网络错误' }
    }
  }

  /**
   * 登录态恢复 - 验证：调后端 /auth/logout-verify，成功后写入新 token（会自动 broadcast 给所有渲染进程）
   */
  async verifySessionRecover(email: string, code: string): Promise<{ success: boolean; error?: string }> {
    try {
      const response = await fetch(`${API_BASE_URL}/auth/logout-verify`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, code }),
      })
      if (response.status === 401) {
        return { success: false, error: '授权码无效或已过期' }
      }
      if (!response.ok) {
        return { success: false, error: `验证失败 (${response.status})` }
      }
      const result = await response.json() as ApiResponse<{
        access_token: string
        refresh_token: string
        expires_in: number
      }>
      if (result.success && result.data) {
        // setTokens → saveTokens → broadcastTokensToRenderers 让所有窗口收到新 token
        this.setTokens(
          result.data.access_token,
          result.data.refresh_token,
          result.data.expires_in
        )
        return { success: true }
      }
      return { success: false, error: result.error || '验证响应异常' }
    } catch (err) {
      return { success: false, error: err instanceof Error ? err.message : '网络错误' }
    }
  }
}

// 单例
export const apiService = new ApiService()
