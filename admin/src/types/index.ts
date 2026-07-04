// API 响应格式
export interface APIResponse<T> {
  success: boolean
  data: T | null
  error: string | null
  timestamp: string
}

// 登录
export interface LoginRequest {
  email: string
  password: string
}

export interface LoginResponse {
  access_token: string
  token_type: string
  expires_in: number
}

// 仪表板概览
export interface DashboardOverview {
  dau: number
  dau_change: number
  mau: number
  new_users_today: number
  total_users: number
  verified_users: number
  email_verification_rate: number
}

// 趋势数据
export interface TrendsData {
  dates: string[]
  dau: number[]
}

// 官网概览
export interface WebsiteOverview {
  date: string
  uv: number
  uv_change: number
  pv: number
  pv_change: number
  sessions: number
  downloads: number
  download_intel: number
  download_arm: number
  download_rate: number
  traffic_sources: Record<string, number>
  geo_stats: Record<string, number>
}

// 官网趋势
export interface WebsiteTrendsData {
  dates: string[]
  uv: number[]
  pv: number[]
  downloads: number[]
}

// 用户列表项
export interface UserListItem {
  id: string
  email: string
  email_verified: boolean
  is_active: boolean
  created_at: string
  last_active_at: string | null
  device_count: number
}

// 用户列表响应
export interface UsersListResponse {
  users: UserListItem[]
  total: number
  page: number
  limit: number
}

// 用户详情
export interface UserDetail {
  id: string
  email: string
  email_verified: boolean
  is_active: boolean
  created_at: string
  lock_start_time: string | null
  lock_end_time: string | null
  lock_enabled: boolean
  trusted_email: string | null
  timezone: string
  devices: {
    id: string
    device_type: string
    device_name: string
    last_active_at: string | null
  }[]
  recent_events: EventItem[]
}

// 事件项
export interface EventItem {
  id: string
  event_name: string
  event_category: string
  timestamp: string
  user_id: string | null
  device_type: string | null
  app_version: string | null
  properties: Record<string, unknown>
  source: string
}

// 事件列表响应
export interface EventsListResponse {
  events: EventItem[]
  total: number
  has_more: boolean
}
