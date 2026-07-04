import { ArrowUp, ArrowDown, type LucideIcon } from 'lucide-react'

interface StatCardProps {
  title: string
  value: number | string
  change?: number
  icon?: LucideIcon
  suffix?: string
}

export function StatCard({ title, value, change, icon: Icon, suffix }: StatCardProps) {
  const isPositive = change !== undefined && change >= 0

  return (
    <div className="bg-white rounded-xl p-6 shadow-sm">
      <div className="flex items-center justify-between mb-4">
        <span className="text-gray-500 text-sm">{title}</span>
        {Icon && (
          <div className="w-10 h-10 bg-blue-50 rounded-lg flex items-center justify-center">
            <Icon size={20} className="text-blue-600" />
          </div>
        )}
      </div>
      <div className="flex items-end gap-2">
        <span className="text-3xl font-bold text-gray-900">
          {typeof value === 'number' ? value.toLocaleString() : value}
          {suffix && <span className="text-lg text-gray-500">{suffix}</span>}
        </span>
        {change !== undefined && (
          <span
            className={`flex items-center text-sm ${
              isPositive ? 'text-green-600' : 'text-red-600'
            }`}
          >
            {isPositive ? <ArrowUp size={14} /> : <ArrowDown size={14} />}
            {Math.abs(change).toFixed(1)}%
          </span>
        )}
      </div>
    </div>
  )
}
