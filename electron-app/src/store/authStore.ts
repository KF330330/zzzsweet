/**
 * 认证状态管理
 */
import { create } from 'zustand'
import { apiClient } from '../services/api'

interface User {
  id: string
  email: string
  emailVerified: boolean
}

interface AuthStore {
  user: User | null
  isLoading: boolean
  isAuthenticated: boolean
  error: string | null

  // Actions
  login: (email: string, password: string) => Promise<boolean>
  register: (email: string, password: string) => Promise<{ success: boolean; error?: string }>
  logout: () => Promise<void>
  checkAuth: () => Promise<void>
  verifyEmail: (code: string) => Promise<boolean>
  resendVerification: () => Promise<boolean>
  forgotPassword: (email: string) => Promise<boolean>
  resetPassword: (email: string, code: string, newPassword: string) => Promise<boolean>
  clearError: () => void
}

export const useAuthStore = create<AuthStore>((set, get) => ({
  user: null,
  isLoading: false,
  isAuthenticated: false,
  error: null,

  login: async (email: string, password: string) => {
    set({ isLoading: true, error: null })

    const response = await apiClient.post<{
      access_token: string
      refresh_token: string
      expires_in: number
    }>('/auth/login', { email, password })

    if (response.success && response.data) {
      apiClient.setTokens(
        response.data.access_token,
        response.data.refresh_token,
        response.data.expires_in
      )

      // 获取用户信息
      await get().checkAuth()
      return true
    }

    set({
      isLoading: false,
      error: response.error || '登录失败',
    })
    return false
  },

  register: async (email: string, password: string) => {
    set({ isLoading: true, error: null })

    const response = await apiClient.post<{
      id: string
      email: string
      email_verified: boolean
    }>('/auth/register', { email, password })

    set({ isLoading: false })

    if (response.success && response.data) {
      return { success: true }
    }

    const errorMsg = response.error || '注册失败'
    set({ error: errorMsg })
    return { success: false, error: errorMsg }
  },

  logout: async () => {
    apiClient.clearTokens()

    // 清除主进程中的信任邮箱设置，防止锁屏继续触发
    // 走专用 IPC，绕过 settings:save 的 trustedEmail 防空守卫
    if (window.electronAPI?.auth?.clearLocalSettings) {
      await window.electronAPI.auth.clearLocalSettings()
    }

    set({
      user: null,
      isAuthenticated: false,
      error: null,
    })
  },

  checkAuth: async () => {
    set({ isLoading: true })

    // 如果本地没有 token，直接返回未认证状态
    if (!apiClient.isAuthenticated()) {
      set({ user: null, isAuthenticated: false, isLoading: false })
      return
    }

    // 调用后端验证 token 是否有效
    const response = await apiClient.get<{
      id: string
      email: string
      email_verified: boolean
    }>('/auth/me')

    if (response.success && response.data) {
      set({
        user: {
          id: response.data.id,
          email: response.data.email,
          emailVerified: response.data.email_verified,
        },
        isAuthenticated: true,
        isLoading: false,
      })
      // 缓存 email 给 ExitConfirm session_recover 流程使用
      // session_recover 触发时 token 已过期，无法重新拿 user 信息，但能拿到上次登录的 email
      try {
        localStorage.setItem('last_user_email', response.data.email)
      } catch {}
      // 上报活跃事件
      apiClient.trackEvent('app.active')
    } else {
      // 用 HTTP 状态码判断：只有 4xx（如 401）才是 token 真正失效
      // 0 = 网络层失败, 5xx = 服务器错误 → 都保留登录状态
      const status = response.status ?? 0
      const isServerOrNetworkError = status === 0 || status >= 500
      if (isServerOrNetworkError) {
        // 服务器不可用或网络错误，保留本地登录状态
        set({
          isAuthenticated: true,
          isLoading: false,
        })
      } else {
        // token 真过期（4xx）→ 不再静默 clearTokens
        // ApiClient.refreshAccessToken 已经在 refresh 401 时通过 IPC 通知主进程弹 ExitConfirm(session_recover)
        // 这里只把 UI 状态标记为未认证（AuthGuard 会跳登录页或暂停操作），
        // 等用户在 ExitConfirm 输入信任邮箱授权码后，主进程会写入新 token 并 broadcast，
        // 触发 ApiClient 的 onTokensUpdated 回调；那时 UI 流程会再次走 checkAuth 恢复
        set({
          user: null,
          isAuthenticated: false,
          isLoading: false,
        })
      }
    }
  },

  verifyEmail: async (code: string) => {
    const response = await apiClient.post<{ message: string }>('/auth/verify-email', { code })

    if (response.success) {
      // 更新用户状态
      const { user } = get()
      if (user) {
        set({ user: { ...user, emailVerified: true } })
      }
      return true
    }

    set({ error: response.error || '验证失败' })
    return false
  },

  resendVerification: async () => {
    const response = await apiClient.post<{ message: string }>('/auth/resend-verify')
    return response.success
  },

  forgotPassword: async (email: string) => {
    const response = await apiClient.post<{ message: string }>('/auth/forgot-password', { email })
    return response.success
  },

  resetPassword: async (email: string, code: string, newPassword: string) => {
    const response = await apiClient.post<{ message: string }>('/auth/reset-password', {
      email,
      code,
      new_password: newPassword,
    })

    if (!response.success) {
      set({ error: response.error || '重置失败' })
    }
    return response.success
  },

  clearError: () => set({ error: null }),
}))
