import { useEffect, useState, useMemo } from 'react'

// 星星背景组件
function StarryBackground() {
  const stars = useMemo(() => {
    return Array.from({ length: 150 }, (_, i) => ({
      id: i,
      left: Math.random() * 100,
      top: Math.random() * 100,
      delay: Math.random() * 2,
      size: Math.random() > 0.8 ? 3 : 2,
    }))
  }, [])

  return (
    <div className="fixed inset-0 pointer-events-none overflow-hidden">
      {stars.map((star) => (
        <div
          key={star.id}
          className="absolute rounded-full bg-white animate-twinkle"
          style={{
            left: `${star.left}%`,
            top: `${star.top}%`,
            width: `${star.size}px`,
            height: `${star.size}px`,
            animationDelay: `${star.delay}s`,
          }}
        />
      ))}
    </div>
  )
}

// 时间显示组件
function TimeDisplay() {
  const [time, setTime] = useState(new Date())

  useEffect(() => {
    const timer = setInterval(() => setTime(new Date()), 1000)
    return () => clearInterval(timer)
  }, [])

  const hours = time.getHours().toString().padStart(2, '0')
  const minutes = time.getMinutes().toString().padStart(2, '0')

  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  const dateStr = `${time.getFullYear()}年${time.getMonth() + 1}月${time.getDate()}日 ${weekdays[time.getDay()]}`

  return (
    <div className="text-center">
      <div className="text-[120px] font-thin tracking-widest text-white">
        {hours}:{minutes}
      </div>
      <div className="text-2xl text-indigo-200/80 mt-4">
        {dateStr}
      </div>
    </div>
  )
}

export default function LockScreenSecondary() {
  const [quote] = useState(() => {
    const quotes = [
      '早睡早起身体好',
      '放下手机，好好休息',
      '今天的疲惫，明天的精神',
      '好好睡觉，明天更好'
    ]
    return quotes[Math.floor(Math.random() * quotes.length)]
  })

  const [testLockRemaining, setTestLockRemaining] = useState(0)
  const [isTestMode, setIsTestMode] = useState(false)

  useEffect(() => {
    if (!window.electronAPI?.lock?.isTestMode || !window.electronAPI?.lock?.getTestLockRemaining) return

    let timer: ReturnType<typeof setInterval> | null = null

    const init = async () => {
      const testMode = await window.electronAPI.lock.isTestMode()
      setIsTestMode(testMode)
      if (testMode) {
        const remaining = await window.electronAPI.lock.getTestLockRemaining()
        setTestLockRemaining(remaining)
        if (remaining > 0) {
          timer = setInterval(async () => {
            const r = await window.electronAPI.lock.getTestLockRemaining()
            setTestLockRemaining(r)
          }, 1000)
        }
      }
    }
    init()

    return () => {
      if (timer) clearInterval(timer)
    }
  }, [])

  return (
    <div className="fixed inset-0 bg-gradient-to-b from-slate-900 via-indigo-950 to-indigo-900 flex flex-col items-center justify-center select-none">
      {/* 星星背景 */}
      <StarryBackground />

      {/* 内容区域 */}
      <div className="relative z-10 flex flex-col items-center">
        {/* 时间显示 */}
        <TimeDisplay />

        {/* 励志语 */}
        <p className="text-indigo-200/60 text-2xl mt-12 text-center px-8 italic">
          {quote}
        </p>

        {/* 测试锁屏倒计时 */}
        {isTestMode && testLockRemaining > 0 && (
          <p className="text-indigo-200/70 text-xl mt-8 text-center">
            剩余 {Math.floor(testLockRemaining / 60).toString().padStart(2, '0')}:{(testLockRemaining % 60).toString().padStart(2, '0')}
          </p>
        )}

        {/* 提示 */}
        <p className="text-indigo-300/40 text-base mt-20">
          请在主屏幕输入密码解锁
        </p>
      </div>
    </div>
  )
}
