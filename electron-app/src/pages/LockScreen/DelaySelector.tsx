interface DelaySelectorProps {
  onSelect: (minutes: number) => void
  remainingMinutes: number
}

const allDelayOptions = [
  { label: '5 分钟', minutes: 5 },
  { label: '15 分钟', minutes: 15 },
  { label: '30 分钟', minutes: 30 },
  { label: '1 小时', minutes: 60 },
  { label: '2 小时', minutes: 120 },
]

export default function DelaySelector({ onSelect, remainingMinutes }: DelaySelectorProps) {
  // 只显示 ≤ 剩余锁定时间的选项
  const delayOptions = allDelayOptions.filter(opt => opt.minutes <= remainingMinutes)

  return (
    <div className="flex flex-col items-center justify-center h-full text-white">
      <div className="text-center mb-8">
        <h1 className="text-3xl font-light mb-2">解锁成功</h1>
        <p className="text-gray-400 text-lg">选择多久后再次锁定</p>
      </div>

      <div className="flex flex-col gap-3 mb-6 w-64">
        {delayOptions.map((option) => (
          <button
            key={option.minutes}
            onClick={() => onSelect(option.minutes)}
            className="px-8 py-4 bg-white/10 hover:bg-white/20 rounded-xl text-lg font-medium transition-colors"
          >
            {option.label}
          </button>
        ))}
      </div>

      <button
        onClick={() => onSelect(0)}
        className="px-12 py-4 bg-white/5 hover:bg-white/10 border border-white/20 rounded-xl text-lg transition-colors"
      >
        本次不再锁定
      </button>
    </div>
  )
}
