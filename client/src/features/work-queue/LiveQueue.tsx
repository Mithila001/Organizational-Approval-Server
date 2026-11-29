import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router-dom'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { QueryState } from '../../components/QueryState'
import { Button, PageHeader, Panel } from '../../components/ui'
import { letterApi } from '../letters/api'
import { formatDate } from '../../utils/format'
import { workApi, workKinds } from './api'

import { LiveWorkTable, QueueLetterLink } from './LiveWorkTable'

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
  const query = useQuery({ queryKey: ['work-queue', kind, page], queryFn: () => workApi.list(kind, page), refetchOnWindowFocus: true, enabled: !(kind === 'ACKNOWLEDGEMENTS' && completed) })
  return <><PageHeader title="Work Queue" /><Panel>
    <div className="flex flex-wrap justify-between gap-2 border-b border-line bg-muted-surface/40 p-3">
      <div className="flex flex-wrap gap-1">{workKinds.map(k => <Button key={k.id} variant={k.id === kind ? 'primary' : 'ghost'} aria-pressed={k.id === kind} onClick={() => { setPage(0); setCompleted(false); setParams({ kind: k.id }) }}>{k.label}</Button>)}</div>
      {kind === 'ACKNOWLEDGEMENTS' && <Button variant={completed ? 'primary' : 'secondary'} onClick={() => setCompleted(value => !value)}>{completed ? 'View outstanding' : 'View completed'}</Button>}
    </div>
    {kind === 'ACKNOWLEDGEMENTS' && completed ? <CompletedAcknowledgements /> : <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <><LiveWorkTable items={query.data.items} kind={kind} /><Pagination {...query.data} onChange={setPage} /></>}</QueryState>}
  </Panel></>
}
