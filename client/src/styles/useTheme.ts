import { useLayoutEffect, useState } from 'react'
import { applyTheme, type Theme } from './palette'

export type { Theme } from './palette'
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

// Set the stored palette before the first React render, then keep it synchronized.
export function initializeTheme() { applyTheme(initialTheme()) }

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(initialTheme)
  useLayoutEffect(() => {
    applyTheme(theme)
    try {
      localStorage.setItem(key, theme)
    } catch {
      // The theme still works for this page.
    }
  }, [theme])

  return { theme, toggleTheme: () => setTheme(value => value === 'light' ? 'dark' : 'light') }
}

export type ThemeControls = ReturnType<typeof useTheme>
