import emailIcon from '../../assets/email-icon.png'

export default function EmailFailedNotice() {
  const handleClose = () => {
    if (window.electronAPI?.reminder?.close) {
      window.electronAPI.reminder.close()
    }
  }

  return (
    <div className="w-screen h-screen bg-gradient-to-br from-indigo-900 to-purple-900 rounded-2xl px-5 pt-16 pb-4 flex flex-col items-center select-none relative overflow-hidden">
      {/* 背景装饰圆 */}
      <div className="absolute w-44 h-44 bg-purple-400/8 rounded-full -top-14 -left-8" />
      <div className="absolute w-28 h-28 bg-purple-500/6 rounded-full -bottom-6 -right-4" />

      {/* 图标后方光晕 */}
      <div
        className="absolute top-[25%] left-1/2 -translate-x-1/2 -translate-y-1/2 w-40 h-40"
        style={{ background: 'radial-gradient(circle, rgba(139,92,246,0.2) 0%, transparent 70%)' }}
      />

      {/* 闪烁点 */}
      <div className="absolute top-[20%] left-[38%] w-1 h-1 rounded-full bg-white/70 animate-[twinkle_2s_ease-in-out_infinite]" />
      <div className="absolute top-[16%] right-[35%] w-1.5 h-1.5 rounded-full bg-white/50 animate-[twinkle_2.5s_ease-in-out_0.8s_infinite]" />
      <div className="absolute top-[30%] left-[28%] w-1 h-1 rounded-full bg-white/40 animate-[twinkle_3s_ease-in-out_1.2s_infinite]" />
      <div className="absolute top-[26%] right-[28%] w-0.5 h-0.5 rounded-full bg-white/60 animate-[twinkle_2s_ease-in-out_0.4s_infinite]" />

      {/* 邮件图标 */}
      <img src={emailIcon} alt="" className="relative z-10 w-16 h-16 mb-4" />

      {/* 标题 */}
      <h1 className="relative z-10 text-white text-2xl font-semibold mb-2">
        本次锁屏已取消
      </h1>

      {/* 描述 */}
      <p className="relative z-10 text-purple-200/60 text-base text-center leading-relaxed">
        密码邮件发送失败（<span className="text-amber-300 font-semibold">已重试 3 次</span>）
        <br />
        请检查网络连接后等待下次锁屏
      </p>

      {/* 按钮 - 推到底部区域 */}
      <button
        onClick={handleClose}
        className="relative z-10 mt-auto mb-6 px-10 py-2.5 bg-white/12 hover:bg-white/20 text-white rounded-full transition-colors backdrop-blur-sm border border-white/15 font-medium text-lg"
      >
        知道了
      </button>

      {/* 右下角四角星 */}
      <div className="absolute bottom-5 right-6 text-white/20 text-xl animate-[twinkle_3s_ease-in-out_0.5s_infinite]">
        ✦
      </div>

      <style>{`
        @keyframes twinkle {
          0%, 100% { opacity: 0.2; }
          50% { opacity: 1; }
        }
      `}</style>
    </div>
  )
}
