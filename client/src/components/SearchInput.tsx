import { Search, X } from 'lucide-react'
import { useId } from 'react'
import { IconButton } from './buttons'

export function SearchInput({ value, onChange, label = 'Search', placeholder = 'Search records', disabled = false }: {
  value: string
  onChange: (value: string) => void
  label?: string
  placeholder?: string
  disabled?: boolean
}) {
  const id = useId()
  return <div className="grid min-w-0 gap-1.5">
    <label htmlFor={id} className="text-[length:var(--font-label)] font-medium">{label}</label>
    <div className="ui-search-input">
      <Search size={17} aria-hidden="true" className="shrink-0 text-muted" />
      <input id={id} value={value} onChange={e => onChange(e.target.value)} placeholder={placeholder} disabled={disabled} autoComplete="off" />
      {value && <IconButton label={'Clear ' + label.toLowerCase()} disabled={disabled} onClick={() => onChange('')}><X /></IconButton>}
    </div>
  </div>
}
