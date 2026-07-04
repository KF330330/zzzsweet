import { create } from 'zustand'
import { authApi } from '../services/api'

interface AuthState {
  token: string | null
  isAuthenticated: boolean
  isLoading: boolean
  error: string | null
  login: (email: string, password: string) => Promise<boolean>
  logout: () => void
  checkAuth: () => void
}

export const useAuthStore = create<AuthState>((set) => ({
  token: localStorage.getItem('admin_token'),
  isAuthenticated: !!localStorage.getItem('admin_token'),
  isLoading: false,
  error: null,

  login: async (email: string, password: string) => {
    set({ isLoading: true, error: null })
    try {
      const res = await authApi.login({ email, password })
      localStorage.setItem('admin_token', res.access_token)
      set({ token: res.access_token, isAuthenticated: true, isLoading: false })
      return true
    } catch (err: unknown) {
      const error = err as { response?: { data?: { detail?: string } } }
      set({
        error: error.response?.data?.detail || '登录失败',
        isLoading: false,
      })
      return false
    }
  },

  logout: () => {
    localStorage.removeItem('admin_token')
    set({ token: null, isAuthenticated: false })
  },

  checkAuth: () => {
    const token = localStorage.getItem('admin_token')
    set({ token, isAuthenticated: !!token })
  },
}))
