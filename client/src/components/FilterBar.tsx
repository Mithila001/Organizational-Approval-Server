import { ChevronDown, RotateCcw, Search, SlidersHorizontal } from 'lucide-react'
import { useId, useState } from 'react'
import type { ReactNode } from 'react'
import { Button } from './buttons'
import { SearchInput } from './SearchInput'

type SearchField = { value: string; onChange: (value: string) => void; label?: string; placeholder?: string }

export function FilterBar({ search, primary, advanced, advancedCount = 0, onApply, onReset, applyLabel = 'Search' }: {
  search?: SearchField
  primary?: ReactNode
  advanced?: ReactNode
  advancedCount?: number
  onApply: () => void
  onReset: () => void
  applyLabel?: string
}) {
  const [expanded, setExpanded] = useState(false)
  const id = useId()
  return <form className="ui-filter" aria-label="Filters" onSubmit={e => { e.preventDefault(); onApply() }}>
    <div className="ui-filter-main">
      {search && <div className="ui-filter-search"><SearchInput {...search} /></div>}
      {primary && <div className="ui-filter-fields">{primary}</div>}
      <div className="ui-filter-actions">
        <Button type="submit" variant="primary"><Search />{applyLabel}</Button>
        {advanced && <Button variant={expanded || advancedCount ? 'secondary' : 'ghost'} aria-expanded={expanded} aria-controls={id} onClick={() => setExpanded(v => !v)}><SlidersHorizontal />Filters{advancedCount > 0 && <span className="rounded bg-primary-soft px-1.5 text-xs text-primary">{advancedCount}</span>}<ChevronDown className={expanded ? 'rotate-180' : ''} /></Button>}
        <Button variant="ghost" onClick={() => { onReset(); setExpanded(false) }}><RotateCcw />Reset</Button>
      </div>
    </div>
    {advanced && <div id={id} hidden={!expanded} className="ui-filter-advanced"><div className="ui-filter-fields">{advanced}</div></div>}
  </form>
}
