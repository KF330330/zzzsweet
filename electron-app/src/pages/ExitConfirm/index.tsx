import { useEffect, useMemo, useRef, useState } from 'react'
import { apiClient } from '../../services/api'

/**
 * 退出确认页（强制限制退出策略下，关闭软件 / 退出账号 / 登录态失效时必须输入信任邮箱授权码）
 *
 * 通过 hash 中的 ?purpose= 区分三种场景：
 * - quit（默认）：验证通过 → exit:approveAndQuit → 主进程卸载 watchdog + exit(0)
 * - logout：验证通过 → exit:approveAndLogout → 主进程关窗 + 通知设置页执行 logout()
 * - session_recover：refresh token 失效触发；验证通过 → 主进程调 /auth/logout-verify 写回新 token + 关窗
 */
type Purpose = 'quit' | 'logout' | 'session_recover'

function parsePurpose(): Purpose {
  // HashRouter 下 query 拼在 hash 末尾：#/exit-confirm?purpose=session_recover
  const hash = window.location.hash || ''
  const qIndex = hash.indexOf('?')
  if (qIndex < 0) return 'quit'
  const params = new URLSearchParams(hash.slice(qIndex + 1))
  const p = params.get('purpose')
  if (p === 'logout') return 'logout'
  if (p === 'session_recover') return 'session_recover'
  return 'quit'
}

