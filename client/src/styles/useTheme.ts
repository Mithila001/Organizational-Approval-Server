import { useLayoutEffect, useState } from 'react'
import { applyTheme, type Theme } from './palette'

export type { Theme } from './palette'
const key = 'oas-theme'
type TextSize = 'compact' | 'balanced' | 'larger'
const textSizeKey = 'oas-text-size'
function initialTextSize(): TextSize {
  try {
    const stored = localStorage.getItem(textSizeKey)
    if (stored === 'compact' || stored === 'balanced' || stored === 'larger') return stored
  } catch { /* Use the default when storage is unavailable. */ }
  return 'balanced'
}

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
export function initializeTheme() { applyTheme(initialTheme()); document.documentElement.dataset.textSize = initialTextSize() }

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(initialTheme)
  const [textSize, setTextSize] = useState<TextSize>(initialTextSize)
  useLayoutEffect(() => {
    applyTheme(theme)
    try {
      localStorage.setItem(key, theme)
    } catch {
      // The theme still works for this page.
    }
  }, [theme])
  useLayoutEffect(() => {
    document.documentElement.dataset.textSize = textSize
    try { localStorage.setItem(textSizeKey, textSize) } catch { /* Keep the selection for this session. */ }
  }, [textSize])

  return { theme, toggleTheme: () => setTheme(value => value === 'light' ? 'dark' : 'light'), textSize, setTextSize }
}

export type ThemeControls = ReturnType<typeof useTheme>
