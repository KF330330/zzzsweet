import { useEffect, useState } from 'react'
import { Search, ChevronLeft, ChevronRight, X } from 'lucide-react'
import { Header } from '../components/Layout/Header'
import { usersApi } from '../services/api'
import type { UserListItem, UserDetail } from '../types'

export function Users() {
  const [loading, setLoading] = useState(true)
  const [users, setUsers] = useState<UserListItem[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [search, setSearch] = useState('')
  const [selectedUser, setSelectedUser] = useState<UserDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)

  const limit = 20

  const fetchUsers = async () => {
    setLoading(true)
    try {
      const res = await usersApi.getList({ page, limit, search: search || undefined })
      setUsers(res.users)
      setTotal(res.total)
    } catch (err) {
      console.error('Failed to fetch users:', err)
    } finally {
      setLoading(false)
    }
  }

  const fetchUserDetail = async (userId: string) => {
    setDetailLoading(true)
    try {
      const detail = await usersApi.getDetail(userId)
      setSelectedUser(detail)
    } catch (err) {
      console.error('Failed to fetch user detail:', err)
    } finally {
      setDetailLoading(false)
    }
  }

  useEffect(() => {
    fetchUsers()
  }, [page])

  const handleSearch = (e: React.FormEvent) => {
    e.preventDefault()
    setPage(1)
    fetchUsers()
  }

  const totalPages = Math.ceil(total / limit)

  return (
    <>
      <Header title="用户管理" onRefresh={fetchUsers} loading={loading} />

      <div className="p-6 space-y-4 overflow-auto">
        {/* 搜索栏 */}
        <form onSubmit={handleSearch} className="flex gap-4">
          <div className="relative flex-1 max-w-md">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400" size={20} />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="搜索邮箱..."
              className="w-full pl-10 pr-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            />
          </div>
          <button
            type="submit"
            className="px-4 py-2 bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition"
          >
            搜索
          </button>
        </form>

        {/* 用户列表 */}
        <div className="bg-white rounded-xl shadow-sm overflow-hidden">
          <table className="w-full">
            <thead className="bg-gray-50 border-b">
              <tr>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">邮箱</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">状态</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">设备数</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">注册时间</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">最后活跃</th>
                <th className="px-6 py-3"></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-200">
              {users.map((user) => (
                <tr key={user.id} className="hover:bg-gray-50">
                  <td className="px-6 py-4 whitespace-nowrap">
                    <span className="text-sm text-gray-900">{user.email}</span>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap">
                    <div className="flex gap-2">
                      {user.email_verified ? (
                        <span className="px-2 py-1 text-xs bg-green-100 text-green-700 rounded">已验证</span>
                      ) : (
                        <span className="px-2 py-1 text-xs bg-yellow-100 text-yellow-700 rounded">未验证</span>
                      )}
                      {!user.is_active && (
                        <span className="px-2 py-1 text-xs bg-red-100 text-red-700 rounded">已禁用</span>
                      )}
                    </div>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {user.device_count}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {new Date(user.created_at).toLocaleDateString('zh-CN')}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {user.last_active_at
                      ? new Date(user.last_active_at).toLocaleDateString('zh-CN')
                      : '-'}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-right">
                    <button
                      onClick={() => fetchUserDetail(user.id)}
                      className="text-blue-600 hover:text-blue-800 text-sm"
                    >
                      详情
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          {users.length === 0 && !loading && (
            <div className="py-12 text-center text-gray-500">暂无数据</div>
          )}
        </div>

        {/* 分页 */}
        {totalPages > 1 && (
          <div className="flex items-center justify-between">
            <p className="text-sm text-gray-500">
              共 {total} 条记录，第 {page} / {totalPages} 页
            </p>
            <div className="flex gap-2">
              <button
                onClick={() => setPage((p) => Math.max(1, p - 1))}
                disabled={page === 1}
                className="p-2 border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
              >
                <ChevronLeft size={20} />
              </button>
              <button
                onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
                disabled={page === totalPages}
                className="p-2 border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
              >
                <ChevronRight size={20} />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* 用户详情弹窗 */}
      {selectedUser && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50">
          <div className="bg-white rounded-xl w-full max-w-2xl max-h-[80vh] overflow-auto m-4">
            <div className="p-6 border-b flex items-center justify-between sticky top-0 bg-white">
              <h3 className="text-lg font-semibold">用户详情</h3>
              <button
                onClick={() => setSelectedUser(null)}
                className="p-2 hover:bg-gray-100 rounded-lg"
              >
                <X size={20} />
              </button>
            </div>

            {detailLoading ? (
              <div className="p-6 text-center text-gray-500">加载中...</div>
            ) : (
              <div className="p-6 space-y-6">
                {/* 基本信息 */}
                <section>
                  <h4 className="text-sm font-medium text-gray-500 mb-3">基本信息</h4>
                  <div className="grid grid-cols-2 gap-4">
                    <div>
                      <p className="text-xs text-gray-400">邮箱</p>
                      <p className="text-sm">{selectedUser.email}</p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">注册时间</p>
                      <p className="text-sm">{new Date(selectedUser.created_at).toLocaleString('zh-CN')}</p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">邮箱验证</p>
                      <p className="text-sm">{selectedUser.email_verified ? '已验证' : '未验证'}</p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">账户状态</p>
                      <p className="text-sm">{selectedUser.is_active ? '正常' : '已禁用'}</p>
                    </div>
                  </div>
                </section>

                {/* 锁屏设置 */}
                <section>
                  <h4 className="text-sm font-medium text-gray-500 mb-3">锁屏设置</h4>
                  <div className="grid grid-cols-2 gap-4">
                    <div>
                      <p className="text-xs text-gray-400">锁屏状态</p>
                      <p className="text-sm">{selectedUser.lock_enabled ? '已启用' : '未启用'}</p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">锁屏时间</p>
                      <p className="text-sm">
                        {selectedUser.lock_start_time && selectedUser.lock_end_time
                          ? `${selectedUser.lock_start_time} - ${selectedUser.lock_end_time}`
                          : '-'}
                      </p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">信任邮箱</p>
                      <p className="text-sm">{selectedUser.trusted_email || '-'}</p>
                    </div>
                    <div>
                      <p className="text-xs text-gray-400">时区</p>
                      <p className="text-sm">{selectedUser.timezone}</p>
                    </div>
                  </div>
                </section>

                {/* 设备列表 */}
                <section>
                  <h4 className="text-sm font-medium text-gray-500 mb-3">
                    设备 ({selectedUser.devices.length})
                  </h4>
                  {selectedUser.devices.length > 0 ? (
                    <div className="space-y-2">
                      {selectedUser.devices.map((device) => (
                        <div
                          key={device.id}
                          className="flex items-center justify-between p-3 bg-gray-50 rounded-lg"
                        >
                          <div>
                            <p className="text-sm font-medium">{device.device_name || device.device_type}</p>
                            <p className="text-xs text-gray-500">{device.device_type}</p>
                          </div>
                          <p className="text-xs text-gray-400">
                            {device.last_active_at
                              ? new Date(device.last_active_at).toLocaleString('zh-CN')
                              : '从未活跃'}
                          </p>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <p className="text-sm text-gray-400">暂无设备</p>
                  )}
                </section>

                {/* 最近事件 */}
                <section>
                  <h4 className="text-sm font-medium text-gray-500 mb-3">
                    最近事件 ({selectedUser.recent_events.length})
                  </h4>
                  {selectedUser.recent_events.length > 0 ? (
                    <div className="space-y-2 max-h-48 overflow-auto">
                      {selectedUser.recent_events.slice(0, 10).map((event) => (
                        <div
                          key={event.id}
                          className="flex items-center justify-between p-2 text-sm border-b"
                        >
                          <span className="font-mono text-xs">{event.event_name}</span>
                          <span className="text-xs text-gray-400">
                            {new Date(event.timestamp).toLocaleString('zh-CN')}
                          </span>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <p className="text-sm text-gray-400">暂无事件</p>
                  )}
                </section>
              </div>
            )}
          </div>
        </div>
      )}
    </>
  )
}
