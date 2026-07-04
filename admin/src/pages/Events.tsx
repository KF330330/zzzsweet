import { useEffect, useState } from 'react'
import { Filter, ChevronLeft, ChevronRight } from 'lucide-react'
import { Header } from '../components/Layout/Header'
import { eventsApi } from '../services/api'
import type { EventItem } from '../types'

const EVENT_CATEGORIES = [
  { value: '', label: '全部类别' },
  { value: 'user_behavior', label: '用户行为' },
  { value: 'system_event', label: '系统事件' },
  { value: 'error_event', label: '错误事件' },
]

export function Events() {
  const [loading, setLoading] = useState(true)
  const [events, setEvents] = useState<EventItem[]>([])
  const [total, setTotal] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [offset, setOffset] = useState(0)

  const [filters, setFilters] = useState({
    event_name: '',
    event_category: '',
    user_id: '',
    start_date: '',
    end_date: '',
  })

  const limit = 50

  const fetchEvents = async (newOffset = 0) => {
    setLoading(true)
    try {
      const res = await eventsApi.getList({
        ...filters,
        event_name: filters.event_name || undefined,
        event_category: filters.event_category || undefined,
        user_id: filters.user_id || undefined,
        start_date: filters.start_date || undefined,
        end_date: filters.end_date || undefined,
        limit,
        offset: newOffset,
      })
      setEvents(res.events)
      setTotal(res.total)
      setHasMore(res.has_more)
      setOffset(newOffset)
    } catch (err) {
      console.error('Failed to fetch events:', err)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchEvents(0)
  }, [])

  const handleFilter = (e: React.FormEvent) => {
    e.preventDefault()
    fetchEvents(0)
  }

  const handleReset = () => {
    setFilters({
      event_name: '',
      event_category: '',
      user_id: '',
      start_date: '',
      end_date: '',
    })
    fetchEvents(0)
  }

  const getCategoryBadge = (category: string) => {
    switch (category) {
      case 'user_behavior':
        return <span className="px-2 py-1 text-xs bg-blue-100 text-blue-700 rounded">用户行为</span>
      case 'system_event':
        return <span className="px-2 py-1 text-xs bg-green-100 text-green-700 rounded">系统事件</span>
      case 'error_event':
        return <span className="px-2 py-1 text-xs bg-red-100 text-red-700 rounded">错误事件</span>
      default:
        return <span className="px-2 py-1 text-xs bg-gray-100 text-gray-700 rounded">{category}</span>
    }
  }

  return (
    <>
      <Header title="事件查询" onRefresh={() => fetchEvents(offset)} loading={loading} />

      <div className="p-6 space-y-4 overflow-auto">
        {/* 筛选条件 */}
        <form onSubmit={handleFilter} className="bg-white rounded-xl p-4 shadow-sm">
          <div className="flex items-center gap-2 mb-4">
            <Filter size={20} className="text-gray-400" />
            <span className="font-medium text-gray-700">筛选条件</span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 lg:grid-cols-5 gap-4">
            <input
              type="text"
              value={filters.event_name}
              onChange={(e) => setFilters((f) => ({ ...f, event_name: e.target.value }))}
              placeholder="事件名称 (支持 lock.*)"
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            />

            <select
              value={filters.event_category}
              onChange={(e) => setFilters((f) => ({ ...f, event_category: e.target.value }))}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            >
              {EVENT_CATEGORIES.map((cat) => (
                <option key={cat.value} value={cat.value}>
                  {cat.label}
                </option>
              ))}
            </select>

            <input
              type="text"
              value={filters.user_id}
              onChange={(e) => setFilters((f) => ({ ...f, user_id: e.target.value }))}
              placeholder="用户 ID"
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            />

            <input
              type="date"
              value={filters.start_date}
              onChange={(e) => setFilters((f) => ({ ...f, start_date: e.target.value }))}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            />

            <input
              type="date"
              value={filters.end_date}
              onChange={(e) => setFilters((f) => ({ ...f, end_date: e.target.value }))}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:border-transparent outline-none"
            />
          </div>

          <div className="flex gap-2 mt-4">
            <button
              type="submit"
              className="px-4 py-2 bg-blue-600 text-white rounded-lg text-sm hover:bg-blue-700 transition"
            >
              查询
            </button>
            <button
              type="button"
              onClick={handleReset}
              className="px-4 py-2 border border-gray-300 text-gray-600 rounded-lg text-sm hover:bg-gray-50 transition"
            >
              重置
            </button>
          </div>
        </form>

        {/* 事件列表 */}
        <div className="bg-white rounded-xl shadow-sm overflow-hidden">
          <table className="w-full">
            <thead className="bg-gray-50 border-b">
              <tr>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">事件名称</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">类别</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">时间</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">用户</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">设备</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase">来源</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-200">
              {events.map((event) => (
                <tr key={event.id} className="hover:bg-gray-50">
                  <td className="px-6 py-4 whitespace-nowrap">
                    <span className="font-mono text-sm text-gray-900">{event.event_name}</span>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap">
                    {getCategoryBadge(event.event_category)}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {new Date(event.timestamp).toLocaleString('zh-CN')}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {event.user_id ? (
                      <span className="font-mono text-xs">{event.user_id.slice(0, 8)}...</span>
                    ) : (
                      '-'
                    )}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {event.device_type || '-'}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap">
                    <span className="px-2 py-1 text-xs bg-gray-100 text-gray-600 rounded">
                      {event.source}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          {events.length === 0 && !loading && (
            <div className="py-12 text-center text-gray-500">暂无数据</div>
          )}
        </div>

        {/* 分页 */}
        <div className="flex items-center justify-between">
          <p className="text-sm text-gray-500">
            共 {total} 条记录，当前显示 {offset + 1} - {offset + events.length}
          </p>
          <div className="flex gap-2">
            <button
              onClick={() => fetchEvents(Math.max(0, offset - limit))}
              disabled={offset === 0}
              className="p-2 border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
            >
              <ChevronLeft size={20} />
            </button>
            <button
              onClick={() => fetchEvents(offset + limit)}
              disabled={!hasMore}
              className="p-2 border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
            >
              <ChevronRight size={20} />
            </button>
          </div>
        </div>
      </div>
    </>
  )
}
