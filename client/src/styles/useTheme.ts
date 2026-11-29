import { useEffect, useState } from 'react'

export type Theme = 'light' | 'dark'
const key = 'oas-theme'

function initialTheme(): Theme {
  try {
    const stored = localStorage.getItem(key)
    if (stored === 'light' || stored === 'dark') return stored
  } catch {
    // Continue when browser storage is unavailable.
  }
  return 'light'
}

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(initialTheme)
  useEffect(() => {
    document.documentElement.dataset.theme = theme
    try {
      localStorage.setItem(key, theme)
    } catch {
      // The theme still works for this page.
    }
  }, [theme])

  return { theme, toggleTheme: () => setTheme(value => value === 'light' ? 'dark' : 'light') }
}

export type ThemeControls = ReturnType<typeof useTheme>
