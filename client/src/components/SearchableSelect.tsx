import { useEffect, useId, useState } from 'react'
import { ChevronDown } from 'lucide-react'
import { Button } from './buttons'
import './SearchableSelect.css'

type Option = { id: string; label: string }

export function SearchableSelect({ label, value, options, search, onSearch, onChange, page, totalPages, onPage, loading, error }: {
  label: string; value: string; options: Option[]; search: string; onSearch: (value: string) => void; onChange: (id: string) => void
  page: number; totalPages: number; onPage: (page: number) => void; loading?: boolean; error?: boolean
}) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(0)
  const [chosen, setChosen] = useState<Option | null>(null)
  useEffect(() => { if (open) document.getElementById(id + '-option-' + active)?.scrollIntoView({ block: 'nearest' }) }, [open, id, active, options.length])
  const selected = options.find(o => o.id === value) || (chosen?.id === value ? chosen : null)
  function choose(option: Option) { setChosen(option); onChange(option.id); setOpen(false); onSearch('') }
  return <div className="searchable-select" onBlur={e => { if (!e.currentTarget.contains(e.relatedTarget)) setOpen(false) }}>
    <label htmlFor={id} className="text-[13px] font-medium">{label}</label>
    <div className="searchable-select-input"><input id={id} className="ui-field" role="combobox" autoComplete="off" aria-expanded={open} aria-controls={id + '-list'} aria-autocomplete="list" aria-activedescendant={open && options[active] ? id + '-option-' + active : undefined}
      value={open ? search : selected?.label || (value ? 'Selected ' + label.toLowerCase() : '')} placeholder={'Select ' + label.toLowerCase()}
      onFocus={() => { setOpen(true); setActive(0); onSearch('') }} onClick={() => { if (!open) { setOpen(true); setActive(0); onSearch('') } }} onChange={e => { onSearch(e.target.value); setActive(0) }}
      onKeyDown={e => { if (e.key === 'ArrowDown') { e.preventDefault(); if (!open) { setOpen(true); setActive(0) } else setActive(i => Math.min(i + 1, Math.max(0, options.length - 1))) } else if (e.key === 'ArrowUp') { e.preventDefault(); setActive(i => Math.max(i - 1, 0)) } else if (e.key === 'Enter' && open) { e.preventDefault(); if (options[active]) choose(options[active]) } else if (e.key === 'Escape') { setOpen(false); e.preventDefault() } }} /><ChevronDown aria-hidden="true" size={16} /></div>
    {open && <div className="searchable-select-popup">
      <div id={id + '-list'} role="listbox" aria-label={label} className="searchable-select-options">
        {options.map((option, i) => <div id={id + '-option-' + i} key={option.id} role="option" aria-selected={option.id === value} className={'searchable-select-option' + (i === active ? ' is-active' : '')} onMouseEnter={() => setActive(i)} onMouseDown={e => e.preventDefault()} onClick={() => choose(option)}>{option.label}</div>)}
      </div>
      <div className="searchable-select-status" aria-live="polite">{error ? 'Unable to load options' : loading ? 'Loading…' : !options.length ? 'No matching options' : ''}</div>
      {totalPages > 1 && <div className="flex gap-2"><Button size="compact" disabled={page === 0} onClick={() => { onPage(page - 1); setActive(0) }}>Previous</Button><Button size="compact" disabled={page + 1 >= totalPages} onClick={() => { onPage(page + 1); setActive(0) }}>Next</Button></div>}
    </div>}
  </div>
}
