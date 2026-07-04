import { HashRouter, Routes, Route } from 'react-router-dom'
import LockScreen from './pages/LockScreen'
import LockScreenSecondary from './pages/LockScreen/LockScreenSecondary'
import Settings from './pages/Settings'
import Diary from './pages/Diary'
import Onboarding from './pages/Onboarding'
import Reminder from './pages/Reminder'
import EmailFailedNotice from './pages/EmailFailedNotice'
import ExitConfirm from './pages/ExitConfirm'
import { Login, Register, ForgotPassword, VerifyEmail } from './pages/Auth'
import AuthGuard from './components/AuthGuard'
import OnboardingGuard from './components/OnboardingGuard'
import Toast from './components/Toast'

function App() {
  return (
    <HashRouter>
      <Toast />
      <Routes>
        {/* 新手引导 */}
        <Route path="/onboarding" element={<Onboarding />} />

        {/* 提醒窗口（系统触发，无需登录验证） */}
        <Route path="/reminder" element={<Reminder />} />
        <Route path="/email-failed" element={<EmailFailedNotice />} />
        <Route path="/exit-confirm" element={<ExitConfirm />} />

        {/* 外接屏锁屏页面（只显示时间，无需登录验证） */}
        <Route path="/lock-secondary" element={<LockScreenSecondary />} />

        {/* 公开路由（需要先完成引导） */}
        <Route path="/login" element={<OnboardingGuard><Login /></OnboardingGuard>} />
        <Route path="/register" element={<OnboardingGuard><Register /></OnboardingGuard>} />
        <Route path="/forgot-password" element={<OnboardingGuard><ForgotPassword /></OnboardingGuard>} />
        <Route path="/verify-email" element={<AuthGuard><VerifyEmail /></AuthGuard>} />

        {/* 锁屏页面（系统触发，无需登录验证） */}
        <Route path="/lock" element={<LockScreen />} />

        {/* 需要登录的路由 */}
        <Route path="/" element={<AuthGuard><Home /></AuthGuard>} />
        <Route path="/settings" element={<AuthGuard><Settings /></AuthGuard>} />
        <Route path="/diary" element={<AuthGuard><Diary /></AuthGuard>} />
      </Routes>
    </HashRouter>
  )
}

// 主页（不显示，仅作为占位）
function Home() {
  return (
    <div className="flex items-center justify-center h-screen bg-gray-100">
      <div className="text-center">
        <h1 className="text-2xl font-bold text-gray-800 mb-2">ZzzSweet</h1>
        <p className="text-gray-600">应用正在后台运行</p>
        <p className="text-gray-500 text-sm mt-2">请通过系统托盘访问</p>
      </div>
    </div>
  )
}

export default App
