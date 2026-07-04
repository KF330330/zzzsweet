interface PasswordInputProps {
  value: string
  isShaking: boolean
}

export default function PasswordInput({ value, isShaking }: PasswordInputProps) {
  return (
    <div className={`flex gap-4 ${isShaking ? 'shake' : ''}`}>
      {[0, 1, 2, 3, 4, 5].map((index) => (
        <div
          key={index}
          className={`password-dot ${index < value.length ? 'filled' : 'empty'}`}
        />
      ))}
    </div>
  )
}
