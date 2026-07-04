import { useSearchParams } from 'react-router-dom'

export default function ReminderPage() {
  const [searchParams] = useSearchParams()
  const minutesLeft = parseInt(searchParams.get('minutes') || '15', 10)

  const handleClose = () => {
    if (window.electronAPI?.reminder?.close) {
      window.electronAPI.reminder.close()
    }
  }

  return (
    <div className="w-full h-full bg-gradient-to-br from-indigo-900 to-purple-900 rounded-2xl p-6 flex flex-col items-center justify-center select-none">
      {/* 月亮图标 */}
      <div className="text-6xl mb-4 animate-bounce">
        <span role="img" aria-label="moon">🌙</span>
      </div>

      {/* 主标题 */}
      <h1 className="text-white text-2xl font-bold mb-2">
        睡眠时间快到了
      </h1>

      {/* 倒计时 */}
      <p className="text-indigo-200 text-lg mb-6">
        还有{' '}
        <span className="text-yellow-300 font-bold text-3xl mx-1">
          {minutesLeft}
        </span>
        {' '}分钟锁屏
      </p>

      {/* 提示 */}
      <p className="text-indigo-300 text-sm text-center mb-6 px-4">
        请保存好工作内容，准备休息吧
      </p>

      {/* 关闭按钮 */}
      <button
        onClick={handleClose}
        className="px-8 py-2.5 bg-white/20 hover:bg-white/30 text-white rounded-full transition-colors backdrop-blur-sm border border-white/20 font-medium"
      >
        知道了
      </button>
    </div>
  )
}
