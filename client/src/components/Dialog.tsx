import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import { X } from 'lucide-react'
import { IconButton, PanelFooter } from './ui'

export function Dialog({ open, onClose, title, children, footer, wide = false }: {
  open: boolean
  onClose: () => void
  title: string
  children: ReactNode
  footer?: ReactNode
  wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (open && !dialog.open) dialog.showModal()
    if (!open && dialog.open) dialog.close()
  }, [open])
  return <dialog ref={ref} aria-labelledby={titleId} onCancel={e => { e.preventDefault(); onClose() }} className={'ui-dialog fixed inset-0 m-auto max-h-[90dvh] overflow-auto rounded-lg border border-line bg-surface p-0 text-ink shadow-[var(--ui-shadow)] ' + (wide ? 'w-[min(64rem,calc(100%_-_2rem))]' : 'w-[min(32rem,calc(100%_-_2rem))]')}>
    <header className="ui-panel-header sticky top-0 z-10"><h2 id={titleId} className="font-semibold">{title}</h2><IconButton label="Close dialog" onClick={onClose}><X size={18} /></IconButton></header>
    <div className="ui-panel-body">{children}</div>
    {footer && <PanelFooter className="sticky bottom-0 z-10">{footer}</PanelFooter>}
  </dialog>
}
