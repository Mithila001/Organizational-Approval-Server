import { useState } from 'react'

/** Explicit apply keeps typing and changing multiple filters from starting requests. */
export function useListFilters<T extends Record<string, string>>(initial: T) {
  const [draft, setDraft] = useState(initial)
  const [applied, setApplied] = useState(initial)
  const [page, setPage] = useState(0)
  function set<K extends keyof T>(key: K, value: T[K]) {
    setDraft(previous => ({ ...previous, [key]: value }))
  }
  function apply() {
    setApplied(draft)
    setPage(0)
  }
  function reset() {
    setDraft(initial)
    setApplied(initial)
    setPage(0)
  }
  return { draft, applied, page, setPage, set, apply, reset }
}
