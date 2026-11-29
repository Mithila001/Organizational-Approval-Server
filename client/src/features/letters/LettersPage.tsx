import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { PageHeader, Panel, Select } from '../../components/ui'
import { FilterBar } from '../../components/FilterBar'
import { useListFilters } from '../../components/useListFilters'
import { DataTable } from '../../components/DataTable'
import { QueryState } from '../../components/QueryState'
import { formatDate } from '../../utils/format'
import { letterApi } from './api'
import type { LetterState, LetterView } from './types'

import { LetterStatus, letterStates } from './LetterStatus'
import { NewLetterButton } from './NewLetterButton'

export function LettersPage() {
  const { profile } = useAuth()
  const { draft, applied, page, setPage, set, apply, reset } = useListFilters<{ search: string; view: LetterView; state: LetterState | '' }>({ search: '', view: 'accessible', state: '' })
  const query = useQuery({ queryKey: ['letters', 'list', page, applied], placeholderData: keepPreviousData, queryFn: ({ signal }) => letterApi.list({ page, view: applied.view, state: applied.state || undefined, search: applied.search.trim() || undefined }, signal) })
  return <><PageHeader title="Letters" actions={<NewLetterButton />} /><Panel>
    <FilterBar search={{ value: draft.search, onChange: value => set('search', value), label: 'Title', placeholder: 'Search Letters' }}
      primary={<Select label="View" value={draft.view} onChange={e => set('view', e.target.value as LetterView)}><option value="accessible">Accessible Letters</option><option value="mine">My Letters</option>{profile?.capabilities.includes('letter.read_history') && <option value="history">Participation history</option>}</Select>}
      advanced={<Select label="State" value={draft.state} onChange={e => set('state', e.target.value as LetterState | '')}><option value="">All states</option>{letterStates.map(state => <option key={state} value={state}>{state.replaceAll('_', ' ')}</option>)}</Select>}
      advancedCount={Number(!!applied.state)} onApply={apply} onReset={reset} />
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
      <DataTable busy={query.isFetching} pagination={{ ...query.data, onChange: setPage }} label="Letters" rows={query.data.items} rowKey={l => l.id} columns={[
        { id: 'title', label: 'Title', render: l => <Link className="font-medium text-primary hover:underline" to={'/letters/' + l.id}>{l.title || 'Untitled draft'}</Link> },
        { id: 'state', label: 'State', render: l => <LetterStatus state={l.state} /> },
        { id: 'owner', label: 'Authorship', render: l => l.authorUserId === profile?.id ? 'Mine' : 'Other' },
        { id: 'date', label: 'Created', render: l => formatDate(l.createdAt) },
      ]} />
    </>}</QueryState>
  </Panel></>
}
