import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router-dom'
import { Plus } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { Button, Input, PageHeader, Panel, Select, StatusBadge } from '../../components/ui'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { formatDate } from '../../utils/format'
import { letterApi } from './api'
import type { LetterState, LetterView } from './types'

export const letterStates: LetterState[] = ['DRAFT','UNDER_APPROVAL','APPROVED','REJECTED','TERMINATED']
export function LetterStatus({ state }: { state: LetterState }) {
  return <StatusBadge tone={state === 'APPROVED' ? 'success' : state === 'REJECTED' || state === 'TERMINATED' ? 'danger' : state === 'UNDER_APPROVAL' ? 'info' : 'neutral'}>{({DRAFT:'Draft',UNDER_APPROVAL:'Under approval',APPROVED:'Approved',REJECTED:'Rejected',TERMINATED:'Terminated'})[state]}</StatusBadge>
}
export function NewLetterButton() {
  const { profile } = useAuth()
  const cache = useQueryClient()
  const navigate = useNavigate()
  const create = useMutation({ mutationFn: letterApi.create, onSuccess: async letter => {
    await cache.invalidateQueries({ queryKey: ['letters'] }); await cache.invalidateQueries({ queryKey: ['work-queue'] })
    navigate('/letters/' + letter.id)
  } })
  if (!profile?.capabilities.includes('letter.create')) return null
  return <div className="flex flex-wrap items-center gap-2"><ErrorMessage error={create.error} /><Button variant="primary" disabled={create.isPending} onClick={() => create.mutate()}><Plus size={16} /> New Letter</Button></div>
}
export function LettersPage() {
  const { profile } = useAuth()
  const [page, setPage] = useState(0)
  const [view, setView] = useState<LetterView>('accessible')
  const [state, setState] = useState<LetterState | ''>('')
  const [search, setSearch] = useState('')
  const [term, setTerm] = useState('')
  const query = useQuery({ queryKey: ['letters', 'list', page, view, state, term], queryFn: () => letterApi.list({ page, view, state: state || undefined, search: term || undefined }) })
  return <><PageHeader title="Letters" actions={<NewLetterButton />} /><Panel>
    <form className="ui-filter-bar" onSubmit={e => { e.preventDefault(); setTerm(search.trim()); setPage(0) }}>
      <div className="w-52"><Select label="View" value={view} onChange={e => { setView(e.target.value as LetterView); setPage(0) }}><option value="accessible">Accessible Letters</option><option value="mine">My Letters</option>{profile?.capabilities.includes('letter.read_history') && <option value="history">Participation history</option>}</Select></div>
      <div className="w-44"><Select label="State" value={state} onChange={e => { setState(e.target.value as LetterState | ''); setPage(0) }}><option value="">All states</option>{letterStates.map(s => <option key={s} value={s}>{s.replaceAll('_', ' ')}</option>)}</Select></div>
      <div className="w-64"><Input label="Title" value={search} onChange={e => setSearch(e.target.value)} placeholder="Search Letters" /></div><Button type="submit">Search</Button>
    </form>
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
      <DataTable label="Letters" rows={query.data.items} rowKey={l => l.id} columns={[
        { id: 'title', label: 'Title', render: l => <Link className="font-medium text-primary hover:underline" to={'/letters/' + l.id}>{l.title || 'Untitled draft'}</Link> },
        { id: 'state', label: 'State', render: l => <LetterStatus state={l.state} /> },
        { id: 'owner', label: 'Authorship', render: l => l.authorUserId === profile?.id ? 'Mine' : 'Other' },
        { id: 'date', label: 'Created', render: l => formatDate(l.createdAt) },
      ]} /><Pagination {...query.data} onChange={setPage} />
    </>}</QueryState>
  </Panel></>
}
