/**
 * 引导页守卫组件
 * 未完成引导的用户会被重定向到引导页
 */
import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'

interface OnboardingGuardProps {
  children: React.ReactNode
}

export default function OnboardingGuard({ children }: OnboardingGuardProps) {
  const [isCompleted, setIsCompleted] = useState<boolean | null>(null)

  useEffect(() => {
    async function check() {
      // 先查 localStorage（快）
      const lsValue = localStorage.getItem('onboarding_completed')
      console.log('[OnboardingGuard] localStorage onboarding_completed =', lsValue)
      if (lsValue === 'true') {
        setIsCompleted(true)
        return
      }
      // 再查 electron-store（重装 app 后 localStorage 会丢失）
      if (window.electronAPI?.onboarding) {
        const completed = await window.electronAPI.onboarding.isCompleted()
        console.log('[OnboardingGuard] electron-store onboarding =', completed)
        if (completed) {
          localStorage.setItem('onboarding_completed', 'true')
        }
        setIsCompleted(completed)
      } else {
        console.log('[OnboardingGuard] window.electronAPI.onboarding 不存在!')
        setIsCompleted(false)
      }
    }
    check()
  }, [])

  if (isCompleted === null) {
    return (
      <div className="min-h-screen bg-gray-900 flex items-center justify-center">
        <div className="w-12 h-12 border-4 border-blue-500 border-t-transparent rounded-full animate-spin" />
      </div>
    )
  }

  if (!isCompleted) {
    return <Navigate to="/onboarding" replace />
  }

  return <>{children}</>
}
