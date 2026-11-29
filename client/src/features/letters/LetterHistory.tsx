import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { CheckCircle2, Circle, XCircle } from 'lucide-react'
import { Button, Panel, PanelHeader, StatusBadge } from '../../components/ui'
import { QueryState } from '../../components/QueryState'
import { Pagination } from '../../components/Pagination'
import { DataTable } from '../../components/DataTable'
import { Dialog } from '../../components/Dialog'
import { formatDate } from '../../utils/format'
import { Attachments } from './Attachments'
import { LetterBody } from './RichTextEditor'
import { letterApi } from './api'
import type { LetterHistory } from './types'

export function actorName(snapshot: Record<string, unknown> | null | undefined, fallback: string | null = null) {
  const name = snapshot?.displayName ?? snapshot?.name ?? snapshot?.username
  return typeof name === 'string' ? name : fallback ?? '—'
}
export function ApprovalProgress({ history, currentStepId }: { history: LetterHistory; currentStepId: string | null }) {
  const steps = [...(history.steps ?? [])].sort((a, b) => a.sequenceNumber - b.sequenceNumber)
  return <div className="grid gap-3">
    {steps.map(step => {
      const action = [...(history.actions ?? [])].filter(a => a.stepId === step.id).sort((a,b) => b.occurredAt.localeCompare(a.occurredAt))[0]
      const rejected = action?.kind === 'REJECT'
      const current = step.id === currentStepId
      const Icon = rejected ? XCircle : action ? CheckCircle2 : Circle
      return <div key={step.id} className="flex items-start gap-2"><Icon size={19} className={'mt-0.5 shrink-0 ' + (rejected ? 'text-danger' : action ? 'text-success' : current ? 'text-primary' : 'text-muted')} />
        <div className="min-w-0"><p className="font-medium">{step.requiredRoleNameAtAdd}</p><p className="text-xs text-muted">{action ? action.kind.replaceAll('_', ' ') + ' · ' + actorName(action.actorSnapshot, action.actorUserId) : current ? 'Current review' : history.instance?.endedAt ? 'Not reached' : 'Waiting'}</p>{action?.reason && <p className="mt-1 text-sm text-danger">{action.reason}</p>}</div>
      </div>
    })}
    {history.instance?.terminationReason && <p className="text-danger">{history.instance.terminationReason}</p>}
  </div>
}

function RevisionDialog({ letterId, revisionId, onClose }: { letterId: string; revisionId: string; onClose: () => void }) {
  const query = useQuery({ queryKey: ['letters', letterId, 'revision', revisionId], queryFn: () => letterApi.revision(letterId, revisionId) })
  return <Dialog open wide title={'Revision ' + (query.data?.revisionNumber ?? '')} onClose={onClose} footer={<Button onClick={onClose}>Close</Button>}>
    <QueryState pending={query.isPending} error={query.error}>{query.data && <div className="grid gap-4"><div><h3 className="text-lg font-semibold">{query.data.title}</h3><p className="text-xs text-muted">{actorName(query.data.actorSnapshot, query.data.createdBy)} · {formatDate(query.data.createdAt)}</p></div><LetterBody body={query.data.body} /><Attachments letterId={letterId} files={query.data.attachments} revisionId={revisionId} /></div>}</QueryState>
  </Dialog>
}
export function LetterHistoryPanel({ letterId, currentStepId }: { letterId: string; currentStepId: string | null }) {
  const [tab, setTab] = useState<'progress' | 'actions' | 'revisions' | 'acks'>('progress')
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState('')
  const history = useQuery({ queryKey: ['letters', letterId, 'history'], queryFn: () => letterApi.history(letterId) })
  const revisions = useQuery({ queryKey: ['letters', letterId, 'revisions', page], queryFn: () => letterApi.revisions(letterId, page), enabled: tab === 'revisions' })
  return <Panel className="min-w-0">
    <PanelHeader title="Approval history" />
    <div className="grid grid-cols-2 gap-1 border-b border-line bg-muted-surface/40 p-2">{([{ key: 'progress', label: 'Progress' },{ key: 'actions', label: 'History' },{ key: 'revisions', label: 'Revisions' },{ key: 'acks', label: 'Outcomes' }] as const).map(t => <Button key={t.key} size="compact" aria-pressed={tab === t.key} variant={tab === t.key ? 'primary' : 'ghost'} onClick={() => setTab(t.key)}>{t.label}</Button>)}</div>
    {tab === 'revisions' ? <QueryState pending={revisions.isPending} error={revisions.error}>{revisions.data && <><div className="grid gap-2 p-3">{revisions.data.items.map(r => <button key={r.id} className="rounded border border-line p-2 text-left hover:bg-hover" onClick={() => setRevision(r.id)}><p className="font-medium text-primary">Revision {r.revisionNumber}</p><p className="text-xs text-muted">{formatDate(r.createdAt)}</p></button>)}</div><Pagination {...revisions.data} onChange={setPage} /></>}</QueryState> :
      <QueryState pending={history.isPending} error={history.error} retry={() => void history.refetch()}>{history.data && <>
        {tab === 'progress' && <div className="p-3"><ApprovalProgress history={history.data} currentStepId={currentStepId} /></div>}
        {tab === 'actions' && <div className="grid gap-2 p-3">{[...(history.data.actions ?? [])].sort((a,b) => b.occurredAt.localeCompare(a.occurredAt)).map(a => <div key={a.id} className="border-b border-line pb-2 last:border-0"><p className="font-medium">{a.kind.replaceAll('_', ' ')}</p><p className="text-xs text-muted">{actorName(a.actorSnapshot, a.actorUserId)} · {formatDate(a.occurredAt)}</p>{a.reason && <p className="mt-1 text-sm">{a.reason}</p>}<button className="mt-1 text-xs text-primary hover:underline" onClick={() => setRevision(a.revisionId)}>View revision</button></div>)}</div>}
        {tab === 'acks' && <DataTable label="Outcome acknowledgements" rows={history.data.acknowledgements ?? []} rowKey={a => a.id} columns={[{ id: 'state', label: 'State', render: a => <StatusBadge tone={a.state === 'COMPLETED' ? 'success' : 'neutral'}>{a.state.replaceAll('_', ' ')}</StatusBadge> },{ id: 'date', label: 'Date', render: a => formatDate(a.resolvedAt ?? a.createdAt) }]} />}
      </>}</QueryState>}
    {revision && <RevisionDialog letterId={letterId} revisionId={revision} onClose={() => setRevision('')} />}
  </Panel>
}
