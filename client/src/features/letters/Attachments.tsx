import { useState } from 'react'
import { Download, FileText, Paperclip, Trash2 } from 'lucide-react'
import { Button, IconButton } from '../../components/ui'
import { ErrorMessage } from '../../components/QueryState'
import { letterApi } from './api'
import type { Attachment } from './types'

function sizeLabel(bytes: number) {
  return bytes < 1024 * 1024 ? Math.max(1, Math.round(bytes / 1024)) + ' KB' : (bytes / (1024 * 1024)).toFixed(1) + ' MB'
}
export function Attachments({ letterId, files, staged = [], revisionId, editable = false, busy = false, onAdd, onRemove }: {
  letterId: string; files: Attachment[]; staged?: string[]; revisionId?: string; editable?: boolean; busy?: boolean
  onAdd?: (files: File[]) => Promise<void>; onRemove?: (file: Attachment) => Promise<void>
}) {
  const [error, setError] = useState<unknown>(null)
  const [downloading, setDownloading] = useState('')
  async function download(file: Attachment) {
    setError(null); setDownloading(file.id)
    try {
      const blob = await letterApi.download(letterId, file.id, revisionId ?? (staged.includes(file.id) ? 'staged' : 'current'))
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url; anchor.download = file.originalName; anchor.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (e) { setError(e) } finally { setDownloading('') }
  }
  return <div className="grid gap-2">
    <div className="flex items-center justify-between"><h3 className="font-medium">Attachments <span className="text-muted">({files.length})</span></h3>
      {editable && <label className={'inline-flex min-h-9 items-center gap-2 rounded-md border border-line px-3 hover:bg-hover ' + (busy ? 'pointer-events-none opacity-50' : 'cursor-pointer')}><Paperclip size={16} /> Attach files<input aria-label="Attach files" className="sr-only" type="file" multiple accept="image/jpeg,image/png,application/pdf" disabled={busy} onChange={async e => {
        const selected = Array.from(e.target.files ?? [])
        e.target.value = ''
        try { setError(null); await onAdd?.(selected) } catch (err) { setError(err) }
      }} /></label>}
    </div>
    {files.map(file => <div key={file.id} className="flex min-w-0 items-center gap-2 rounded border border-line px-3 py-2">
      <FileText size={17} className="shrink-0 text-primary" />
      <div className="min-w-0 flex-1"><p className="truncate" title={file.originalName}>{file.originalName}</p><p className="text-xs text-muted">{sizeLabel(file.sizeBytes)}{staged.includes(file.id) ? ' · Staged' : ''}</p></div>
      <IconButton label={'Download ' + file.originalName} disabled={!!downloading} onClick={() => void download(file)}><Download size={16} /></IconButton>
      {editable && <IconButton label={'Remove ' + file.originalName} disabled={busy} onClick={async () => { try { setError(null); await onRemove?.(file) } catch (err) { setError(err) } }}><Trash2 size={16} className="text-danger" /></IconButton>}
    </div>)}
    {!files.length && <p className="text-sm text-muted">No attachments</p>}
    {busy && <p role="status" className="text-sm text-muted">Processing files…</p>}
    <ErrorMessage error={error} />
    {error != null && <div><Button variant="ghost" onClick={() => setError(null)}>Dismiss</Button></div>}
  </div>
}
