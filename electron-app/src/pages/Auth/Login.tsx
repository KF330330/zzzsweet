/**
 * 登录页面
 */
import { useState, useEffect } from 'react'
import { useNavigate, useLocation, Link } from 'react-router-dom'
import { useAuthStore } from '../../store/authStore'

const SAVED_EMAIL_KEY = 'saved_login_email'

export default function Login() {
  const navigate = useNavigate()
  const location = useLocation()
  const { login, isLoading, error, clearError } = useAuthStore()

  // 检查是否从注册页跳转过来
  const justRegistered = location.state?.registered === true

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  // 加载保存的邮箱
  useEffect(() => {
    const savedEmail = localStorage.getItem(SAVED_EMAIL_KEY)
    if (savedEmail) {
      setEmail(savedEmail)
    }
  }, [])

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    clearError()

    const success = await login(email, password)
    if (success) {
      // 保存邮箱以便下次登录
      localStorage.setItem(SAVED_EMAIL_KEY, email)

      // 获取最新的用户状态
      const currentUser = useAuthStore.getState().user
      if (currentUser && !currentUser.emailVerified) {
        // 邮箱未验证，跳转到验证页面
        navigate('/verify-email')
      } else {
        // 已验证，跳转到设置页面
        navigate('/settings')
      }
    }
  }

  return (
    <div className="min-h-screen bg-gradient-to-b from-gray-900 to-gray-800 flex items-center justify-center p-4">
      <div className="w-full max-w-md">
        {/* Logo */}
        <div className="text-center mb-8">
          <h1 className="text-4xl font-bold text-white mb-2">ZzzSweet</h1>
          <p className="text-gray-400">帮助您养成健康的睡眠习惯</p>
        </div>

        {/* 登录表单 */}
        <div className="bg-gray-800 rounded-2xl p-8 shadow-xl">
          <h2 className="text-2xl font-semibold text-white mb-6">登录</h2>

          <form onSubmit={handleSubmit} className="space-y-5">
            {/* 邮箱 */}
            <div>
              <label className="block text-sm font-medium text-gray-300 mb-2">
                邮箱
              </label>
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                className="w-full px-4 py-3 bg-gray-700 border border-gray-600 rounded-lg text-white placeholder-gray-400 focus:outline-none focus:border-blue-500 transition-colors"
                placeholder="your@email.com"
                required
              />
            </div>

            {/* 密码 */}
            <div>
              <label className="block text-sm font-medium text-gray-300 mb-2">
                密码
              </label>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                className="w-full px-4 py-3 bg-gray-700 border border-gray-600 rounded-lg text-white placeholder-gray-400 focus:outline-none focus:border-blue-500 transition-colors"
                placeholder="••••••••"
                required
              />
            </div>

            {/* 注册成功提示 */}
            {justRegistered && (
              <div className="p-3 bg-green-500/20 border border-green-500/50 rounded-lg text-green-400 text-sm">
                注册成功！请使用您的邮箱和密码登录
              </div>
            )}

            {/* 错误提示 */}
            {error && (
              <div className="p-3 bg-red-500/20 border border-red-500/50 rounded-lg text-red-400 text-sm">
                {error}
              </div>
            )}

            {/* 登录按钮 */}
            <button
              type="submit"
              disabled={isLoading}
              className="w-full py-3 bg-blue-600 hover:bg-blue-700 disabled:bg-blue-800 disabled:cursor-not-allowed text-white font-medium rounded-lg transition-colors"
            >
              {isLoading ? '登录中...' : '登录'}
            </button>
          </form>

          {/* 链接 */}
          <div className="mt-6 space-y-3 text-center">
            <p className="text-gray-400">
              还没有账号？{' '}
              <Link to="/register" className="text-blue-400 hover:text-blue-300">
                立即注册
              </Link>
            </p>
            <Link to="/forgot-password" className="text-gray-500 hover:text-gray-400 text-sm">
              忘记密码？
            </Link>
          </div>
        </div>
      </div>
    </div>
  )
}
