/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        'lock-bg': '#000000',
        'lock-text': '#ffffff',
        'lock-gray': '#6b7280',
        'lock-error': '#ef4444',
        'lock-warning': '#f97316',
        'lock-success': '#22c55e',
      },
      fontSize: {
        'time-display': ['80px', { lineHeight: '1', fontWeight: '100' }],
      },
      animation: {
        shake: 'shake 0.4s ease-in-out',
        twinkle: 'twinkle 2s ease-in-out infinite',
      },
      keyframes: {
        shake: {
          '0%, 100%': { transform: 'translateX(0)' },
          '25%': { transform: 'translateX(-10px)' },
          '75%': { transform: 'translateX(10px)' },
        },
        twinkle: {
          '0%, 100%': { opacity: '0.3' },
          '50%': { opacity: '1' },
        },
      },
    },
  },
  plugins: [],
}
