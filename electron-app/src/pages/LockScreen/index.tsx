import { useEffect, useCallback, useState, useMemo, useRef } from 'react'
import { useLockStore } from '../../store/lockStore'
import { apiClient } from '../../services/api'
import { useToast } from '../../components/Toast'
import TimeDisplay from './TimeDisplay'
import PasswordInput from './PasswordInput'
import NumericKeypad from './NumericKeypad'
import DiaryEditor from './DiaryEditor'
import DelaySelector from './DelaySelector'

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

export default function LockScreen() {
  console.log('[LockScreen] 组件渲染')

  const [showDiary, setShowDiary] = useState(false)
  const [isUnlocked, setIsUnlocked] = useState(false)
  const [showDelaySelector, setShowDelaySelector] = useState(false)
  const [lockInfo, setLockInfo] = useState<{ remainingMinutes: number } | null>(null)
  const [testLockRemaining, setTestLockRemaining] = useState(0)
  const [isTestMode, setIsTestMode] = useState(false)
  const [resendCooldownEnd, setResendCooldownEnd] = useState<number | null>(null)
  const [resendLoading, setResendLoading] = useState(false)
  const [resendNow, setResendNow] = useState(Date.now())
  const [resendLimitReached, setResendLimitReached] = useState(false)
  const [resendUsed, setResendUsed] = useState<number | null>(null)
  const [resendLimit, setResendLimit] = useState<number | null>(null)
  const showToast = useToast((s) => s.show)
  const {
    passwordInput,
    isShaking,
    error,
    remainingDelay,
    quote,
    appendDigit,
    deleteLastDigit,
    clearPassword,
    triggerShake,
    setError,
    setRemainingDelay,
    setQuote
  } = useLockStore()

  // 根据剩余锁定时间决定是否显示延迟选择
  const showDelayOrDismiss = async () => {
    if (window.electronAPI?.lock?.getLockInfo) {
      const info = await window.electronAPI.lock.getLockInfo()
      console.log('[LockScreen] lockInfo:', info)
      if (info.remainingMinutes <= 5) {
        // 剩余 ≤ 5 分钟，直接取消本次锁定（-1 标记为自动跳过，设置页不显示延迟提示）
        console.log('[LockScreen] 剩余时间 ≤ 5 分钟，直接解锁')
        if (window.electronAPI?.lock?.setDelay) {
          await window.electronAPI.lock.setDelay(-1)
        }
        return
      }
      setLockInfo(info)
    }
    setShowDelaySelector(true)
  }

  // 密码验证（通过后端 API）
  const verifyPassword = useCallback(async () => {
    if (passwordInput.length !== 6) return

    console.log('[LockScreen] 开始验证密码...')
    try {
      // 通过后端 API 验证
      console.log('[LockScreen] 调用后端 API /password/verify')
      const response = await apiClient.post<{
        success: boolean
        message: string
        failed_attempts: number
        is_locked: boolean
        remaining_seconds: number
      }>('/password/verify', { password: passwordInput })

      console.log('[LockScreen] API 响应:', JSON.stringify(response))

      if (response.success && response.data) {
        const result = response.data

        if (result.success) {
          console.log('[LockScreen] 密码正确，准备解锁')
          // 解锁成功，检查是否为测试模式
          clearPassword()
          setIsUnlocked(true)
          void apiClient.trackEvent('lock.unlock_success', { method: 'api' })

          // 检查是否为测试锁屏，测试锁屏直接解锁
          if (window.electronAPI?.lock?.isTestMode) {
            const isTestMode = await window.electronAPI.lock.isTestMode()
            console.log('[LockScreen] 测试模式:', isTestMode)
            if (isTestMode) {
              // 测试模式，直接解锁
              console.log('[LockScreen] 测试模式解锁，调用 setDelay(0)')
              if (window.electronAPI?.lock?.setDelay) {
                await window.electronAPI.lock.setDelay(0)
              }
              return
            }
          }
          // 非测试模式，获取锁屏信息决定是否显示延迟选择
          await showDelayOrDismiss()
        } else {
          console.log('[LockScreen] 密码错误, failed_attempts:', result.failed_attempts, 'is_locked:', result.is_locked)
          triggerShake()
          clearPassword()

          if (result.is_locked) {
            setRemainingDelay(result.remaining_seconds)
            setError(null)
          } else {
            setError(result.message || '密码错误，请联系你的监督人获取')
          }
        }
      } else {
        // API 调用失败，尝试本地验证（离线模式）
        console.log('[LockScreen] API 调用失败，尝试本地验证, error:', response.error)
        if (window.electronAPI?.password?.verify) {
          const result = await window.electronAPI.password.verify(passwordInput)

          if (result.success) {
            clearPassword()
            setIsUnlocked(true)
            void apiClient.trackEvent('lock.unlock_success', { method: 'local_fallback' })

            // 检查是否为测试锁屏
            if (window.electronAPI?.lock?.isTestMode) {
              const isTestMode = await window.electronAPI.lock.isTestMode()
              if (isTestMode) {
                // 测试模式，直接解锁
                if (window.electronAPI?.lock?.setDelay) {
                  await window.electronAPI.lock.setDelay(0)
                }
                return
              }
            }
            // 非测试模式，获取锁屏信息决定是否显示延迟选择
            await showDelayOrDismiss()
          } else {
            triggerShake()
            clearPassword()

            if (result.isLocked) {
              setRemainingDelay(result.remainingSeconds)
              setError(null)
            } else {
              setError(result.message || '密码错误，请联系你的监督人获取')
            }
          }
        } else {
          setError(response.error || '验证失败，请检查网络连接')
        }
      }
    } catch (err) {
      console.error('Verify error:', err)
      setError('验证失败，请重试')
    }
  }, [passwordInput, clearPassword, triggerShake, setError, setRemainingDelay])

  // 处理延迟选择
  const handleDelaySelect = async (minutes: number) => {
    if (window.electronAPI?.lock?.setDelay) {
      await window.electronAPI.lock.setDelay(minutes)
    }
  }

  // 自动验证（输入满6位）
  useEffect(() => {
    console.log(`[LockScreen] passwordInput 变化: "${passwordInput}" (长度=${passwordInput.length})`)
    if (passwordInput.length === 6) {
      console.log('[LockScreen] 满6位，自动触发验证')
      verifyPassword()
    }
  }, [passwordInput, verifyPassword])

  // 用 ref 存储最新的回调，避免 effect 频繁重新注册导致重复监听
  const callbacksRef = useRef({ appendDigit, deleteLastDigit, verifyPassword, remainingDelay })
  useEffect(() => {
    callbacksRef.current = { appendDigit, deleteLastDigit, verifyPassword, remainingDelay }
  })

  // 监听键盘（只注册一次，通过 ref 访问最新回调）
  useEffect(() => {
    console.log('[LockScreen] 键盘监听 useEffect 注册')
    let lastKeyTime = 0
    const DEDUP_MS = 80  // 80ms 内忽略重复事件

    const handleKeyDown = (e: KeyboardEvent) => {
      const { appendDigit, deleteLastDigit, verifyPassword, remainingDelay } = callbacksRef.current
      if (remainingDelay > 0) return

      const now = Date.now()
      const delta = now - lastKeyTime
      if (delta < DEDUP_MS) {
        console.log(`[LockScreen] 键盘去重: key=${e.key}, delta=${delta}ms < ${DEDUP_MS}ms, 忽略`)
        return
      }
      lastKeyTime = now

      e.preventDefault()

      if (/^[0-9]$/.test(e.key)) {
        console.log(`[LockScreen] 键盘输入数字: ${e.key}, 当前密码长度: ${callbacksRef.current.remainingDelay}`)
        appendDigit(e.key)
      } else if (e.key === 'Backspace' || e.key === 'Delete') {
        console.log('[LockScreen] 键盘删除')
        deleteLastDigit()
      } else if (e.key === 'Enter') {
        console.log('[LockScreen] 键盘确认')
        verifyPassword()
      }
    }

    window.addEventListener('keydown', handleKeyDown)
    return () => {
      console.log('[LockScreen] 键盘监听 useEffect 清理')
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [])

  // 监听延迟更新（来自 Electron 主进程）
  useEffect(() => {
    if (window.electronAPI?.onDelayUpdate) {
      window.electronAPI.onDelayUpdate((seconds) => {
        setRemainingDelay(seconds)
      })
    }
  }, [setRemainingDelay])

  // 延迟倒计时
  useEffect(() => {
    if (remainingDelay > 0) {
      const timer = setInterval(() => {
        setRemainingDelay(remainingDelay - 1)
      }, 1000)
      return () => clearInterval(timer)
    }
  }, [remainingDelay, setRemainingDelay])

  // 加载励志语
  useEffect(() => {
    const quotes = [
      '早睡早起身体好',
      '放下手机，好好休息',
      '今天的疲惫，明天的精神',
      '好好睡觉，明天更好'
    ]
    setQuote(quotes[Math.floor(Math.random() * quotes.length)])
  }, [setQuote])

  // 测试锁屏倒计时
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

  const handleDigitPress = (digit: string) => {
    if (remainingDelay > 0) return
    console.log(`[LockScreen] 数字键盘点击: ${digit}, 当前密码长度: ${passwordInput.length}`)
    appendDigit(digit)
  }

  const handleDelete = () => {
    if (remainingDelay > 0) return
    console.log('[LockScreen] 数字键盘删除点击')
    deleteLastDigit()
  }

  const handleConfirm = () => {
    if (remainingDelay > 0) return
    console.log('[LockScreen] 数字键盘确认点击')
    verifyPassword()
  }

  const isDisabled = remainingDelay > 0

  // 重发邮件冷却倒计时（仅在冷却期内 tick）
  useEffect(() => {
    if (!resendCooldownEnd) return
    const tick = () => {
      const now = Date.now()
      setResendNow(now)
      if (now >= resendCooldownEnd) {
        setResendCooldownEnd(null)
      }
    }
    tick()
    const timer = setInterval(tick, 1000)
    return () => clearInterval(timer)
  }, [resendCooldownEnd])

  const resendRemainingSeconds = resendCooldownEnd
    ? Math.max(0, Math.ceil((resendCooldownEnd - resendNow) / 1000))
    : 0

  const handleResend = async () => {
    if (resendLoading || resendRemainingSeconds > 0 || resendLimitReached) return
    if (!window.electronAPI?.password?.resend) {
      showToast('当前环境不支持重发', 'error')
      return
    }
    setResendLoading(true)
    try {
      const result = await window.electronAPI.password.resend()
      if (typeof result.resendUsed === 'number') setResendUsed(result.resendUsed)
      if (typeof result.resendLimit === 'number') setResendLimit(result.resendLimit)

      if (result.success) {
        setResendCooldownEnd(Date.now() + 60 * 1000)
        const used = result.resendUsed
        const limit = result.resendLimit
        const tail = used && limit ? ` (${used}/${limit})` : ''
        showToast(`已重新发送，请联系信任人查看邮箱${tail}`, 'success')
      } else if (result.limitReached) {
        setResendLimitReached(true)
        showToast(result.error || '已达本次锁屏重发上限', 'error')
      } else if (result.cooldownRemainingSeconds && result.cooldownRemainingSeconds > 0) {
        setResendCooldownEnd(Date.now() + result.cooldownRemainingSeconds * 1000)
        showToast('还在冷却中，请稍候再试', 'info')
      } else {
        showToast(result.error || '重发失败，请检查网络', 'error')
      }
    } catch (e) {
      console.error('[LockScreen] 重发邮件异常:', e)
      showToast('重发失败，请检查网络', 'error')
    } finally {
      setResendLoading(false)
    }
  }

  const formatCooldown = (s: number) => {
    const m = Math.floor(s / 60)
    const sec = s % 60
    return `${m}:${sec.toString().padStart(2, '0')}`
  }

  // 解锁成功后显示延迟选择界面（仅限定时锁屏，测试锁屏直接解锁）
  if (showDelaySelector) {
    return (
      <div className="fixed inset-0 bg-gradient-to-b from-slate-900 via-indigo-950 to-indigo-900 select-none">
        <StarryBackground />
        <DelaySelector
          onSelect={handleDelaySelect}
          remainingMinutes={lockInfo?.remainingMinutes ?? 999}
        />
      </div>
    )
  }

  // 测试模式解锁中的过渡界面
  if (isUnlocked && !showDelaySelector) {
    return (
      <div className="fixed inset-0 bg-gradient-to-b from-slate-900 via-indigo-950 to-indigo-900 flex items-center justify-center select-none">
        <StarryBackground />
        <p className="text-white text-xl relative z-10">解锁中...</p>
      </div>
    )
  }

  return (
    <div className="fixed inset-0 bg-gradient-to-b from-slate-900 via-indigo-950 to-indigo-900 flex flex-col items-center justify-center select-none">
      {/* 星星背景 */}
      <StarryBackground />

      {/* 内容区域 */}
      <div className="relative z-10 flex flex-col items-center">
        {/* 时间显示 */}
        <TimeDisplay />

        {/* 励志语 */}
        <p className="text-indigo-200/80 text-xl mt-8 text-center px-8 italic">{quote}</p>

        {/* 测试锁屏倒计时 */}
        {isTestMode && testLockRemaining > 0 && (
          <p className="text-indigo-200/70 text-base mt-6 text-center">
            剩余 {Math.floor(testLockRemaining / 60).toString().padStart(2, '0')}:{(testLockRemaining % 60).toString().padStart(2, '0')}
          </p>
        )}

        {/* 密码输入区域 */}
        <div className={isTestMode && testLockRemaining > 0 ? 'mt-8' : 'mt-16'}>
          <PasswordInput value={passwordInput} isShaking={isShaking} />

          {/* 错误提示 */}
          {error && (
            <p className="text-red-400 text-sm mt-4 text-center">{error}</p>
          )}

          {/* 延迟提示 */}
          {remainingDelay > 0 && (
            <p className="text-orange-400 text-sm mt-4 text-center">
              请等待 {remainingDelay} 秒后重试
            </p>
          )}
        </div>

        {/* 数字键盘 */}
        <NumericKeypad
          onDigit={handleDigitPress}
          onDelete={handleDelete}
          onConfirm={handleConfirm}
          disabled={isDisabled}
          canConfirm={passwordInput.length === 6}
        />
      </div>

      {/* 底部辅助按钮组：重发邮件 + 写日记 */}
      <div className="absolute bottom-8 z-10 flex items-center gap-4 text-sm">
        <button
          onClick={handleResend}
          disabled={resendLoading || resendRemainingSeconds > 0 || resendLimitReached}
          title={
            resendLimitReached
              ? '本次锁屏重发已达上限，请联系信任人查看邮箱'
              : resendRemainingSeconds > 0
                ? `冷却中，${formatCooldown(resendRemainingSeconds)} 后可重发`
                : '没收到邮件？重新发送'
          }
          className="flex items-center gap-1.5 text-indigo-300/50 hover:text-indigo-200/70 transition-colors disabled:opacity-40 disabled:cursor-not-allowed disabled:hover:text-indigo-300/50 px-2 py-1 rounded-md hover:bg-white/5"
        >
          <svg
            xmlns="http://www.w3.org/2000/svg"
            width="14"
            height="14"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
          >
            <rect x="3" y="5" width="18" height="14" rx="2" />
            <polyline points="3,7 12,13 21,7" />
          </svg>
          <span>
            {resendLoading
              ? '发送中…'
              : resendLimitReached
                ? `已达上限${resendUsed && resendLimit ? ` (${resendUsed}/${resendLimit})` : ''}`
                : resendRemainingSeconds > 0
                  ? `重发邮件 (${formatCooldown(resendRemainingSeconds)})`
                  : '没收到邮件？重发'}
          </span>
        </button>
        <span className="text-indigo-300/20">·</span>
        <button
          onClick={() => setShowDiary(true)}
          className="text-indigo-300/50 hover:text-indigo-200/70 transition-colors px-2 py-1 rounded-md hover:bg-white/5"
        >
          睡不着？写点日记吧
        </button>
      </div>

      {/* 日记编辑器 */}
      <DiaryEditor
        isOpen={showDiary}
        onClose={() => setShowDiary(false)}
      />
    </div>
  )
}
