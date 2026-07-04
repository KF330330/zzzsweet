import { useState, useEffect } from 'react'
import { useSettingsStore } from '../../store/settingsStore'

interface AuthCodeModalProps {
  isOpen: boolean
  onClose: () => void
  onSuccess: () => void
  onVerify?: (code: string) => Promise<{ success: boolean; error?: string }>
  title?: string
  description?: string
  targetEmail?: string  // 验证码发送的目标邮箱（不传则发到当前信任邮箱）
}

export default function AuthCodeModal({ isOpen, onClose, onSuccess, onVerify, title, description, targetEmail }: AuthCodeModalProps) {
  const { requestAuthCode, verifyAndSave } = useSettingsStore()

  const [code, setCode] = useState('')
  const [isSending, setIsSending] = useState(false)
  const [isVerifying, setIsVerifying] = useState(false)
  const [cooldown, setCooldown] = useState(0)
  const [error, setError] = useState('')
  const [codeSent, setCodeSent] = useState(false)

  // 冷却计时器
  useEffect(() => {
    if (cooldown > 0) {
      const timer = setTimeout(() => setCooldown(cooldown - 1), 1000)
      return () => clearTimeout(timer)
    }
  }, [cooldown])

  // 重置状态（isOpen 变化或 targetEmail 变化时）
  useEffect(() => {
    if (isOpen) {
      setCode('')
      setError('')
      setCodeSent(false)
      setCooldown(0)
    }
  }, [isOpen, targetEmail])

  const handleSendCode = async () => {
    setIsSending(true)
    setError('')

    const result = await requestAuthCode(targetEmail)

    setIsSending(false)

    if (result.success) {
      setCodeSent(true)
      setCooldown(60) // 60秒冷却
    } else {
      setError(result.error || '发送失败')
    }
  }

  const handleVerify = async () => {
    if (!code.trim()) {
      setError('请输入验证码')
      return
    }

    setIsVerifying(true)
    setError('')

    // 使用自定义的 onVerify 或默认的 verifyAndSave
    const verifyFn = onVerify || verifyAndSave
    const result = await verifyFn(code)

    setIsVerifying(false)

    if (result.success) {
      onSuccess()
    } else {
      setError(result.error || '验证失败')
    }
  }

  if (!isOpen) return null

  return (
    <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50">
      <div className="bg-white rounded-xl shadow-xl w-96 p-6">
        <h3 className="text-lg font-medium text-gray-900 mb-2">
          {title || '修改设置需要授权'}
        </h3>
        <p className="text-sm text-gray-500 mb-4">
          {description || '验证码将发送到信任人邮箱，请向信任人索取验证码后输入。'}
        </p>

        {/* 发送验证码 */}
        <div className="mb-4">
          <button
            onClick={handleSendCode}
            disabled={isSending || cooldown > 0}
            className={`w-full py-2 px-4 rounded-lg text-sm font-medium transition-colors ${
              isSending || cooldown > 0
                ? 'bg-gray-100 text-gray-400 cursor-not-allowed'
                : 'bg-blue-500 text-white hover:bg-blue-600'
            }`}
          >
            {isSending
              ? '发送中...'
              : cooldown > 0
              ? `重新发送 (${cooldown}s)`
              : codeSent
              ? '重新发送验证码'
              : '发送验证码'}
          </button>
        </div>

        {/* 验证码输入 */}
        {codeSent && (
          <div className="mb-4">
            <label className="block text-sm text-gray-600 mb-1">验证码</label>
            <input
              type="text"
              value={code}
              onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
              placeholder="请输入6位验证码"
              maxLength={6}
              className="w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500 text-center text-lg tracking-widest"
              autoFocus
            />
          </div>
        )}

        {/* 错误提示 */}
        {error && (
          <div className="mb-4 text-sm text-red-500 flex items-center gap-1">
            <XIcon />
            <span>{error}</span>
          </div>
        )}

        {/* 操作按钮 */}
        <div className="flex gap-3">
          <button
            onClick={onClose}
            className="flex-1 py-2 px-4 rounded-lg text-sm font-medium bg-gray-100 text-gray-600 hover:bg-gray-200 transition-colors"
          >
            取消
          </button>
          {codeSent && (
            <button
              onClick={handleVerify}
              disabled={isVerifying || code.length !== 6}
              className={`flex-1 py-2 px-4 rounded-lg text-sm font-medium transition-colors ${
                isVerifying || code.length !== 6
                  ? 'bg-gray-100 text-gray-400 cursor-not-allowed'
                  : 'bg-blue-500 text-white hover:bg-blue-600'
              }`}
            >
              {isVerifying ? '验证中...' : '确认'}
            </button>
          )}
        </div>
      </div>
    </div>
  )
}

function XIcon() {
  return (
    <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
    </svg>
  )
}
