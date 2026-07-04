import { create } from 'zustand'

interface LockStore {
  // 状态
  passwordInput: string
  isShaking: boolean
  error: string | null
  remainingDelay: number
  quote: string

  // Actions
  setPasswordInput: (input: string) => void
  appendDigit: (digit: string) => void
  deleteLastDigit: () => void
  clearPassword: () => void
  setShaking: (shaking: boolean) => void
  setError: (error: string | null) => void
  setRemainingDelay: (seconds: number) => void
  setQuote: (quote: string) => void
  triggerShake: () => void
}

export const useLockStore = create<LockStore>((set) => ({
  passwordInput: '',
  isShaking: false,
  error: null,
  remainingDelay: 0,
  quote: '早睡早起身体好',

  setPasswordInput: (input) => set({ passwordInput: input }),

  appendDigit: (digit) =>
    set((state) => ({
      passwordInput:
        state.passwordInput.length < 6 ? state.passwordInput + digit : state.passwordInput
    })),

  deleteLastDigit: () =>
    set((state) => ({
      passwordInput: state.passwordInput.slice(0, -1)
    })),

  clearPassword: () => set({ passwordInput: '', error: null }),

  setShaking: (shaking) => set({ isShaking: shaking }),

  setError: (error) => set({ error }),

  setRemainingDelay: (seconds) => set({ remainingDelay: seconds }),

  setQuote: (quote) => set({ quote }),

  triggerShake: () => {
    set({ isShaking: true })
    setTimeout(() => set({ isShaking: false }), 400)
  }
}))
