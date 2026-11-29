import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router-dom'
import { Plus } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { Button, PageHeader, Panel, Select, StatusBadge } from '../../components/ui'
import { FilterBar } from '../../components/FilterBar'
import { useListFilters } from '../../components/useListFilters'
import { DataTable } from '../../components/DataTable'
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
  const create = useMutation({ meta: { successMessage: 'Draft created' }, mutationFn: letterApi.create, onSuccess: async letter => {
    await cache.invalidateQueries({ queryKey: ['letters'] }); await cache.invalidateQueries({ queryKey: ['work-queue'] })
    navigate('/letters/' + letter.id)
  } })
  if (!profile?.capabilities.includes('letter.create')) return null
  return <div className="flex flex-wrap items-center gap-2"><ErrorMessage error={create.error} /><Button variant="primary" loading={create.isPending} onClick={() => create.mutate()}><Plus size={16} /> New Letter</Button></div>
}
export function LettersPage() {
  const { profile } = useAuth()
  const { draft, applied, page, setPage, set, apply, reset } = useListFilters<{ search: string; view: LetterView; state: LetterState | '' }>({ search: '', view: 'accessible', state: '' })
  const query = useQuery({ queryKey: ['letters', 'list', page, applied], queryFn: () => letterApi.list({ page, view: applied.view, state: applied.state || undefined, search: applied.search.trim() || undefined }) })
  return <><PageHeader title="Letters" actions={<NewLetterButton />} /><Panel>
    <FilterBar search={{ value: draft.search, onChange: value => set('search', value), label: 'Title', placeholder: 'Search Letters' }}
      primary={<Select label="View" value={draft.view} onChange={e => set('view', e.target.value as LetterView)}><option value="accessible">Accessible Letters</option><option value="mine">My Letters</option>{profile?.capabilities.includes('letter.read_history') && <option value="history">Participation history</option>}</Select>}
      advanced={<Select label="State" value={draft.state} onChange={e => set('state', e.target.value as LetterState | '')}><option value="">All states</option>{letterStates.map(state => <option key={state} value={state}>{state.replaceAll('_', ' ')}</option>)}</Select>}
      advancedCount={Number(!!applied.state)} onApply={apply} onReset={reset} />
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
      <DataTable pagination={{ ...query.data, onChange: setPage }} label="Letters" rows={query.data.items} rowKey={l => l.id} columns={[
        { id: 'title', label: 'Title', render: l => <Link className="font-medium text-primary hover:underline" to={'/letters/' + l.id}>{l.title || 'Untitled draft'}</Link> },
        { id: 'state', label: 'State', render: l => <LetterStatus state={l.state} /> },
        { id: 'owner', label: 'Authorship', render: l => l.authorUserId === profile?.id ? 'Mine' : 'Other' },
        { id: 'date', label: 'Created', render: l => formatDate(l.createdAt) },
      ]} />
    </>}</QueryState>
  </Panel></>
}
