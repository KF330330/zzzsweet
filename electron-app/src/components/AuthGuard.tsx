/**
 * 路由保护组件
 */
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuthStore } from '../store/authStore'

interface AuthGuardProps {
  children: React.ReactNode
}

export default function AuthGuard({ children }: AuthGuardProps) {
  const navigate = useNavigate()
  const { isAuthenticated, isLoading, checkAuth } = useAuthStore()
  const [hasChecked, setHasChecked] = useState(false)

  useEffect(() => {
    checkAuth().then(() => {
      setHasChecked(true)
    })
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // 监听"token 从无到有"事件（session_recover 验证成功后主进程 broadcast 新 token 触发）
  // 自动重新 checkAuth 拿回用户信息，避免 UI 还停留在"未认证"状态
  useEffect(() => {
    const handler = () => {
      checkAuth()
    }
    window.addEventListener('zzzsweet:auth-restored', handler)
    return () => window.removeEventListener('zzzsweet:auth-restored', handler)
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    // 只有在 checkAuth 完成后才检查是否需要重定向
    if (hasChecked && !isLoading && !isAuthenticated) {
      async function checkOnboarding() {
        // 先查 localStorage（快）
        let onboardingCompleted = localStorage.getItem('onboarding_completed') === 'true'
        // 再查 electron-store（重装 app 后 localStorage 会丢失）
        if (!onboardingCompleted && window.electronAPI?.onboarding) {
          onboardingCompleted = await window.electronAPI.onboarding.isCompleted()
          if (onboardingCompleted) {
            localStorage.setItem('onboarding_completed', 'true')
          }
        }
        if (onboardingCompleted) {
          navigate('/login')
        } else {
          navigate('/onboarding')
        }
      }
      checkOnboarding()
    }
  }, [hasChecked, isLoading, isAuthenticated, navigate])

  // 在 checkAuth 完成前显示 loading
  if (!hasChecked || isLoading) {
    return (
      <div className="min-h-screen bg-gray-900 flex items-center justify-center">
        <div className="text-center">
          <div className="w-12 h-12 border-4 border-blue-500 border-t-transparent rounded-full animate-spin mx-auto mb-4" />
          <p className="text-gray-400">加载中...</p>
        </div>
      </div>
    )
  }

  if (!isAuthenticated) {
    return null
  }

  return <>{children}</>
}
