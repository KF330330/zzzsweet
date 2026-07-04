/**
 * 日记状态管理
 */
import { create } from 'zustand'
import { apiClient } from '../services/api'

interface DiaryItem {
  id: string
  title: string
  images?: string[]
  created_at: string
  updated_at: string
}

interface DiaryDetail {
  id: string
  title: string
  content: string
  images: string[]
  created_at: string
  updated_at: string
}

interface DiaryStore {
  diaries: DiaryItem[]
  currentDiary: DiaryDetail | null
  isLoading: boolean
  error: string | null

  // Actions
  fetchDiaries: () => Promise<void>
  fetchDiary: (id: string) => Promise<void>
  createDiary: (title: string, content?: string) => Promise<DiaryDetail | null>
  updateDiary: (id: string, data: { title?: string; content?: string; images?: string[] }) => Promise<boolean>
  deleteDiary: (id: string) => Promise<boolean>
  /** 上传一张图片，返回可直链访问的 URL（失败返回 null） */
  uploadImage: (file: File) => Promise<string | null>
  clearCurrent: () => void
}

export const useDiaryStore = create<DiaryStore>((set, get) => ({
  diaries: [],
  currentDiary: null,
  isLoading: false,
  error: null,

  fetchDiaries: async () => {
    set({ isLoading: true, error: null })

    const response = await apiClient.get<DiaryItem[]>('/diaries')

    if (response.success && response.data) {
      set({ diaries: response.data, isLoading: false })
    } else {
      set({ isLoading: false, error: response.error || '获取日记列表失败' })
    }
  },

  fetchDiary: async (id: string) => {
    set({ isLoading: true, error: null })

    const response = await apiClient.get<DiaryDetail>(`/diaries/${id}`)

    if (response.success && response.data) {
      set({ currentDiary: response.data, isLoading: false })
    } else {
      set({ isLoading: false, error: response.error || '获取日记失败' })
    }
  },

  createDiary: async (title: string, content: string = '') => {
    const response = await apiClient.post<DiaryDetail>('/diaries', { title, content })

    if (response.success && response.data) {
      void apiClient.trackEvent('diary.saved', { action: 'create' })
      // 刷新列表
      await get().fetchDiaries()
      return response.data
    }

    set({ error: response.error || '创建日记失败' })
    return null
  },

  updateDiary: async (id: string, data: { title?: string; content?: string; images?: string[] }) => {
    const response = await apiClient.put<DiaryDetail>(`/diaries/${id}`, data)

    if (response.success && response.data) {
      // 更新当前日记
      const { currentDiary } = get()
      if (currentDiary?.id === id) {
        set({ currentDiary: response.data })
      }
      // 刷新列表（更新时间变了）
      await get().fetchDiaries()
      return true
    }

    set({ error: response.error || '更新日记失败' })
    return false
  },

  deleteDiary: async (id: string) => {
    const response = await apiClient.delete(`/diaries/${id}`)

    if (response.success) {
      // 清除当前日记
      const { currentDiary } = get()
      if (currentDiary?.id === id) {
        set({ currentDiary: null })
      }
      // 刷新列表
      await get().fetchDiaries()
      return true
    }

    set({ error: response.error || '删除日记失败' })
    return false
  },

  uploadImage: async (file: File) => {
    const formData = new FormData()
    formData.append('file', file, file.name)
    const response = await apiClient.upload<{ url: string }>('/diaries/images', formData)
    if (response.success && response.data?.url) {
      return response.data.url
    }
    set({ error: response.error || '图片上传失败' })
    return null
  },

  clearCurrent: () => set({ currentDiary: null }),
}))
