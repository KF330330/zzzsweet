import { useRef } from 'react'

interface DiaryPhotoStripProps {
  images: string[]
  theme?: 'light' | 'dark'
  uploading?: boolean
  onPickFile: (file: File) => void
  onRemove: (url: string) => void
}

/**
 * 日记照片缩略图条：横向缩略图 + 删除 + 末尾“添加照片”按钮（走系统文件选择器）。
 * 桌面端添加照片用文件选择器（不涉及锁屏白名单/相机权限，那是安卓的事）。
 */
export default function DiaryPhotoStrip({
  images,
  theme = 'light',
  uploading = false,
  onPickFile,
  onRemove,
}: DiaryPhotoStripProps) {
  const inputRef = useRef<HTMLInputElement>(null)
  const dark = theme === 'dark'
  const tileBg = dark ? 'rgba(255,255,255,0.10)' : '#F0F0EE'
  const fg = dark ? 'rgba(255,255,255,0.7)' : '#999'

  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    if (file) onPickFile(file)
    // 允许再次选择同一文件
    e.target.value = ''
  }

  return (
    <div className="flex items-center gap-2 overflow-x-auto py-1">
      {images.map((url) => (
        <div key={url} className="relative flex-shrink-0 group">
          <img
            src={url}
            alt="日记照片"
            className="w-16 h-16 object-cover rounded-md"
            style={{ backgroundColor: tileBg }}
          />
          <button
            onClick={() => onRemove(url)}
            className="absolute -top-1 -right-1 w-5 h-5 flex items-center justify-center rounded-full text-white opacity-0 group-hover:opacity-100 transition-opacity"
            style={{ backgroundColor: 'rgba(0,0,0,0.6)' }}
            title="删除照片"
          >
            <svg className="w-3 h-3" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>
      ))}

      <button
        onClick={() => inputRef.current?.click()}
        disabled={uploading}
        className="flex-shrink-0 w-16 h-16 rounded-md flex items-center justify-center text-2xl transition-opacity disabled:opacity-50"
        style={{ backgroundColor: tileBg, color: fg, border: `1px dashed ${fg}` }}
        title="添加照片"
      >
        {uploading ? '…' : '+'}
      </button>

      <input
        ref={inputRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={handleChange}
      />
    </div>
  )
}
