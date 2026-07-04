import { useState, useEffect, useRef } from 'react'
import { useSettingsStore } from '../../store/settingsStore'

export default function QuotesSettings() {
  const { settings, saveQuotesSettings } = useSettingsStore()
  const [localValue, setLocalValue] = useState(settings.motivationalQuotes.join('\n'))
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const saveTimeoutRef = useRef<NodeJS.Timeout | null>(null)

  // 同步外部 settings 变化
  useEffect(() => {
    setLocalValue(settings.motivationalQuotes.join('\n'))
  }, [settings.motivationalQuotes])

  const handleChange = (value: string) => {
    setLocalValue(value)
    setSaved(false)

    // 清除之前的定时器
    if (saveTimeoutRef.current) {
      clearTimeout(saveTimeoutRef.current)
    }

    // 1秒后自动保存
    saveTimeoutRef.current = setTimeout(async () => {
      const quotes = value
        .split('\n')
        .map((q) => q.trim())
        .filter((q) => q.length > 0)

      setSaving(true)
      const result = await saveQuotesSettings(quotes)
      setSaving(false)

      if (result.success) {
        setSaved(true)
        // 2秒后隐藏保存成功提示
        setTimeout(() => setSaved(false), 2000)
      }
    }, 1000)
  }

  // 清理定时器
  useEffect(() => {
    return () => {
      if (saveTimeoutRef.current) {
        clearTimeout(saveTimeoutRef.current)
      }
    }
  }, [])

  return (
    <div className="space-y-3">
      <textarea
        value={localValue}
        onChange={(e) => handleChange(e.target.value)}
        placeholder="每行一条励志语..."
        rows={5}
        className="w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500 resize-none"
      />

      <div className="flex items-center justify-between">
        <p className="text-xs text-gray-400">
          每行一条励志语，锁屏时随机显示
        </p>
        <span className="text-xs text-gray-400">
          {saving ? '保存中...' : saved ? '✓ 已保存' : ''}
        </span>
      </div>
    </div>
  )
}
