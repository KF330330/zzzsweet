/**
 * API 客户端
 */

// 生产环境使用 api.zzzsweet.com，开发环境可通过 VITE_API_URL 覆盖
const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://api.zzzsweet.com:8000/api/v1'

interface ApiResponse<T> {
  success: boolean
  data: T | null
  error: string | null
  status?: number // HTTP 状态码，0 = 网络层失败（fetch 抛异常）
  timestamp: string
}

interface TokenData {
  accessToken: string
  refreshToken: string
  expiresAt: number // timestamp
}

class ApiClient {
  private tokenData: TokenData | null = null

  constructor() {
    // 同步初始值：先从 localStorage 读（乐观值，避免启动初期 token=null）
    this.loadTokensFromLocalStorage()
    // 异步 bootstrap：去主进程拿权威 token + 订阅未来推送
    // 主进程的 electron-store 才是 token 的唯一权威源
    this.bootstrapFromMain()
  }

  private loadTokensFromLocalStorage() {
    try {
      const stored = localStorage.getItem('auth_tokens')
      if (stored) {
        this.tokenData = JSON.parse(stored)
      }
    } catch {
      this.tokenData = null
    }
    console.log('[ApiClient] loadTokensFromLocalStorage: localStorage', this.tokenData ? '有 token' : '无 token')
    // ⚠️ 不再启动时 syncToMain：避免旧 localStorage 覆盖主进程的新 token（曾经的核心 bug）
  }

  private async bootstrapFromMain() {
    // 订阅主进程未来对 token 的任何更新（主进程是唯一权威）
    if (window.electronAPI?.auth?.onTokensUpdated) {
      window.electronAPI.auth.onTokensUpdated((tokens) => {
        this.applyTokensFromMain(tokens)
      })
    }

    if (!window.electronAPI?.auth?.getTokens) return
    try {
      const mainTokens = await window.electronAPI.auth.getTokens()
      if (mainTokens) {
        console.log('[ApiClient] bootstrap: 主进程持有 token，用主进程值覆盖本地')
        this.applyTokensFromMain(mainTokens)
      } else if (this.tokenData) {
        // 主进程空但本地有 token → 一次性迁移：首次升级到本版本时旧用户的过渡路径
        // 主进程 syncTokensFromRenderer 内部已加 expiresAt 防御，重复迁移幂等
        console.log('[ApiClient] bootstrap: 主进程空但本地有 token，一次性迁移到主进程')
        this.syncToMain(this.tokenData)
      }
    } catch (err) {
      console.warn('[ApiClient] bootstrap 获取主进程 token 失败:', err)
    }
  }

  private applyTokensFromMain(tokens: TokenData | null) {
    const wasAuthed = this.tokenData !== null
    this.tokenData = tokens
    try {
      if (tokens) {
        localStorage.setItem('auth_tokens', JSON.stringify(tokens))
      } else {
        localStorage.removeItem('auth_tokens')
      }
    } catch {}
    // 不 syncToMain：本来就是主进程推过来的，回推会触发循环

    // 从未认证 → 已认证（典型场景：session_recover 验证成功 + 主进程 broadcast 新 token）
    // 派发自定义事件让 AuthGuard 等监听者自动重新 checkAuth
    if (!wasAuthed && tokens !== null) {
      try {
        window.dispatchEvent(new CustomEvent('zzzsweet:auth-restored'))
      } catch {}
    }
  }

  private saveTokens(data: TokenData) {
    this.tokenData = data
    localStorage.setItem('auth_tokens', JSON.stringify(data))
    // 同步到主进程
    this.syncToMain(data)
  }

  clearTokens() {
    this.tokenData = null
    localStorage.removeItem('auth_tokens')
    // 同步到主进程
    this.syncToMain(null)
  }

  setTokens(accessToken: string, refreshToken: string, expiresIn: number) {
    const expiresAt = Date.now() + expiresIn * 1000
    this.saveTokens({ accessToken, refreshToken, expiresAt })
  }

  /**
   * 同步 token 到 Electron 主进程
   */
  private syncToMain(tokens: TokenData | null) {
    if (window.electronAPI?.auth?.syncTokens) {
      window.electronAPI.auth.syncTokens(tokens).catch(() => {})
    }
  }

  isAuthenticated(): boolean {
    return this.tokenData !== null && this.tokenData.accessToken !== ''
  }

