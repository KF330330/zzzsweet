import axios from 'axios'
import type {
  APIResponse,
  LoginRequest,
  LoginResponse,
  DashboardOverview,
  TrendsData,
  WebsiteOverview,
  WebsiteTrendsData,
  UsersListResponse,
  UserDetail,
  EventsListResponse,
} from '../types'

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8000'

const api = axios.create({
  baseURL: `${API_BASE}/api/v1/admin`,
  headers: {
    'Content-Type': 'application/json',
  },
})

// 请求拦截器：添加 token
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('admin_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截器：处理 401
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('admin_token')
      window.location.href = '/login'
    }
    return Promise.reject(error)
  }
)

// 认证
export const authApi = {
  login: async (data: LoginRequest): Promise<LoginResponse> => {
    const res = await api.post<LoginResponse>('/auth/login', data)
    return res.data
  },
  me: async () => {
    const res = await api.get('/auth/me')
    return res.data
  },
}

// 仪表板
export const dashboardApi = {
  getOverview: async (): Promise<DashboardOverview> => {
    const res = await api.get<APIResponse<DashboardOverview>>('/dashboard/overview')
    return res.data.data!
  },
  getTrends: async (days = 30): Promise<TrendsData> => {
    const res = await api.get<APIResponse<TrendsData>>('/dashboard/trends', {
      params: { days },
    })
    return res.data.data!
  },
  getWebsiteOverview: async (): Promise<WebsiteOverview> => {
    const res = await api.get<APIResponse<WebsiteOverview>>('/dashboard/website/overview')
    return res.data.data!
  },
  getWebsiteTrends: async (days = 30): Promise<WebsiteTrendsData> => {
    const res = await api.get<APIResponse<WebsiteTrendsData>>('/dashboard/website/trends', {
      params: { days },
    })
    return res.data.data!
  },
  syncWebsiteData: async () => {
    const res = await api.post('/dashboard/website/sync')
    return res.data
  },
}

// 用户管理
export const usersApi = {
  getList: async (params: {
    page?: number
    limit?: number
    search?: string
    verified?: boolean
    active?: boolean
  }): Promise<UsersListResponse> => {
    const res = await api.get<APIResponse<UsersListResponse>>('/users', { params })
    return res.data.data!
  },
  getDetail: async (userId: string): Promise<UserDetail> => {
    const res = await api.get<APIResponse<UserDetail>>(`/users/${userId}`)
    return res.data.data!
  },
}

// 事件查询
export const eventsApi = {
  getList: async (params: {
    event_name?: string
    event_category?: string
    user_id?: string
    start_date?: string
    end_date?: string
    limit?: number
    offset?: number
  }): Promise<EventsListResponse> => {
    const res = await api.get<APIResponse<EventsListResponse>>('/events', { params })
    return res.data.data!
  },
}

export default api
