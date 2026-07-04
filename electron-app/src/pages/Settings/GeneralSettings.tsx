import { useEffect, useState } from 'react'
import { useSettingsStore } from '../../store/settingsStore'
import { useAuthStore } from '../../store/authStore'
import { useToast } from '../../components/Toast'
import AuthCodeModal from './AuthCodeModal'

export default function GeneralSettings() {
  const { settings, verifyAndSaveSecure } = useSettingsStore()
  const { isAuthenticated } = useAuthStore()
  const [originalAutoLaunch, setOriginalAutoLaunch] = useState(true)
  const [loading, setLoading] = useState(true)
  const [showAuthModal, setShowAuthModal] = useState(false)
  const [testLocking, setTestLocking] = useState(false)
  const [showDurationPicker, setShowDurationPicker] = useState(false)
  const [customMinutes, setCustomMinutes] = useState('')
  const toast = useToast()

  // 待修改的值
  const [pendingAutoLaunch, setPendingAutoLaunch] = useState<boolean | null>(null)
  const [pendingForcePreventQuit, setPendingForcePreventQuit] = useState<boolean | null>(null)

  // 强制限制退出（本地策略，从主进程读）
  const [forcePreventQuit, setForcePreventQuit] = useState(false)

  useEffect(() => {
    window.electronAPI.settings.getAutoLaunch().then((enabled) => {
      setOriginalAutoLaunch(enabled)
      setLoading(false)
    })
    // 加载强制限制退出当前状态
    window.electronAPI.settings.get().then((s) => {
      setForcePreventQuit(!!s?.forcePreventQuit)
    })
  }, [])

  // 点击开机自启动开关
  const handleAutoLaunchClick = () => {
    setPendingAutoLaunch(!originalAutoLaunch)
    setPendingForcePreventQuit(null)
    setShowAuthModal(true)
  }

  // 点击强制限制退出开关
  const handleForcePreventQuitClick = () => {
    if (!settings.trustedEmail) {
      toast.show('请先在「邮箱设置」中配置信任邮箱', 'error')
      return
    }
    setPendingForcePreventQuit(!forcePreventQuit)
    setPendingAutoLaunch(null)
    setShowAuthModal(true)
  }

  const handleCancel = () => {
    setPendingAutoLaunch(null)
    setPendingForcePreventQuit(null)
    setShowAuthModal(false)
  }

  const handleAuthSuccess = async () => {
    // 保存开机自启动（本地设置）
    if (pendingAutoLaunch !== null) {
      await window.electronAPI.settings.setAutoLaunch(pendingAutoLaunch)
      setOriginalAutoLaunch(pendingAutoLaunch)
    }
    // 保存强制限制退出（本地设置 + watchdog 安装/卸载）
    if (pendingForcePreventQuit !== null) {
      const next = pendingForcePreventQuit
      try {
        const current = await window.electronAPI.settings.get()
        await window.electronAPI.settings.save({
          ...current,
          forcePreventQuit: next,
          forcePreventQuitEnabledAt: next ? Date.now() : null,
        })
        if (next) {
          const r = await window.electronAPI.watchdog.install()
          if (!r.success) {
            toast.show(`守护进程安装失败：${r.error || '未知错误'}`, 'error')
          } else {
            toast.show('强制限制退出已开启', 'success')
          }
        } else {
          await window.electronAPI.watchdog.uninstall()
          toast.show('强制限制退出已关闭', 'success')
        }
        setForcePreventQuit(next)
      } catch (err) {
        toast.show(err instanceof Error ? err.message : String(err), 'error')
      }
    }
    setPendingAutoLaunch(null)
    setPendingForcePreventQuit(null)
    setShowAuthModal(false)
  }

  const handleVerifyAndSave = async (code: string) => {
    if (pendingAutoLaunch !== null) {
      // 开机自启动是本地设置，验证码通过即可
      // 发一个空的请求验证验证码
      return verifyAndSaveSecure(code, {})
    }
    if (pendingForcePreventQuit !== null) {
      // 强制限制退出也是本地设置，仅校验验证码
      return verifyAndSaveSecure(code, {})
    }
    return { success: false, error: '无修改' }
  }

  const handleTestLockClick = () => {
    if (!isAuthenticated) {
      toast.show('请先登录后再测试锁屏', 'error')
      return
    }
    setCustomMinutes('')
    setShowDurationPicker(true)
  }

  const handleStartTestLock = async (minutes: number) => {
    setShowDurationPicker(false)
    setTestLocking(true)
    try {
      const result = await window.electronAPI.lock.testLock(minutes)
      if (!result.success) {
        toast.show(result.error || '锁屏失败，请重新登录后重试', 'error')
      }
    } catch {
      toast.show('锁屏失败', 'error')
    } finally {
      setTestLocking(false)
    }
  }

  const getModalTitle = () => {
    if (pendingAutoLaunch !== null) {
      return pendingAutoLaunch ? '开启开机自启动需要授权' : '关闭开机自启动需要授权'
    }
    if (pendingForcePreventQuit !== null) {
      return pendingForcePreventQuit ? '开启强制限制退出需要授权' : '关闭强制限制退出需要授权'
    }
    return '修改设置需要授权'
  }

  return (
    <div className="space-y-3">
      {/* 开机自启动 */}
      <div className="flex items-center justify-between">
        <div>
          <label className="text-sm text-gray-700">开机自启动</label>
          <p className="text-xs text-gray-400 mt-0.5">
            系统启动时自动运行 ZzzSweet
          </p>
        </div>
        <button
          onClick={handleAutoLaunchClick}
          disabled={loading}
          className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2 ${
            originalAutoLaunch ? 'bg-blue-500' : 'bg-gray-200'
          } ${loading ? 'opacity-50 cursor-not-allowed' : ''}`}
        >
          <span
            className={`inline-block h-4 w-4 transform rounded-full bg-white transition-transform ${
              originalAutoLaunch ? 'translate-x-6' : 'translate-x-1'
            }`}
          />
        </button>
      </div>

      {/* 强制限制退出 */}
      <div className="flex items-center justify-between">
        <div className="pr-3">
          <label className="text-sm text-gray-700">强制限制退出</label>
          <p className="text-xs text-gray-400 mt-0.5 leading-relaxed">
            开启后，必须输入信任邮箱发来的密码才能关闭软件
          </p>
          {!settings.trustedEmail && (
            <p className="text-xs text-amber-500 mt-0.5">
              请先在「邮箱设置」中配置信任邮箱
            </p>
          )}
        </div>
        <button
          onClick={handleForcePreventQuitClick}
          disabled={!settings.trustedEmail}
          title={!settings.trustedEmail ? '请先配置信任邮箱' : ''}
          className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2 flex-shrink-0 ${
            forcePreventQuit ? 'bg-blue-500' : 'bg-gray-200'
          } ${!settings.trustedEmail ? 'opacity-50 cursor-not-allowed' : ''}`}
        >
          <span
            className={`inline-block h-4 w-4 transform rounded-full bg-white transition-transform ${
              forcePreventQuit ? 'translate-x-6' : 'translate-x-1'
            }`}
          />
        </button>
      </div>

      {/* 测试锁定 */}
      <div className="flex items-center justify-between pt-2 border-t border-gray-100">
        <div>
          <label className="text-sm text-gray-700">测试锁定</label>
          <p className="text-xs text-gray-400 mt-0.5">
            立即触发锁屏以测试功能
          </p>
        </div>
        <button
          onClick={handleTestLockClick}
          disabled={testLocking}
          className={`px-4 py-1.5 text-sm bg-blue-500 text-white rounded-lg hover:bg-blue-600 transition-colors focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2 ${testLocking ? 'opacity-50 cursor-not-allowed' : ''}`}
        >
          {testLocking ? '发送中...' : '立即锁定'}
        </button>
      </div>

      {/* 锁屏时长选择弹窗 */}
      {showDurationPicker && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50">
          <div className="bg-white rounded-xl p-5 w-80 shadow-xl">
            <h3 className="text-base font-medium text-gray-800 mb-4">设置锁屏时长</h3>
            <div className="grid grid-cols-3 gap-2 mb-4">
              {[5, 10, 15, 30, 60, 120].map((min) => (
                <button
                  key={min}
                  onClick={() => handleStartTestLock(min)}
                  className="py-2 px-3 text-sm bg-blue-50 text-blue-600 rounded-lg hover:bg-blue-100 transition-colors"
                >
                  {min < 60 ? `${min} 分钟` : `${min / 60} 小时`}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-2 mb-4">
              <input
                type="number"
                min="1"
                max="480"
                placeholder="自定义分钟数"
                value={customMinutes}
                onChange={(e) => setCustomMinutes(e.target.value)}
                className="flex-1 px-3 py-2 text-sm border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
              <button
                onClick={() => {
                  const mins = parseInt(customMinutes)
                  if (mins > 0 && mins <= 480) {
                    handleStartTestLock(mins)
                  } else {
                    toast.show('请输入 1-480 之间的分钟数', 'error')
                  }
                }}
                disabled={!customMinutes}
                className={`px-4 py-2 text-sm bg-blue-500 text-white rounded-lg hover:bg-blue-600 transition-colors ${!customMinutes ? 'opacity-50 cursor-not-allowed' : ''}`}
              >
                确定
              </button>
            </div>
            <button
              onClick={() => setShowDurationPicker(false)}
              className="w-full py-2 text-sm text-gray-500 hover:text-gray-700 transition-colors"
            >
              取消
            </button>
          </div>
        </div>
      )}

      <AuthCodeModal
        isOpen={showAuthModal}
        onClose={handleCancel}
        onSuccess={handleAuthSuccess}
        onVerify={handleVerifyAndSave}
        title={getModalTitle()}
      />
    </div>
  )
}
