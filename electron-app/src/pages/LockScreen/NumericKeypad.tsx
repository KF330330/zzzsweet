interface NumericKeypadProps {
  onDigit: (digit: string) => void
  onDelete: () => void
  onConfirm: () => void
  disabled: boolean
  canConfirm: boolean
}

export default function NumericKeypad({
  onDigit,
  onDelete,
  onConfirm,
  disabled,
  canConfirm
}: NumericKeypadProps) {
  const rows = [
    ['1', '2', '3'],
    ['4', '5', '6'],
    ['7', '8', '9'],
    ['del', '0', 'confirm']
  ]

  const handleClick = (key: string) => {
    if (disabled) return

    if (key === 'del') {
      onDelete()
    } else if (key === 'confirm') {
      onConfirm()
    } else {
      onDigit(key)
    }
  }

  return (
    <div className="mt-12 flex flex-col gap-3">
      {rows.map((row, rowIndex) => (
        <div key={rowIndex} className="flex gap-5 justify-center">
          {row.map((key) => (
            <button
              key={key}
              className={`num-button ${key === 'confirm' && canConfirm ? 'confirm' : ''}`}
              onClick={() => handleClick(key)}
              disabled={disabled}
            >
              {key === 'del' ? (
                <DeleteIcon />
              ) : key === 'confirm' ? (
                <LockOpenIcon />
              ) : (
                key
              )}
            </button>
          ))}
        </div>
      ))}
    </div>
  )
}

function DeleteIcon() {
  return (
    <svg
      className="w-6 h-6"
      fill="none"
      stroke="currentColor"
      viewBox="0 0 24 24"
    >
      <path
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth={2}
        d="M12 14l2-2m0 0l2-2m-2 2l-2-2m2 2l2 2M3 12l6.414-6.414a2 2 0 011.414-.586H19a2 2 0 012 2v10a2 2 0 01-2 2h-8.172a2 2 0 01-1.414-.586L3 12z"
      />
    </svg>
  )
}

function LockOpenIcon() {
  return (
    <svg
      className="w-6 h-6"
      fill="none"
      stroke="currentColor"
      viewBox="0 0 24 24"
    >
      <path
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth={2}
        d="M8 11V7a4 4 0 118 0m-4 8v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2z"
      />
    </svg>
  )
}
