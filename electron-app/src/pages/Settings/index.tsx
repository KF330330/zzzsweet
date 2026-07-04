import { useEffect, useState } from 'react'
import { useSettingsStore } from '../../store/settingsStore'
import { useAuthStore } from '../../store/authStore'
import { useToast } from '../../components/Toast'
import GeneralSettings from './GeneralSettings'
import TimeSettings from './TimeSettings'
import EmailSettings from './EmailSettings'
import QuotesSettings from './QuotesSettings'
import type { UpdateStatePayload } from '../../types'

export default function Settings() {
  const { isLoading, loadSettings } = useSettingsStore()
  const { user, logout } = useAuthStore()
  const toast = useToast()

  const [currentVersion, setCurrentVersion] = useState('')
  const [updatePayload, setUpdatePayload] = useState<UpdateStatePayload>({ state: 'idle', info: null, progress: 0 })

  useEffect(() => {
    loadSettings()

    window.electronAPI?.app?.getVersion().then(setCurrentVersion)

    // 拉一次当前更新状态，并订阅后续推送
    window.electronAPI?.app?.getUpdateState?.().then(setUpdatePayload)
    const off = window.electronAPI?.app?.onUpdateState?.(setUpdatePayload)

    // 主动触发一次检查（首次进入设置页时）
    window.electronAPI?.app?.checkForUpdates?.()

    return () => off?.()
  }, [loadSettings])

  // 订阅"登出已授权"事件：用户在退出确认窗口验证密码通过后触发
  useEffect(() => {
    const off = window.electronAPI?.exit?.onLogoutApproved?.(async () => {
      await logout()
      window.electronAPI?.window?.close()
    })
    return () => off?.()
  }, [logout])

  const handleLogout = async () => {
    // 强制限制退出开启时 → 走密码验证流程，等 auth:logoutApproved 事件回调实际登出
    const result = await window.electronAPI?.exit?.requestLogout?.()
    if (result?.needsVerify) return
    // 未开启 / safeMode → 保持原有直接登出行为
    await logout()
    window.electronAPI?.window?.close()
  }

  if (isLoading) {
    return (
      <div className="flex items-center justify-center h-screen bg-gray-50">
        <div className="text-gray-500">加载中...</div>
      </div>
    )
  }

  return (
    <div className="h-screen bg-gray-50 flex flex-col">
      {/* 标题 */}
      <div className="flex items-center justify-between p-6 pb-0">
        <h1 className="text-2xl font-semibold text-gray-800">ZzzSweet 设置</h1>
        {user && (
          <div className="flex items-center gap-3">
            <span className="text-sm text-gray-500">{user.email}</span>
            <button
              onClick={handleLogout}
              className="text-sm text-red-500 hover:text-red-600"
            >
              退出登录
            </button>
          </div>
        )}
      </div>

      {/* 设置表单 - 可滚动区域 */}
      <div className="flex-1 overflow-y-auto p-6 pt-4">
        <div className="space-y-4">
          {/* 通用设置 */}
          <div className="group-box">
            <div className="group-box-title">
              <CogIcon />
              <span>通用</span>
            </div>
            <GeneralSettings />
          </div>

          {/* 锁定时间 */}
          <div className="group-box">
            <div className="group-box-title">
              <ClockIcon />
              <span>锁定时间</span>
            </div>
            <TimeSettings />
          </div>

          {/* 信任邮箱 */}
          <div className="group-box">
            <div className="group-box-title">
              <EnvelopeIcon />
              <span>信任邮箱</span>
            </div>
            <EmailSettings />
          </div>

          {/* 励志语 */}
          <div className="group-box">
            <div className="group-box-title">
              <ChatIcon />
              <span>励志语</span>
            </div>
            <QuotesSettings />
          </div>

          {/* 关于 */}
          <div className="group-box">
            <div className="group-box-title">
              <InfoIcon />
              <span>关于</span>
            </div>
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <span className="text-sm text-gray-600">当前版本</span>
                <span className="text-sm text-gray-800">{currentVersion || '加载中...'}</span>
              </div>

              {updatePayload.state === 'checking' && (
                <p className="text-xs text-gray-400">检查更新中...</p>
              )}

              {(updatePayload.state === 'available' || updatePayload.state === 'downloading') && updatePayload.info && (
                <div className="p-3 bg-blue-50 border border-blue-200 rounded-lg">
                  <p className="text-sm font-medium text-blue-800">
                    发现新版本 {updatePayload.info.version}
                  </p>
                  {updatePayload.info.releaseNotes && (
                    <p className="text-xs text-blue-600 mt-1">{updatePayload.info.releaseNotes}</p>
                  )}
                  <div className="mt-2">
                    <div className="h-1.5 bg-blue-100 rounded-full overflow-hidden">
                      <div
                        className="h-full bg-blue-500 transition-all"
                        style={{ width: `${updatePayload.state === 'downloading' ? updatePayload.progress : 0}%` }}
                      />
                    </div>
                    <p className="text-xs text-blue-600 mt-1">
                      {updatePayload.state === 'downloading' ? `下载中 ${updatePayload.progress}%` : '准备下载...'}
                    </p>
                  </div>
                </div>
              )}

              {updatePayload.state === 'downloaded' && updatePayload.info && (
                <div className="p-3 bg-blue-50 border border-blue-200 rounded-lg">
                  <div className="flex items-center justify-between">
                    <div>
                      <p className="text-sm font-medium text-blue-800">
                        新版本 {updatePayload.info.version} 已就绪
                      </p>
                      {updatePayload.info.releaseNotes && (
                        <p className="text-xs text-blue-600 mt-1">{updatePayload.info.releaseNotes}</p>
                      )}
                    </div>
                    <button
                      onClick={async () => {
                        const r = await window.electronAPI?.app?.installUpdate?.()
                        if (!r?.success) {
                          const msg = r?.reason === 'locked' ? '锁屏期间不可更新'
                                    : r?.reason === 'not_downloaded' ? '新版本仍在下载中'
                                    : '启动更新失败，请稍后再试'
                          toast.show(msg, 'error')
                        }
                      }}
                      className="px-3 py-1.5 bg-blue-500 text-white text-sm rounded-lg hover:bg-blue-600 transition-colors"
                    >
                      立即更新
                    </button>
                  </div>
                </div>
              )}

              {updatePayload.state === 'error' && (
                <p className="text-xs text-red-500">检查更新失败，稍后会自动重试</p>
              )}

              {updatePayload.state === 'idle' && currentVersion && (
                <p className="text-xs text-gray-400">已是最新版本</p>
              )}
            </div>
          </div>
        </div>
      </div>

    </div>
  )
}

// Icons
function CogIcon() {
  return (
    <svg className="w-4 h-4 text-gray-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z" />
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" />
    </svg>
  )
}

function ClockIcon() {
  return (
    <svg className="w-4 h-4 text-gray-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
    </svg>
  )
}

function EnvelopeIcon() {
  return (
    <svg className="w-4 h-4 text-gray-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 8l7.89 5.26a2 2 0 002.22 0L21 8M5 19h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z" />
    </svg>
  )
}

function ChatIcon() {
  return (
    <svg className="w-4 h-4 text-gray-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8 12h.01M12 12h.01M16 12h.01M21 12c0 4.418-4.03 8-9 8a9.863 9.863 0 01-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z" />
    </svg>
  )
}

function InfoIcon() {
  return (
    <svg className="w-4 h-4 text-gray-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 16h-1v-4h-1m1-4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
    </svg>
  )
}
