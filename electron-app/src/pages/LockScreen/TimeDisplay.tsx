import { useState, useEffect } from 'react'

export default function TimeDisplay() {
  const [time, setTime] = useState(formatTime(new Date()))

  useEffect(() => {
    const timer = setInterval(() => {
      setTime(formatTime(new Date()))
    }, 1000)

    return () => clearInterval(timer)
  }, [])

  return <div className="time-display text-white">{time}</div>
}

function formatTime(date: Date): string {
  return date.toLocaleTimeString('zh-CN', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false
  })
}
