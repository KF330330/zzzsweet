/**
 * 新手引导页面
 */
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'

const slides = [
  {
    icon: '🌙',
    title: '欢迎使用 ZzzSweet',
    description: '帮助您养成健康的睡眠习惯，告别熬夜',
  },
  {
    icon: '⏰',
    title: '定时锁屏',
    description: '设置睡眠时间，到点自动锁定屏幕，温柔提醒您该休息了',
  },
  {
    icon: '🔐',
    title: '密码保护',
    description: '每日随机生成解锁密码，发送给您信任的人，让自律更有约束力',
  },
  {
    icon: '📝',
    title: '睡前日记',
    description: '锁屏时写下今日感想，记录美好生活',
  },
]

export default function Onboarding() {
  const navigate = useNavigate()
  const [currentSlide, setCurrentSlide] = useState(0)

  const completeOnboarding = async () => {
    // 同时更新 localStorage 和 Electron store
    localStorage.setItem('onboarding_completed', 'true')
    if (window.electronAPI?.onboarding) {
      await window.electronAPI.onboarding.complete()
    }
  }

  const handleNext = async () => {
    if (currentSlide < slides.length - 1) {
      setCurrentSlide(currentSlide + 1)
    } else {
      await completeOnboarding()
      navigate('/register')
    }
  }

  const handleSkip = async () => {
    await completeOnboarding()
    navigate('/register')
  }

  const slide = slides[currentSlide]
  const isLastSlide = currentSlide === slides.length - 1

  return (
    <div className="min-h-screen bg-gradient-to-b from-gray-900 to-gray-800 flex flex-col items-center justify-center p-8">
      {/* 跳过按钮 */}
      {!isLastSlide && (
        <button
          onClick={handleSkip}
          className="absolute top-6 right-6 text-gray-500 hover:text-gray-300 transition-colors"
        >
          跳过
        </button>
      )}

      {/* 内容区域 */}
      <div className="flex-1 flex flex-col items-center justify-center max-w-md text-center">
        {/* 图标 */}
        <div className="text-8xl mb-8 animate-bounce">
          {slide.icon}
        </div>

        {/* 标题 */}
        <h1 className="text-3xl font-bold text-white mb-4">
          {slide.title}
        </h1>

        {/* 描述 */}
        <p className="text-lg text-gray-400 leading-relaxed">
          {slide.description}
        </p>
      </div>

      {/* 底部区域 */}
      <div className="w-full max-w-md">
        {/* 指示器 */}
        <div className="flex justify-center gap-2 mb-8">
          {slides.map((_, index) => (
            <button
              key={index}
              onClick={() => setCurrentSlide(index)}
              className={`w-2 h-2 rounded-full transition-all ${
                index === currentSlide
                  ? 'bg-blue-500 w-6'
                  : 'bg-gray-600 hover:bg-gray-500'
              }`}
            />
          ))}
        </div>

        {/* 按钮 */}
        <button
          onClick={handleNext}
          className="w-full py-4 bg-blue-600 hover:bg-blue-700 text-white font-medium rounded-xl transition-colors text-lg"
        >
          {isLastSlide ? '开始使用' : '下一步'}
        </button>

        {/* 已有账号 */}
        {isLastSlide && (
          <p className="text-center text-gray-500 mt-4">
            已有账号？{' '}
            <button
              onClick={async () => {
                await completeOnboarding()
                navigate('/login')
              }}
              className="text-blue-400 hover:text-blue-300"
            >
              直接登录
            </button>
          </p>
        )}
      </div>
    </div>
  )
}
