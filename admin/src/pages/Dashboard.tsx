import { useEffect, useState } from 'react'
import { Users, UserCheck, Globe, Download, TrendingUp, Eye } from 'lucide-react'
import { Header } from '../components/Layout/Header'
import { StatCard } from '../components/Charts/StatCard'
import { LineChart } from '../components/Charts/LineChart'
import { dashboardApi } from '../services/api'
import type { DashboardOverview, TrendsData, WebsiteOverview, WebsiteTrendsData } from '../types'

export function Dashboard() {
  const [loading, setLoading] = useState(true)
  const [overview, setOverview] = useState<DashboardOverview | null>(null)
  const [trends, setTrends] = useState<TrendsData | null>(null)
  const [websiteOverview, setWebsiteOverview] = useState<WebsiteOverview | null>(null)
  const [websiteTrends, setWebsiteTrends] = useState<WebsiteTrendsData | null>(null)

  const fetchData = async () => {
    setLoading(true)
    try {
      const [ov, tr, wov, wtr] = await Promise.all([
        dashboardApi.getOverview(),
        dashboardApi.getTrends(30),
        dashboardApi.getWebsiteOverview(),
        dashboardApi.getWebsiteTrends(30),
      ])
      setOverview(ov)
      setTrends(tr)
      setWebsiteOverview(wov)
      setWebsiteTrends(wtr)
    } catch (err) {
      console.error('Failed to fetch dashboard data:', err)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchData()
  }, [])

  // 转换趋势数据为图表格式
  const dauChartData = trends?.dates.map((date, i) => ({
    date,
    DAU: trends.dau[i],
  })) || []

  const websiteChartData = websiteTrends?.dates.map((date, i) => ({
    date,
    UV: websiteTrends.uv[i],
    PV: websiteTrends.pv[i],
    下载: websiteTrends.downloads[i],
  })) || []

  const SOURCE_LABELS: Record<string, string> = {
    direct: '直接访问',
    organic_search: '搜索引擎',
    social: '社交平台',
    referral: '外链引荐',
  }
  const sourceEntries = Object.entries(websiteOverview?.traffic_sources ?? {})
    .sort((a, b) => b[1] - a[1])
  const geoEntries = Object.entries(websiteOverview?.geo_stats ?? {})
    .sort((a, b) => b[1] - a[1])
    .slice(0, 10)

  return (
    <>
      <Header title="仪表板" onRefresh={fetchData} loading={loading} />

      <div className="p-6 space-y-6 overflow-auto">
        {/* 应用数据 */}
        <section>
          <h3 className="text-lg font-semibold text-gray-700 mb-4">应用数据</h3>
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
            <StatCard
              title="日活用户 (DAU)"
              value={overview?.dau ?? '-'}
              change={overview?.dau_change}
              icon={TrendingUp}
            />
            <StatCard
              title="月活用户 (MAU)"
              value={overview?.mau ?? '-'}
              icon={Users}
            />
            <StatCard
              title="今日新用户"
              value={overview?.new_users_today ?? '-'}
              icon={UserCheck}
            />
            <StatCard
              title="邮箱验证率"
              value={overview?.email_verification_rate?.toFixed(1) ?? '-'}
              suffix="%"
            />
          </div>
        </section>

        {/* 官网数据 */}
        <section>
          <h3 className="text-lg font-semibold text-gray-700 mb-4">官网数据</h3>
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
            <StatCard
              title="今日 UV"
              value={websiteOverview?.uv ?? '-'}
              change={websiteOverview?.uv_change}
              icon={Eye}
            />
            <StatCard
              title="今日 PV"
              value={websiteOverview?.pv ?? '-'}
              change={websiteOverview?.pv_change}
              icon={Globe}
            />
            <StatCard
              title="下载点击"
              value={websiteOverview?.downloads ?? '-'}
              icon={Download}
            />
            <StatCard
              title="下载转化率"
              value={websiteOverview?.download_rate?.toFixed(1) ?? '-'}
              suffix="%"
            />
          </div>
        </section>

        {/* 趋势图表 */}
        <section className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <LineChart
            title="DAU 趋势（30天）"
            data={dauChartData}
            lines={[{ dataKey: 'DAU', name: 'DAU', color: '#3b82f6' }]}
          />
          <LineChart
            title="官网流量趋势（30天）"
            data={websiteChartData}
            lines={[
              { dataKey: 'UV', name: 'UV', color: '#10b981' },
              { dataKey: 'PV', name: 'PV', color: '#6366f1' },
              { dataKey: '下载', name: '下载', color: '#f59e0b' },
            ]}
          />
        </section>

        {/* 来源 / 地区分布（今日，自建统计） */}
        <section className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div className="bg-white rounded-xl p-6 shadow-sm">
            <h3 className="text-lg font-semibold text-gray-800 mb-4">今日流量来源</h3>
            {sourceEntries.length === 0 ? (
              <p className="text-sm text-gray-400">暂无数据</p>
            ) : (
              <div className="space-y-2">
                {sourceEntries.map(([key, count]) => (
                  <div key={key} className="flex items-center justify-between text-sm">
                    <span className="text-gray-600">{SOURCE_LABELS[key] ?? key}</span>
                    <span className="font-semibold text-gray-900">{count.toLocaleString()}</span>
                  </div>
                ))}
              </div>
            )}
          </div>
          <div className="bg-white rounded-xl p-6 shadow-sm">
            <h3 className="text-lg font-semibold text-gray-800 mb-4">今日地区分布（Top 10）</h3>
            {geoEntries.length === 0 ? (
              <p className="text-sm text-gray-400">暂无数据</p>
            ) : (
              <div className="space-y-2">
                {geoEntries.map(([country, count]) => (
                  <div key={country} className="flex items-center justify-between text-sm">
                    <span className="text-gray-600">{country}</span>
                    <span className="font-semibold text-gray-900">{count.toLocaleString()}</span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </section>

        {/* 总用户数 */}
        <section>
          <div className="bg-white rounded-xl p-6 shadow-sm">
            <h3 className="text-lg font-semibold text-gray-800 mb-4">用户统计</h3>
            <div className="grid grid-cols-3 gap-8">
              <div>
                <p className="text-gray-500 text-sm">总用户数</p>
                <p className="text-2xl font-bold text-gray-900 mt-1">
                  {overview?.total_users?.toLocaleString() ?? '-'}
                </p>
              </div>
              <div>
                <p className="text-gray-500 text-sm">已验证用户</p>
                <p className="text-2xl font-bold text-green-600 mt-1">
                  {overview?.verified_users?.toLocaleString() ?? '-'}
                </p>
              </div>
              <div>
                <p className="text-gray-500 text-sm">下载分布</p>
                <p className="text-sm text-gray-600 mt-2">
                  Intel: {websiteOverview?.download_intel ?? 0} |
                  ARM: {websiteOverview?.download_arm ?? 0}
                </p>
              </div>
            </div>
          </div>
        </section>
      </div>
    </>
  )
}
