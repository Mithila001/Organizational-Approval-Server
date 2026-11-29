import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { DataTable } from '../../components/DataTable'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, PageHeader, Panel, StatusBadge } from '../../components/ui'
import { letterApi } from '../letters/api'
import { formatDate } from '../../utils/format'
import { workApi, workKinds } from './api'
import type { WorkKind, WorkItem } from './api'

export function QueueLetterLink({ id }: { id: string }) {
  // The work queue returns IDs only. Reuse the authorized detail cache to resolve visible titles.
  const query = useQuery({ queryKey: ['letters', id], queryFn: ({ signal }) => letterApi.detail(id, signal), select: value => value.title, retry: false })
  return <Link to={'/letters/' + id} className="font-medium text-primary hover:underline">{query.data || (query.isPending ? 'Loading Letter…' : query.error ? 'Open Letter' : 'Untitled Letter')}</Link>
}

function AcknowledgeDialog({ item, onClose }: { item: WorkItem; onClose: () => void }) {
  const cache = useQueryClient()
  const detail = useQuery({ queryKey: ['letters', item.letterId], queryFn: ({ signal }) => letterApi.detail(item.letterId, signal) })
  const mutation = useMutation({ meta: { successMessage: 'Outcome acknowledged' }, mutationFn: () => letterApi.acknowledge(item.id), onSuccess: async () => {
    await Promise.all([cache.invalidateQueries({ queryKey: ['work-queue'] }), cache.invalidateQueries({ queryKey: ['acknowledgements'] }), cache.invalidateQueries({ queryKey: ['letters', 'list'] }), cache.invalidateQueries({ queryKey: ['letters', item.letterId], refetchType: 'none' })])
    onClose()
  } })
  return <Dialog open title="Acknowledge outcome" onClose={() => { if (!mutation.isPending) onClose() }} footer={<><Button disabled={mutation.isPending} onClick={onClose}>Cancel</Button><Button variant="primary" disabled={mutation.isPending || !detail.data} onClick={() => mutation.mutate()}>Acknowledge</Button></>}>
    <div className="grid gap-2"><QueryState pending={detail.isPending} error={detail.error}>{detail.data && <><p className="font-medium">{detail.data.title}</p><p>Outcome: {detail.data.state.replaceAll('_',' ')}</p></>}</QueryState><p className="text-sm text-muted">Acknowledgement records that you have received the outcome. It does not change the Letter state.</p><ErrorMessage error={mutation.error} /></div>
  </Dialog>
}
export function LiveWorkTable({ items, kind }: { items: WorkItem[]; kind: WorkKind }) {
  const [ack, setAck] = useState<WorkItem | null>(null)
  return <><DataTable label="Personal work queue" rows={items} rowKey={item => item.id} columns={[
    { id: 'letter', label: 'Letter', render: item => <QueueLetterLink id={item.letterId} /> },
    { id: 'status', label: 'Availability', render: item => <div className="flex flex-wrap gap-1"><StatusBadge tone={item.actionable ? 'success' : 'warning'}>{item.actionable ? 'Available' : (item.restriction || 'Unavailable').replaceAll('_', ' ')}</StatusBadge>{item.inherited && <StatusBadge>Inherited</StatusBadge>}</div> },
    { id: 'date', label: 'Date', render: item => formatDate(item.createdAt) },
    { id: 'action', label: 'Action', className: 'text-right', render: item => kind === 'ACKNOWLEDGEMENTS' && item.actionable ? <Button onClick={() => setAck(item)}>Acknowledge</Button> : <Link to={'/letters/' + item.letterId} className="text-primary hover:underline">{kind === 'DRAFTS' ? 'Open draft' : 'Open Letter'}</Link> },
  ]} />{ack && <AcknowledgeDialog item={ack} onClose={() => setAck(null)} />}</>
}
function CompletedAcknowledgements() {
  const [page, setPage] = useState(0)
  const query = useQuery({ queryKey: ['acknowledgements', 'completed', page], queryFn: () => letterApi.acknowledgements(page, true) })
  return <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
    <DataTable label="Completed acknowledgements" rows={query.data.items} rowKey={a => a.id} columns={[
      { id: 'letter', label: 'Letter', render: a => <QueueLetterLink id={a.letterId} /> },
      { id: 'outcome', label: 'Outcome', render: a => a.outcome },
      { id: 'date', label: 'Acknowledged', render: a => formatDate(a.resolvedAt ?? a.createdAt) },
    ]} /><Pagination {...query.data} onChange={setPage} />
  </>}</QueryState>
}
export function LiveQueuePage() {
  const [params, setParams] = useSearchParams()
  const [page, setPage] = useState(0)
  const [completed, setCompleted] = useState(false)
  const kind = workKinds.find(k => k.id === params.get('kind'))?.id ?? 'REVIEWS'
  const query = useQuery({ queryKey: ['work-queue', kind, page], queryFn: () => workApi.list(kind, page), enabled: !(kind === 'ACKNOWLEDGEMENTS' && completed) })
  return <><PageHeader title="Work Queue" /><Panel>
    <div className="flex flex-wrap justify-between gap-2 border-b border-line bg-muted-surface/40 p-3">
      <div className="flex flex-wrap gap-1">{workKinds.map(k => <Button key={k.id} variant={k.id === kind ? 'primary' : 'ghost'} aria-pressed={k.id === kind} onClick={() => { setPage(0); setCompleted(false); setParams({ kind: k.id }) }}>{k.label}</Button>)}</div>
      {kind === 'ACKNOWLEDGEMENTS' && <Button variant={completed ? 'primary' : 'secondary'} onClick={() => setCompleted(value => !value)}>{completed ? 'View outstanding' : 'View completed'}</Button>}
    </div>
    {kind === 'ACKNOWLEDGEMENTS' && completed ? <CompletedAcknowledgements /> : <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <><LiveWorkTable items={query.data.items} kind={kind} /><Pagination {...query.data} onChange={setPage} /></>}</QueryState>}
  </Panel></>
}
