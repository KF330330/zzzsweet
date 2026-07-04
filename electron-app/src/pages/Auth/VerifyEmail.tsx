/**
 * 邮箱验证页面
 */
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuthStore } from '../../store/authStore'
import { useToast } from '../../components/Toast'

export default function VerifyEmail() {
  const navigate = useNavigate()
  const { user, verifyEmail, resendVerification, isLoading, error, clearError } = useAuthStore()
  const toast = useToast()

  const [code, setCode] = useState('')
  const [resendCooldown, setResendCooldown] = useState(0)
  const [verified, setVerified] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    clearError()

    const success = await verifyEmail(code)
    if (success) {
      setVerified(true)
      toast.show('验证成功！正在登录...', 'success')
      // 延迟 1.5 秒后跳转，让用户看到成功提示
      setTimeout(() => {
        navigate('/settings')
      }, 1500)
    }
  }

  const handleResend = async () => {
    if (resendCooldown > 0) return

    const success = await resendVerification()
    if (success) {
      toast.show('验证码已重新发送，请查收邮件', 'success')
      setResendCooldown(60)

      const timer = setInterval(() => {
        setResendCooldown((prev) => {
          if (prev <= 1) {
            clearInterval(timer)
            return 0
          }
          return prev - 1
        })
      }, 1000)
    }
  }

  return (
    <div className="min-h-screen bg-gradient-to-b from-gray-900 to-gray-800 flex items-center justify-center p-4">
      <div className="w-full max-w-md">
        {/* Logo */}
        <div className="text-center mb-8">
          <h1 className="text-4xl font-bold text-white mb-2">ZzzSweet</h1>
          <p className="text-gray-400">验证您的邮箱</p>
        </div>

        {/* 验证表单 */}
        <div className="bg-gray-800 rounded-2xl p-8 shadow-xl">
          <h2 className="text-2xl font-semibold text-white mb-4">邮箱验证</h2>
          <p className="text-gray-400 mb-6">
            验证码已发送到 <span className="text-blue-400">{user?.email}</span>，请查收邮件并输入验证码。
          </p>

          <form onSubmit={handleSubmit} className="space-y-5">
            {/* 验证码 */}
            <div>
              <label className="block text-sm font-medium text-gray-300 mb-2">
                验证码
              </label>
              <input
                type="text"
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                className="w-full px-4 py-3 bg-gray-700 border border-gray-600 rounded-lg text-white text-center text-2xl tracking-widest placeholder-gray-400 focus:outline-none focus:border-blue-500 transition-colors"
                placeholder="000000"
                maxLength={6}
                required
              />
            </div>

            {/* 错误提示 */}
            {error && (
              <div className="p-3 bg-red-500/20 border border-red-500/50 rounded-lg text-red-400 text-sm">
                {error}
              </div>
            )}

            {/* 验证按钮 */}
            <button
              type="submit"
              disabled={isLoading || code.length !== 6 || verified}
              className={`w-full py-3 ${verified ? 'bg-green-600' : 'bg-blue-600 hover:bg-blue-700'} disabled:cursor-not-allowed text-white font-medium rounded-lg transition-colors`}
            >
              {verified ? '验证成功 ✓' : isLoading ? '验证中...' : '验证'}
            </button>
          </form>

          {/* 重新发送 */}
          <div className="mt-6 text-center">
            <p className="text-gray-400">
              没收到邮件？{' '}
              <button
                onClick={handleResend}
                disabled={resendCooldown > 0}
                className="text-blue-400 hover:text-blue-300 disabled:text-gray-500 disabled:cursor-not-allowed"
              >
                {resendCooldown > 0 ? `${resendCooldown}秒后可重发` : '重新发送'}
              </button>
            </p>
          </div>
        </div>
      </div>
    </div>
  )
}
