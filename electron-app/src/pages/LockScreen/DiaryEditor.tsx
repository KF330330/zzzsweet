import { useState, useEffect, useCallback, useRef } from 'react'
import MarkdownEditor from '../../components/MarkdownEditor'
import DiaryPhotoStrip from '../../components/DiaryPhotoStrip'
import { useDiaryStore } from '../../store/diaryStore'

interface DiaryEditorProps {
  isOpen: boolean
  onClose: () => void
}

export default function DiaryEditor({ isOpen, onClose }: DiaryEditorProps) {
  const {
    diaries,
    currentDiary,
    fetchDiaries,
    fetchDiary,
    createDiary,
    updateDiary,
    deleteDiary,
    uploadImage,
    clearCurrent,
  } = useDiaryStore()

  const [content, setContent] = useState('')
  const [images, setImages] = useState<string[]>([])
  const [uploadingImage, setUploadingImage] = useState(false)
  const [isEditingTitle, setIsEditingTitle] = useState(false)
  const [editingTitle, setEditingTitle] = useState('')
  const [saveStatus, setSaveStatus] = useState<'saved' | 'saving' | 'idle'>('idle')
  const saveTimeoutRef = useRef<NodeJS.Timeout | null>(null)

  // 初始化：打开时加载列表
  useEffect(() => {
    if (isOpen) {
      fetchDiaries()
    } else {
      // 关闭时重置状态
      clearCurrent()
      setContent('')
      setSaveStatus('idle')
    }
  }, [isOpen, fetchDiaries, clearCurrent])

  // 当前日记变化时更新内容
  useEffect(() => {
    if (currentDiary) {
      setContent(currentDiary.content)
      setImages(currentDiary.images || [])
      setSaveStatus('idle')
    }
  }, [currentDiary])

  // 添加/删除照片：上传后追加并保存
  const handlePickFile = async (file: File) => {
    if (!currentDiary) return
    setUploadingImage(true)
    const url = await uploadImage(file)
    setUploadingImage(false)
    if (!url) return
    const next = [...images, url]
    setImages(next)
    await updateDiary(currentDiary.id, { images: next })
  }

  const handleRemoveImage = async (url: string) => {
    if (!currentDiary) return
    const next = images.filter((u) => u !== url)
    setImages(next)
    await updateDiary(currentDiary.id, { images: next })
  }

  // 选择日记
  const handleSelectDiary = async (id: string) => {
    // 切换前先保存当前日记
    if (currentDiary && saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
      await updateDiary(currentDiary.id, { content })
    }
    await fetchDiary(id)
  }

  // 自动保存
  const autoSave = useCallback(async (id: string, text: string) => {
    setSaveStatus('saving')
    await updateDiary(id, { content: text })
    setSaveStatus('saved')
    setTimeout(() => setSaveStatus('idle'), 2000)
  }, [updateDiary])

  // 内容变化时触发自动保存（防抖）
  const handleContentChange = (newContent: string) => {
    setContent(newContent)
    if (!currentDiary) return

    if (saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
    }

    saveTimeoutRef.current = setTimeout(() => {
      autoSave(currentDiary.id, newContent)
    }, 500)
  }

  // 组件卸载或关闭时保存
  useEffect(() => {
    return () => {
      if (saveTimeoutRef.current) {
        clearTimeout(saveTimeoutRef.current)
      }
    }
  }, [])

  // 新建日记
  const handleCreate = async () => {
    const now = new Date()
    const title = formatDateTime(now)
    const diary = await createDiary(title)
    if (diary) {
      await fetchDiary(diary.id)
    }
  }

  // 删除日记
  const handleDelete = async () => {
    if (!currentDiary) return
    if (!confirm(`确定要删除「${currentDiary.title}」吗？`)) return

    if (saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
    }

    await deleteDiary(currentDiary.id)
    clearCurrent()
    setContent('')
  }

  // 开始编辑标题
  const handleStartEditTitle = () => {
    if (currentDiary) {
      setEditingTitle(currentDiary.title)
      setIsEditingTitle(true)
    }
  }

  // 保存标题
  const handleSaveTitle = async () => {
    if (!currentDiary || !editingTitle.trim()) {
      setIsEditingTitle(false)
      return
    }

    const newTitle = editingTitle.trim()
    if (newTitle === currentDiary.title) {
      setIsEditingTitle(false)
      return
    }

    await updateDiary(currentDiary.id, { title: newTitle })
    setIsEditingTitle(false)
  }

  // 关闭前保存
  const handleClose = async () => {
    if (currentDiary && saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
      await updateDiary(currentDiary.id, { content })
    }
    onClose()
  }

  if (!isOpen) return null

  return (
    <div className="fixed inset-0 bg-black/95 flex z-50">
      {/* 左侧边栏 */}
      <div className="w-56 flex flex-col bg-gray-900/80 border-r border-gray-800">
        {/* 标题和关闭按钮 */}
        <div className="p-4 flex items-center justify-between border-b border-gray-800">
          <span className="text-gray-300 text-sm font-medium">日记</span>
          <button
            onClick={handleClose}
            className="text-gray-500 hover:text-gray-300 transition-colors"
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        {/* 新建按钮 */}
        <div className="p-3">
          <button
            onClick={handleCreate}
            className="w-full py-2.5 text-sm rounded-lg bg-gray-800 text-gray-300 hover:bg-gray-700 transition-colors"
          >
            + 新建日记
          </button>
        </div>

        {/* 日记列表 */}
        <div className="flex-1 overflow-y-auto px-2 pb-2">
          {diaries.length === 0 ? (
            <div className="py-8 text-center text-sm text-gray-600">
              暂无日记
            </div>
          ) : (
            diaries.map(diary => (
              <div
                key={diary.id}
                onClick={() => handleSelectDiary(diary.id)}
                className={`px-3 py-2.5 rounded-lg mb-1 cursor-pointer transition-all text-sm ${
                  currentDiary?.id === diary.id
                    ? 'bg-gray-700 text-white'
                    : 'text-gray-400 hover:bg-gray-800 hover:text-gray-300'
                }`}
              >
                {diary.title}
              </div>
            ))
          )}
        </div>
      </div>

      {/* 右侧主内容区 */}
      <div className="flex-1 flex flex-col">
        {currentDiary ? (
          <>
            {/* 顶部栏 */}
            <div className="h-12 px-6 flex items-center justify-between border-b border-gray-800">
              <div className="flex items-center gap-3">
                {isEditingTitle ? (
                  <input
                    type="text"
                    value={editingTitle}
                    onChange={(e) => setEditingTitle(e.target.value)}
                    onBlur={handleSaveTitle}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter') handleSaveTitle()
                      if (e.key === 'Escape') setIsEditingTitle(false)
                    }}
                    className="px-2 py-1 text-sm bg-gray-800 border border-gray-600 rounded text-white focus:outline-none focus:border-gray-500"
                    autoFocus
                  />
                ) : (
                  <span
                    className="text-sm text-gray-200 cursor-pointer hover:text-white"
                    onClick={handleStartEditTitle}
                  >
                    {currentDiary.title}
                  </span>
                )}
                {saveStatus !== 'idle' && (
                  <span className="text-xs text-gray-500">
                    {saveStatus === 'saving' ? '保存中' : '已保存'}
                  </span>
                )}
              </div>
              <button
                onClick={handleDelete}
                className="text-xs px-3 py-1.5 rounded text-gray-500 hover:text-red-400 hover:bg-red-900/30 transition-colors"
              >
                删除
              </button>
            </div>

            {/* 编辑区域 */}
            <div className="flex-1 overflow-hidden">
              <MarkdownEditor
                value={content}
                onChange={handleContentChange}
                placeholder="写点什么吧...放松心情，整理思绪"
                theme="dark"
              />
            </div>

            {/* 照片 */}
            <div className="px-6 py-2 border-t border-gray-800">
              <DiaryPhotoStrip
                images={images}
                theme="dark"
                uploading={uploadingImage}
                onPickFile={handlePickFile}
                onRemove={handleRemoveImage}
              />
            </div>
          </>
        ) : (
          <div className="flex-1 flex items-center justify-center">
            <div className="text-center">
              <p className="text-gray-600 text-sm mb-4">选择或创建日记</p>
              <button
                onClick={handleCreate}
                className="px-4 py-2 text-sm rounded-lg bg-blue-600 text-white hover:bg-blue-500 transition-colors"
              >
                开始写日记
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

// 格式化日期时间 YYYY-MM-DD_HH-MM
function formatDateTime(date: Date): string {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${year}-${month}-${day}_${hours}-${minutes}`
}
