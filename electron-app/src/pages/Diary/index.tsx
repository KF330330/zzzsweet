import { useState, useEffect, useCallback, useRef } from 'react'
import MarkdownEditor from '../../components/MarkdownEditor'
import ConfirmDialog from '../../components/ConfirmDialog'
import DiaryPhotoStrip from '../../components/DiaryPhotoStrip'
import { useDiaryStore } from '../../store/diaryStore'

export default function Diary() {
  const {
    diaries,
    currentDiary,
    isLoading,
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
  const [deleteTarget, setDeleteTarget] = useState<{ id: string; title: string } | null>(null)
  const saveTimeoutRef = useRef<NodeJS.Timeout | null>(null)

  // 加载日记列表
  useEffect(() => {
    fetchDiaries()
  }, [fetchDiaries])

  // 当前日记变化时更新内容
  useEffect(() => {
    if (currentDiary) {
      setContent(currentDiary.content)
      setImages(currentDiary.images || [])
      setSaveStatus('idle')
    }
  }, [currentDiary])

  // 添加照片：上传成功后追加并保存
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

  // 组件卸载时保存
  useEffect(() => {
    return () => {
      if (saveTimeoutRef.current) {
        clearTimeout(saveTimeoutRef.current)
      }
    }
  }, [])

  // 确认删除日记
  const handleConfirmDelete = async () => {
    if (!deleteTarget) return

    if (saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
    }

    await deleteDiary(deleteTarget.id)
    if (currentDiary?.id === deleteTarget.id) {
      clearCurrent()
      setContent('')
    }
    setDeleteTarget(null)
  }

  // 新建日记
  const handleCreate = async () => {
    const now = new Date()
    const title = formatDateTime(now)
    const diary = await createDiary(title)
    if (diary) {
      await fetchDiary(diary.id)
    }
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

  // 格式化日期时间
  const formatDateTime = (date: Date): string => {
    const year = date.getFullYear()
    const month = String(date.getMonth() + 1).padStart(2, '0')
    const day = String(date.getDate()).padStart(2, '0')
    const hours = String(date.getHours()).padStart(2, '0')
    const minutes = String(date.getMinutes()).padStart(2, '0')
    return `${year}-${month}-${day}_${hours}-${minutes}`
  }

  if (isLoading && diaries.length === 0) {
    return (
      <div className="h-screen flex items-center justify-center" style={{ backgroundColor: '#FAFAF8' }}>
        <p style={{ color: '#999' }}>加载中...</p>
      </div>
    )
  }

  return (
    <div className="h-screen flex" style={{ backgroundColor: '#FAFAF8' }}>
      {/* 左侧边栏 */}
      <div className="w-52 flex flex-col" style={{ backgroundColor: '#F5F5F3' }}>
        {/* 新建按钮 */}
        <div className="p-3">
          <button
            onClick={handleCreate}
            className="w-full py-2 text-sm rounded-md transition-all"
            style={{ backgroundColor: '#EAEAE8', color: '#666' }}
            onMouseEnter={(e) => e.currentTarget.style.backgroundColor = '#E0E0DE'}
            onMouseLeave={(e) => e.currentTarget.style.backgroundColor = '#EAEAE8'}
          >
            + 新建日记
          </button>
        </div>

        {/* 日记列表 */}
        <div className="flex-1 overflow-y-auto px-2 pb-2">
          {diaries.length === 0 ? (
            <div className="py-8 text-center text-sm" style={{ color: '#999' }}>
              暂无日记
            </div>
          ) : (
            diaries.map(diary => (
              <div
                key={diary.id}
                onClick={() => handleSelectDiary(diary.id)}
                className="group px-3 py-2.5 rounded-md mb-0.5 cursor-pointer transition-all text-sm flex items-center justify-between"
                style={{
                  backgroundColor: currentDiary?.id === diary.id ? '#fff' : 'transparent',
                  color: currentDiary?.id === diary.id ? '#333' : '#666',
                  boxShadow: currentDiary?.id === diary.id ? '0 1px 3px rgba(0,0,0,0.08)' : 'none'
                }}
              >
                <span className="truncate">{diary.title}</span>
                <button
                  onClick={(e) => {
                    e.stopPropagation()
                    setDeleteTarget({ id: diary.id, title: diary.title })
                  }}
                  className="opacity-0 group-hover:opacity-100 w-5 h-5 flex items-center justify-center rounded hover:bg-red-100 text-gray-400 hover:text-red-500 transition-all"
                >
                  <svg className="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
                  </svg>
                </button>
              </div>
            ))
          )}
        </div>
      </div>

      {/* 右侧主内容区 */}
      <div className="flex-1 flex flex-col bg-white">
        {currentDiary ? (
          <>
            {/* 顶部栏 */}
            <div className="h-11 px-5 flex items-center" style={{ borderBottom: '1px solid #EAEAEA' }}>
              <div className="flex items-center gap-2">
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
                    className="px-2 py-0.5 text-sm border rounded focus:outline-none"
                    style={{ borderColor: '#DDD', color: '#333' }}
                    autoFocus
                  />
                ) : (
                  <span
                    className="text-sm cursor-pointer"
                    style={{ color: '#333' }}
                    onClick={handleStartEditTitle}
                  >
                    {currentDiary.title}
                  </span>
                )}
                {saveStatus !== 'idle' && (
                  <span className="text-xs" style={{ color: '#BBB' }}>
                    {saveStatus === 'saving' ? '保存中' : '已保存'}
                  </span>
                )}
              </div>
            </div>

            {/* 编辑区域 */}
            <div className="flex-1 overflow-hidden">
              <MarkdownEditor
                value={content}
                onChange={handleContentChange}
                placeholder="写点什么..."
                theme="light"
              />
            </div>

            {/* 照片 */}
            <div className="px-5 py-2" style={{ borderTop: '1px solid #EAEAEA' }}>
              <DiaryPhotoStrip
                images={images}
                theme="light"
                uploading={uploadingImage}
                onPickFile={handlePickFile}
                onRemove={handleRemoveImage}
              />
            </div>
          </>
        ) : (
          <div className="flex-1 flex items-center justify-center">
            <p style={{ color: '#CCC', fontSize: '14px' }}>选择或创建日记</p>
          </div>
        )}
      </div>

      {/* 删除确认对话框 */}
      <ConfirmDialog
        isOpen={!!deleteTarget}
        title="删除日记"
        message={`确定要删除「${deleteTarget?.title}」吗？此操作不可恢复。`}
        confirmText="删除"
        cancelText="取消"
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  )
}
