import { useState } from 'react'
import { Dialog } from './Dialog'
import { Button, Input } from './ui'
import { ErrorMessage } from './QueryState'
import type { ReactNode } from 'react'

export function ReasonDialog({ title, onClose, onSubmit, danger = false, children, wide = false }: { title: string; onClose: () => void; onSubmit: (reason: string) => Promise<unknown>; danger?: boolean; children?: ReactNode; wide?: boolean }) {
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<unknown>(null)
  return <Dialog open wide={wide} onClose={() => { if (!busy) onClose() }} title={title} footer={<>
    <Button disabled={busy} onClick={onClose}>Cancel</Button>
    <Button disabled={busy || !reason.trim()} variant={danger ? 'danger' : 'primary'} onClick={async () => {
      setBusy(true); setError(null)
      try { await onSubmit(reason.trim()); onClose() } catch (e) { setError(e) } finally { setBusy(false) }
    }}>{busy ? 'Working…' : 'Confirm'}</Button>
  </>}>
    <div className="grid gap-3">{children}<Input label="Reason" maxLength={1000} value={reason} onChange={e => setReason(e.target.value)} required /><ErrorMessage error={error} /></div>
  </Dialog>
}
