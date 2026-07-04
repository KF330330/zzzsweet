interface ConfirmDialogProps {
  isOpen: boolean
  title: string
  message: string
  confirmText?: string
  cancelText?: string
  onConfirm: () => void
  onCancel: () => void
}

export default function ConfirmDialog({
  isOpen,
  title,
  message,
  confirmText = '确认',
  cancelText = '取消',
  onConfirm,
  onCancel
}: ConfirmDialogProps) {
  if (!isOpen) return null

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center">
      {/* 背景遮罩 */}
      <div
        className="absolute inset-0 bg-black/40"
        onClick={onCancel}
      />

      {/* 对话框 */}
      <div className="relative bg-white rounded-xl shadow-xl w-80 overflow-hidden">
        {/* 内容 */}
        <div className="p-6">
          <h3 className="text-base font-medium text-gray-900 mb-2">
            {title}
          </h3>
          <p className="text-sm text-gray-500">
            {message}
          </p>
        </div>

        {/* 按钮 */}
        <div className="flex border-t border-gray-100">
          <button
            onClick={onCancel}
            className="flex-1 py-3 text-sm text-gray-600 hover:bg-gray-50 transition-colors"
          >
            {cancelText}
          </button>
          <div className="w-px bg-gray-100" />
          <button
            onClick={onConfirm}
            className="flex-1 py-3 text-sm text-red-500 font-medium hover:bg-red-50 transition-colors"
          >
            {confirmText}
          </button>
        </div>
      </div>
    </div>
  )
}
