import { useState, useEffect, useRef } from 'react'
import { useSettingsStore } from '../../store/settingsStore'
import { useToast } from '../../components/Toast'
import AuthCodeModal from './AuthCodeModal'

export default function TimeSettings() {
  const { settings, originalSettings, verifyAndSaveSecure, saveTimeSettings } = useSettingsStore()
  const toast = useToast()
  const [showAuthModal, setShowAuthModal] = useState(false)
  const [localStart, setLocalStart] = useState(settings.lockStartTime)
  const [localEnd, setLocalEnd] = useState(settings.lockEndTime)
  const [isEditing, setIsEditing] = useState(false)
  const [delayUntilTime, setDelayUntilTime] = useState<string | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)

  // 轮询延迟状态
  useEffect(() => {
    const fetchDelay = async () => {
      if (window.electronAPI?.lock?.getDelayStatus) {
        const status = await window.electronAPI.lock.getDelayStatus()
        setDelayUntilTime(status.isInDelay ? status.delayUntilTime : null)
      }
    }
    fetchDelay()
    const timer = setInterval(fetchDelay, 3_000)
    return () => clearInterval(timer)
  }, [])

  // 同步外部 settings 变化
  useEffect(() => {
    setLocalStart(settings.lockStartTime)
    setLocalEnd(settings.lockEndTime)
  }, [settings.lockStartTime, settings.lockEndTime])

  // 点击外部时恢复原值
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node) && !showAuthModal) {
        setLocalStart(originalSettings.lockStartTime)
        setLocalEnd(originalSettings.lockEndTime)
        setIsEditing(false)
      }
    }

    if (isEditing) {
      document.addEventListener('mousedown', handleClickOutside)
      return () => document.removeEventListener('mousedown', handleClickOutside)
    }
  }, [isEditing, showAuthModal, originalSettings.lockStartTime, originalSettings.lockEndTime])

  const hasChanges = localStart !== originalSettings.lockStartTime ||
                     localEnd !== originalSettings.lockEndTime

  // 首次态：从未设过信任邮箱 → 改时间不需要授权，直接保存
  const isFirstTime = !originalSettings.trustedEmail

  const handleChange = (field: 'start' | 'end', value: string) => {
    setIsEditing(true)
    if (field === 'start') {
      setLocalStart(value)
    } else {
      setLocalEnd(value)
    }
  }

  const handleConfirm = async () => {
    if (isFirstTime) {
      const result = await saveTimeSettings(localStart, localEnd)
      if (result.success) {
        toast.show('锁定时间已保存', 'success')
        setIsEditing(false)
      } else {
        toast.show(result.error || '保存失败', 'error')
      }
      return
    }
    setShowAuthModal(true)
  }

  const handleCancel = () => {
    setLocalStart(originalSettings.lockStartTime)
    setLocalEnd(originalSettings.lockEndTime)
    setIsEditing(false)
    setShowAuthModal(false)
  }

  const handleAuthSuccess = () => {
    setIsEditing(false)
    setShowAuthModal(false)
  }

  const handleVerifyAndSave = async (code: string) => {
    return verifyAndSaveSecure(code, {
      lockStartTime: localStart,
      lockEndTime: localEnd,
    })
  }

  return (
    <div className="space-y-3" ref={containerRef}>
      <div className="flex items-center gap-4">
        <label className="text-sm text-gray-600 w-20">开始时间</label>
        <input
          type="time"
          value={localStart}
          onChange={(e) => handleChange('start', e.target.value)}
          className="px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500 w-32"
        />
      </div>

      <div className="flex items-center gap-4">
        <label className="text-sm text-gray-600 w-20">结束时间</label>
        <input
          type="time"
          value={localEnd}
          onChange={(e) => handleChange('end', e.target.value)}
          className="px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500 w-32"
        />
      </div>

      {delayUntilTime && (
        <p className="text-sm text-amber-500 font-medium">
          ⏳ 延迟中，将在 {delayUntilTime} 恢复锁定
        </p>
      )}

      <div className="flex items-center justify-between">
        <p className="text-xs text-gray-400">
          支持跨日锁定，如 23:00 - 07:00
        </p>
        {hasChanges && (
          <button
            onClick={handleConfirm}
            className="px-4 py-1.5 text-sm bg-blue-500 text-white rounded-lg hover:bg-blue-600 transition-colors"
          >
            {isFirstTime ? '保存' : '确认修改'}
          </button>
        )}
      </div>

      <AuthCodeModal
        isOpen={showAuthModal}
        onClose={handleCancel}
        onSuccess={handleAuthSuccess}
        onVerify={handleVerifyAndSave}
        title="修改锁定时间需要授权"
      />
    </div>
  )
}