  private async refreshAccessToken(): Promise<'success' | 'auth_invalid' | 'server_error'> {
    if (!this.tokenData?.refreshToken) {
      return 'auth_invalid'
    }

    try {
      const response = await fetch(`${API_BASE_URL}/auth/refresh`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ refresh_token: this.tokenData.refreshToken }),
      })

      if (!response.ok) {
        if (response.status === 401) {
          // refresh token 真正失效
          // ⚠️ 不再静默 clearTokens：ZzzSweet 产品原则是任何脱离锁屏都要走信任邮箱授权码
          // 通知主进程触发 ExitConfirm session_recover 流程，主进程是 token 权威源
          this.notifySessionExpired()
          return 'auth_invalid'
        }
        // 5xx 等服务器错误，保留 token
        return 'server_error'
      }

      const result: ApiResponse<{
        access_token: string
        refresh_token: string
        expires_in: number
      }> = await response.json()

      if (result.success && result.data) {
        this.setTokens(
          result.data.access_token,
          result.data.refresh_token,
          result.data.expires_in
        )
        return 'success'
      }

      // 200 但 data 异常：同样视为 session 失效（不清 token，走授权码闸门）
      this.notifySessionExpired()
      return 'auth_invalid'
    } catch {
      // 网络错误（服务器不可用），保留 token
      return 'server_error'
    }
  }

  private notifySessionExpired() {
    if (window.electronAPI?.auth?.sessionExpired) {
      window.electronAPI.auth.sessionExpired().catch(() => {})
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

    // 添加认证头
    if (this.tokenData?.accessToken) {
      headers['Authorization'] = `Bearer ${this.tokenData.accessToken}`
    }

    try {
      const response = await fetch(`${API_BASE_URL}${endpoint}`, {
        ...options,
        headers,
      })

      // Token 过期，尝试刷新
      if (response.status === 401 && retry && this.tokenData?.refreshToken) {
        const refreshResult = await this.refreshAccessToken()
        if (refreshResult === 'success') {
          return this.request(endpoint, options, false)
        }
        if (refreshResult === 'server_error') {
          // 服务器不可用导致 refresh 失败，标记为服务器错误（不是 401 认证失败）
          return {
            success: false,
            data: null,
            error: '服务器暂时不可用',
            status: 503,
            timestamp: new Date().toISOString(),
          }
        }
        // auth_invalid: token 已被 refresh 清除，继续解析原始 401
      }

      // 安全解析 JSON（502/503 可能返回空 body 或 HTML）
      let result: any
      try {
        result = await response.json()
      } catch {
        return {
          success: false,
          data: null,
          error: '服务器响应异常',
          status: response.status,
          timestamp: new Date().toISOString(),
        }
      }

      // 处理 HTTP 错误响应（FastAPI HTTPException 返回 { detail: "..." }）
      if (!response.ok) {
        const errorMsg = result.detail || result.error || '请求失败'
        return {
          success: false,
          data: null,
          error: errorMsg,
          status: response.status,
          timestamp: new Date().toISOString(),
        }
      }

      return result
    } catch (error) {
      const rawMsg = error instanceof Error ? error.message : '网络错误'
      const errorMsg = rawMsg === 'Failed to fetch' ? '网络连接失败，请检查网络' : rawMsg
      return {
        success: false,
        data: null,
        error: errorMsg,
        status: 0, // 0 = 网络层失败，fetch 完全无法到达服务器
        timestamp: new Date().toISOString(),
      }
    }
  }

  // GET 请求
  async get<T>(endpoint: string): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'GET' })
  }

  // POST 请求
  async post<T>(endpoint: string, data?: unknown): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, {
      method: 'POST',
      body: data ? JSON.stringify(data) : undefined,
    })
  }

  // PUT 请求
  async put<T>(endpoint: string, data?: unknown): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, {
      method: 'PUT',
      body: data ? JSON.stringify(data) : undefined,
    })
  }

  // DELETE 请求
  async delete<T>(endpoint: string): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'DELETE' })
  }

  // 文件上传（multipart/form-data）。不能手动设 Content-Type，需浏览器自动加 boundary
  async upload<T>(endpoint: string, formData: FormData, retry = true): Promise<ApiResponse<T>> {
    const headers: Record<string, string> = {}
    if (this.tokenData?.accessToken) {
      headers['Authorization'] = `Bearer ${this.tokenData.accessToken}`
    }

    try {
      const response = await fetch(`${API_BASE_URL}${endpoint}`, {
        method: 'POST',
        headers,
        body: formData,
      })

      if (response.status === 401 && retry && this.tokenData?.refreshToken) {
        const refreshResult = await this.refreshAccessToken()
        if (refreshResult === 'success') {
          return this.upload(endpoint, formData, false)
        }
      }

      let result: any
      try {
        result = await response.json()
      } catch {
        return { success: false, data: null, error: '服务器响应异常', status: response.status, timestamp: new Date().toISOString() }
      }

      if (!response.ok) {
        return { success: false, data: null, error: result.detail || result.error || '上传失败', status: response.status, timestamp: new Date().toISOString() }
      }
      return result
    } catch (error) {
      const rawMsg = error instanceof Error ? error.message : '网络错误'
      const errorMsg = rawMsg === 'Failed to fetch' ? '网络连接失败，请检查网络' : rawMsg
      return { success: false, data: null, error: errorMsg, status: 0, timestamp: new Date().toISOString() }
    }
  }

  // 埋点公共字段（惰性获取并缓存；浏览器测试环境无 electronAPI 时为 null）
  private clientInfo: { device_type: string | null; app_version: string | null; device_id: string | null } | null = null

  private async getClientInfo() {
    if (this.clientInfo) return this.clientInfo
    let device_type: string | null = null
    let app_version: string | null = null
    let device_id: string | null = null
    try {
      const platform = window.electronAPI?.app?.platform
      if (platform === 'darwin') device_type = 'macos'
      else if (platform === 'win32') device_type = 'windows'
      else if (platform) device_type = 'linux'
      app_version = (await window.electronAPI?.app?.getVersion()) ?? null
      device_id = (await window.electronAPI?.app?.getDeviceId()) ?? null
    } catch {
      // 拿不到就传 null，不阻塞上报
    }
    this.clientInfo = { device_type, app_version, device_id }
    return this.clientInfo
  }

  // 上报事件（fire-and-forget，失败静默）
  async trackEvent(
    eventName: string,
    properties?: Record<string, unknown>,
    category: 'user_behavior' | 'system_event' | 'error_event' = 'user_behavior'
  ): Promise<void> {
    try {
      const info = await this.getClientInfo()
      await this.post('/analytics/events', {
        events: [{
          event_name: eventName,
          event_category: category,
          timestamp: new Date().toISOString(),
          device_id: info.device_id,
          device_type: info.device_type,
          app_version: info.app_version,
          properties: properties || {},
        }]
      })
    } catch {
      // 忽略上报失败
    }
  }
}

// 单例导出
export const apiClient = new ApiClient()
export type { ApiResponse }
