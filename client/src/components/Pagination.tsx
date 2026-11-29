import { ChevronLeft, ChevronRight } from 'lucide-react'
import { IconButton } from './ui'

export function Pagination({ page, totalPages, totalItems, onChange }: { page: number; totalPages: number; totalItems: number; onChange: (page: number) => void }) {
  return <div className="ui-pagination flex min-h-11 items-center justify-between gap-2 border-t border-line px-4 py-1 text-xs text-muted">
    <span>{totalItems} records</span>
    <div className="flex items-center gap-2">
      <IconButton label="Previous page" disabled={page <= 0} onClick={() => onChange(page - 1)}><ChevronLeft size={17} /></IconButton>
      <span className="tabular-nums">{totalPages ? page + 1 : 0} / {totalPages}</span>
      <IconButton label="Next page" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)}><ChevronRight size={17} /></IconButton>
    </div>
  </div>
}
