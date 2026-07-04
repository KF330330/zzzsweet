import { useState, useEffect, useRef } from 'react'
import { useSettingsStore } from '../../store/settingsStore'
import { useToast } from '../../components/Toast'
import AuthCodeModal from './AuthCodeModal'

type Step = 'idle' | 'authorize' | 'confirm'

export default function EmailSettings() {
  const { settings, originalSettings, verifyAndSaveSecure, loadSettings } = useSettingsStore()
  const toast = useToast()
  const [localEmail, setLocalEmail] = useState(settings.trustedEmail)
  const [isEditing, setIsEditing] = useState(false)  // 是否处于编辑模式（已获得修改权限）
  const [step, setStep] = useState<Step>('idle')
  const containerRef = useRef<HTMLDivElement>(null)

  // 同步外部 settings 变化
  useEffect(() => {
    setLocalEmail(settings.trustedEmail)
  }, [settings.trustedEmail])

  // 点击外部时取消编辑
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setLocalEmail(originalSettings.trustedEmail)
        setIsEditing(false)
      }
    }

    if (isEditing && step === 'idle') {
      document.addEventListener('mousedown', handleClickOutside)
      return () => document.removeEventListener('mousedown', handleClickOutside)
    }
  }, [isEditing, step, originalSettings.trustedEmail])

  const hasChanges = localEmail !== originalSettings.trustedEmail
  const isFirstTime = !originalSettings.trustedEmail

  // 点击"修改"按钮 - 需要验证当前邮箱获得权限
  const handleClickEdit = () => {
    setStep('authorize')
  }

  // 点击"保存"按钮 - 需要验证新邮箱
  const handleClickSave = () => {
    setStep('confirm')
  }

  // 首次设置：点击"设置"按钮
  const handleClickSetup = () => {
    setStep('confirm')
  }

  // 关闭弹窗
  const handleCloseModal = () => {
    setStep('idle')
  }

  // 授权成功：进入编辑模式
  const handleAuthorizeSuccess = () => {
    setIsEditing(true)
    setStep('idle')
    toast.show('验证成功，可以修改邮箱了', 'success')
  }

  // 授权验证：只验证验证码
  const handleAuthorizeVerify = async (code: string) => {
    return verifyAndSaveSecure(code, {})
  }

  // 保存成功：退出编辑模式
  const handleConfirmSuccess = async () => {
    setIsEditing(false)
    setStep('idle')
    toast.show(isFirstTime ? '信任邮箱设置成功' : '信任邮箱修改成功', 'success')
    await loadSettings()
  }

  // 保存验证：验证新邮箱并保存
  const handleConfirmVerify = async (code: string) => {
    return verifyAndSaveSecure(code, {
      trustedEmail: localEmail,
    })
  }

  // 获取弹窗配置
  const getModalConfig = () => {
    if (step === 'authorize') {
      return {
        title: '验证身份',
        description: `验证码将发送到当前信任邮箱 ${originalSettings.trustedEmail}，请向信任人索取验证码。`,
        targetEmail: undefined,
        onSuccess: handleAuthorizeSuccess,
        onVerify: handleAuthorizeVerify,
      }
    }
    if (step === 'confirm') {
      return {
        title: isFirstTime ? '验证信任邮箱' : '验证新邮箱',
        description: `验证码将发送到邮箱 ${localEmail}，请联系信任人获取验证码。`,
        targetEmail: localEmail,
        onSuccess: handleConfirmSuccess,
        onVerify: handleConfirmVerify,
      }
    }
    return null
  }

  const modalConfig = getModalConfig()

  // 首次设置时：居中显示 + 红色提醒
  if (isFirstTime) {
    return (
      <div className="flex flex-col items-center py-4" ref={containerRef}>
        <div className="w-full max-w-md space-y-4">
          {/* 红色提醒框 */}
          <div className="bg-red-50 border border-red-200 rounded-lg p-4">
            <div className="flex items-center gap-2 text-red-600 mb-2">
              <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
              </svg>
              <span className="font-medium">请先设置信任邮箱</span>
            </div>
            <p className="text-sm text-red-500">
              每日解锁密码将发送到信任邮箱，设置后才能使用锁屏功能
            </p>
          </div>

          {/* 输入框 */}
          <div className="flex items-center gap-3">
            <label className="text-sm text-gray-600 w-20 flex-shrink-0">信任邮箱</label>
            <input
              type="email"
              value={localEmail}
              onChange={(e) => setLocalEmail(e.target.value)}
              placeholder="friend@example.com"
              className="flex-1 px-3 py-2 border border-red-300 rounded-lg focus:outline-none focus:ring-2 focus:ring-red-500 bg-white"
            />
            {localEmail && (
              <button
                onClick={handleClickSetup}
                className="px-4 py-1.5 text-sm bg-red-500 text-white rounded-lg hover:bg-red-600 transition-colors flex-shrink-0"
              >
                设置
              </button>
            )}
          </div>
        </div>

        {modalConfig && (
          <AuthCodeModal
            isOpen={step !== 'idle'}
            onClose={handleCloseModal}
            onSuccess={modalConfig.onSuccess}
            onVerify={modalConfig.onVerify}
            title={modalConfig.title}
            description={modalConfig.description}
            targetEmail={modalConfig.targetEmail}
          />
        )}
      </div>
    )
  }

  // 已设置：正常显示
  return (
    <div className="space-y-3" ref={containerRef}>
      <div className="flex items-center gap-4">
        <label className="text-sm text-gray-600 w-20">信任邮箱</label>
        {isEditing ? (
          // 编辑模式：可以修改，点击外部自动取消
          <>
            <input
              type="email"
              value={localEmail}
              onChange={(e) => setLocalEmail(e.target.value)}
              placeholder="friend@example.com"
              className="flex-1 px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500"
              autoFocus
            />
            {hasChanges && (
              <button
                onClick={handleClickSave}
                className="px-4 py-1.5 text-sm bg-blue-500 text-white rounded-lg hover:bg-blue-600 transition-colors"
              >
                保存
              </button>
            )}
          </>
        ) : (
          // 只读模式：显示当前邮箱和修改按钮
          <>
            <span className="flex-1 px-3 py-2 text-gray-700">
              {originalSettings.trustedEmail}
            </span>
            <button
              onClick={handleClickEdit}
              className="px-4 py-1.5 text-sm text-blue-500 hover:text-blue-600 transition-colors"
            >
              修改
            </button>
          </>
        )}
      </div>

      <p className="text-xs text-gray-400 ml-24">
        每日解锁密码将发送到此邮箱，请填写您信任的人的邮箱地址
      </p>

      {modalConfig && (
        <AuthCodeModal
          isOpen={step !== 'idle'}
          onClose={handleCloseModal}
          onSuccess={modalConfig.onSuccess}
          onVerify={modalConfig.onVerify}
          title={modalConfig.title}
          description={modalConfig.description}
          targetEmail={modalConfig.targetEmail}
        />
      )}
    </div>
  )
}