export default function ExitConfirm() {
  const purpose = useMemo(parsePurpose, [])
  const isLogout = purpose === 'logout'
  const isSessionRecover = purpose === 'session_recover'

  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [verifying, setVerifying] = useState(false)
  const [emailStatus, setEmailStatus] = useState<'sending' | 'sent' | 'failed'>('sending')
  const [emailError, setEmailError] = useState('')
  const [trustedEmail, setTrustedEmail] = useState('')
  const [cooldown, setCooldown] = useState(0)
  const [delayRemaining, setDelayRemaining] = useState(0)

  // session_recover 流程需要把"用户自己邮箱"传给后端 /auth/logout-challenge 路由
  // 从 localStorage 的 last_user_email 缓存读（authStore.checkAuth 成功时写入）
  const userEmail = useMemo(() => {
    try {
      return localStorage.getItem('last_user_email') || ''
    } catch {
      return ''
    }
  }, [])

  // 加载信任邮箱（仅展示用）
  useEffect(() => {
    window.electronAPI?.settings?.get().then((s) => {
      if (s?.trustedEmail) setTrustedEmail(s.trustedEmail)
    })
  }, [])

  // 挂载即自动发邮件（用 ref 哨兵防止 React.StrictMode 在 dev 下双触发副作用）
  const autoSentRef = useRef(false)
  useEffect(() => {
    if (autoSentRef.current) return
    autoSentRef.current = true
    const send = async () => {
      setEmailStatus('sending')
      setEmailError('')
      try {
        const r = isSessionRecover
          ? await window.electronAPI.auth.requestSessionRecover(userEmail)
          : await window.electronAPI.exit.resendPassword()
        if (r.success) {
          setEmailStatus('sent')
          setCooldown(60)
        } else {
          setEmailStatus('failed')
          setEmailError(r.error || '邮件发送失败')
        }
      } catch (err) {
        setEmailStatus('failed')
        setEmailError(err instanceof Error ? err.message : '邮件发送失败')
      }
    }
    send()
  }, [isSessionRecover, userEmail])

  // 冷却倒计时
  useEffect(() => {
    if (cooldown <= 0) return
    const t = setTimeout(() => setCooldown(cooldown - 1), 1000)
    return () => clearTimeout(t)
  }, [cooldown])

  // 主进程下发的延迟倒计时（5 次错码后的 30s 锁定）
  // session_recover 不走 /password/verify，没有这个延迟机制
  useEffect(() => {
    if (isSessionRecover) return
    if (window.electronAPI?.onDelayUpdate) {
      window.electronAPI.onDelayUpdate((seconds) => {
        setDelayRemaining(seconds)
        if (seconds === 0) setError('')
      })
    }
  }, [isSessionRecover])

  const handleVerifySessionRecover = async () => {
    setVerifying(true)
    setError('')
    try {
      const r = await window.electronAPI.auth.verifySessionRecover(userEmail, code)
      if (r.success) {
        // 主进程已写入新 token + broadcast + 关闭本窗口，无需额外动作
        return
      }
      setError(r.error || '授权码无效或已过期')
      setCode('')
    } catch (err) {
      setError(err instanceof Error ? err.message : '验证失败')
    } finally {
      setVerifying(false)
    }
  }

  const handleVerifyExit = async () => {
    setVerifying(true)
    setError('')
    try {
      // 主路径：后端 API（邮件里的码由后端生成，校验也走后端）
      const response = await apiClient.post<{
        success: boolean
        message: string
        failed_attempts: number
        is_locked: boolean
        remaining_seconds: number
      }>('/password/verify', { password: code })

      if (response.success && response.data) {
        const result = response.data
        if (result.success) {
          // 验证通过，主进程负责后续动作（退出软件 / 派发登出事件）
          if (isLogout) {
            await window.electronAPI.exit.approveAndLogout()
          } else {
            await window.electronAPI.exit.approveAndQuit()
          }
          return
        }
        if (result.is_locked) {
          setError(`错误次数过多，请等待 ${result.remaining_seconds} 秒后重试`)
        } else {
          setError(result.message || `密码错误（已错 ${result.failed_attempts ?? 0} 次）`)
        }
        setCode('')
        return
      }

      // 回退：API 不可达时尝试本地 IPC（离线场景；本地无码会一直返回错）
      const local = (await window.electronAPI.password.verify(code)) as unknown as {
        isCorrect: boolean
        isInDelayPeriod: boolean
        remainingSeconds: number
        failedAttempts: number
      }
      if (local.isCorrect) {
        if (isLogout) {
          await window.electronAPI.exit.approveAndLogout()
        } else {
          await window.electronAPI.exit.approveAndQuit()
        }
        return
      }
      if (local.isInDelayPeriod) {
        setError(`错误次数过多，请等待 ${local.remainingSeconds} 秒后重试`)
      } else {
        setError(response.error || '后端不可达且本地无密码，请检查网络')
      }
      setCode('')
    } catch (err) {
      setError(err instanceof Error ? err.message : '验证失败')
    } finally {
      setVerifying(false)
    }
  }

  const handleVerify = async () => {
    if (code.length !== 6) return
    if (isSessionRecover) {
      await handleVerifySessionRecover()
    } else {
      await handleVerifyExit()
    }
  }

  const handleResend = async () => {
    setEmailStatus('sending')
    setEmailError('')
    try {
      const r = isSessionRecover
        ? await window.electronAPI.auth.requestSessionRecover(userEmail)
        : await window.electronAPI.exit.resendPassword()
      if (r.success) {
        setEmailStatus('sent')
        setCooldown(60)
      } else {
        setEmailStatus('failed')
        setEmailError(r.error || '邮件发送失败')
      }
    } catch (err) {
      setEmailStatus('failed')
      setEmailError(err instanceof Error ? err.message : '邮件发送失败')
    }
  }

  const handleCancel = () => {
    window.electronAPI.exit.cancel()
  }

  const isDisabled = verifying || delayRemaining > 0

  const title = isSessionRecover
    ? '登录态需要重新授权'
    : isLogout
    ? '退出账号需要授权'
    : '退出需要授权'
  const subtitle = isSessionRecover
    ? '客户端登录态已失效，请输入信任邮箱收到的授权码恢复登录'
    : isLogout
    ? '强制限制退出已开启，请输入信任邮箱收到的密码以退出当前账号'
    : '强制限制退出已开启，请输入信任邮箱收到的密码以退出软件'
  const submitLabel = isSessionRecover ? '恢复登录' : isLogout ? '退出账号' : '退出软件'

  return (
    <div className="w-screen h-screen bg-gradient-to-br from-indigo-900 to-purple-900 rounded-2xl px-8 py-7 flex flex-col select-none relative overflow-hidden">
      {/* 背景装饰 */}
      <div className="absolute w-44 h-44 bg-purple-400/8 rounded-full -top-14 -left-8" />
      <div className="absolute w-28 h-28 bg-purple-500/6 rounded-full -bottom-6 -right-4" />

      {/* 标题 */}
      <h1 className="relative z-10 text-white text-2xl font-semibold mb-2 tracking-tight">
        {title}
      </h1>
      <p className="relative z-10 text-purple-200/70 text-sm mb-4 leading-relaxed">
        {subtitle}
      </p>

      {/* 邮件状态 */}
      <div className="relative z-10 mb-3 text-[13px]">
        {emailStatus === 'sending' && (
          <span className="text-purple-200/80">正在向信任邮箱发送授权码…</span>
        )}
        {emailStatus === 'sent' && (
          <span className="text-emerald-300">
            ✉️ 已发送到 {trustedEmail || '信任邮箱'}
          </span>
        )}
        {emailStatus === 'failed' && (
          <span className="text-red-300">
            邮件发送失败：{emailError}
          </span>
        )}
      </div>

      {/* 密码输入 */}
      <div className="relative z-10 mb-3">
        <input
          type="text"
          inputMode="numeric"
          autoFocus
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && code.length === 6 && !isDisabled) {
              handleVerify()
            }
          }}
          placeholder="请输入 6 位授权码"
          disabled={isDisabled}
          className="w-full px-3 py-3.5 bg-white/10 border border-white/20 rounded-lg text-white text-center text-2xl tracking-[0.5em] placeholder-white/55 focus:outline-none focus:border-purple-400 disabled:opacity-50"
        />
      </div>

      {/* 错误提示 / 延迟倒计时 */}
      <div className="relative z-10 min-h-[18px] mb-3 text-[13px]">
        {delayRemaining > 0 ? (
          <span className="text-amber-300">错误次数过多，{delayRemaining} 秒后可重试</span>
        ) : error ? (
          <span className="text-red-300">{error}</span>
        ) : null}
      </div>

      {/* 重发按钮 */}
      <button
        onClick={handleResend}
        disabled={emailStatus === 'sending' || cooldown > 0}
        className="relative z-10 text-[13px] text-purple-200/80 hover:text-white text-left mb-4 disabled:opacity-50 underline-offset-2 hover:underline"
      >
        {emailStatus === 'sending'
          ? ''
          : cooldown > 0
          ? `没收到？重新发送（${cooldown}s）`
          : emailStatus === 'failed'
          ? '重试发送'
          : '没收到？重新发送'}
      </button>

      {/* 操作按钮 */}
      <div className="relative z-10 flex gap-3 mt-2">
        <button
          onClick={handleCancel}
          className="flex-1 py-2.5 bg-white/10 hover:bg-white/15 text-white rounded-lg text-sm transition-colors border border-white/15"
        >
          取消
        </button>
        <button
          onClick={handleVerify}
          disabled={code.length !== 6 || isDisabled}
          className="flex-1 py-2.5 bg-purple-500 hover:bg-purple-400 text-white rounded-lg text-sm transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
        >
          {verifying ? '验证中...' : submitLabel}
        </button>
      </div>
    </div>
  )
}
